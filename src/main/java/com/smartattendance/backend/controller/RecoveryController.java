package com.smartattendance.backend.controller;

import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.service.AcademicMail;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController @RequiredArgsConstructor @Transactional
public class RecoveryController {
    private final AccessGuard guard;
    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;
    private final RateLimiter limits;
    private final PasswordEncoder encoder;
    private final SecureRandom random=new SecureRandom();
    @org.springframework.beans.factory.annotation.Value("${app.limits.per-network:300}")
    private int perNetwork;

    public record Address(@NotBlank @Email @Size(max=200) String email){}
    public record Reset(@NotBlank @Email @Size(max=200) String email,@NotNull @Pattern(regexp="[0-9]{8}") String code,
                        @NotBlank @Size(min=12,max=72) String password){
        public String toString(){return "Reset[redacted]";}
    }
    public record Change(@NotBlank @Size(max=100) String current,@NotBlank @Size(min=12,max=72) String password){
        public String toString(){return "Change[redacted]";}
    }
    private volatile String decoy;
    private String decoy(){
        if(decoy==null)decoy=encoder.encode(UUID.randomUUID().toString());
        return decoy;
    }
    private Long find(String email){
        var ids=db.queryForList("select id from users where lower(email)=? for update",Long.class,email);
        return ids.size()==1?ids.getFirst():null;
    }
    @PostMapping("/api/auth/code")
    public void send(@Valid @RequestBody Address body,HttpServletRequest req){
        String email=body.email().toLowerCase(Locale.ROOT);
        limits.check("otp-net:"+req.getRemoteAddr(),Math.max(1,perNetwork/5));
        limits.check("otp:"+email,1);
        String code=String.format(Locale.ROOT,"%08d",random.nextInt(100000000));
        String digest=encoder.encode(code);
        Long id=find(email);
        if(id==null)return;
        db.update("""
            insert into password_codes(user_id,digest,expires) values(?,?,localtimestamp+interval '10 minutes')
            on conflict(user_id) do update set digest=excluded.digest,expires=excluded.expires,attempts=0
            """,id,digest);
        events.publishEvent(new AcademicMail.Letter(email,"Smart Attendance • verification",
            "Your one-time code is "+code+". It expires in 10 minutes. Never share it. Ignore this email if you did not request it."));
    }
    @PostMapping("/api/auth/recover")
    public boolean recover(@Valid @RequestBody Reset body,HttpServletRequest req){
        String email=body.email().toLowerCase(Locale.ROOT);
        limits.check("verify-net:"+req.getRemoteAddr(),Math.max(1,perNetwork/2));
        limits.check("verify:"+email,5);
        Long id=find(email);
        // Do the same hashing work for unknown addresses, so timing does not reveal who has an account.
        if(id==null){encoder.matches(body.code(),decoy());return false;}
        var values=db.queryForList("""
            update password_codes set attempts=attempts+1 where user_id=? and expires>localtimestamp
            and attempts<5 returning digest
            """,String.class,id);
        if(!encoder.matches(body.code(),values.isEmpty()?decoy():values.getFirst()) || values.isEmpty())return false;
        replace(id,email,body.password());
        return true;
    }
    @PostMapping("/api/account/password")
    public void change(@Valid @RequestBody Change body){
        var u=guard.current();
        limits.check("change:"+u.getId(),5);
        String hash=db.queryForObject("select password from users where id=? for update",String.class,u.getId());
        if(!encoder.matches(body.current(),hash))throw new ResponseStatusException(BAD_REQUEST,"Check current password");
        replace(u.getId(),u.getEmail(),body.password());
    }
    private void replace(long id,String email,String password){
        if(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(BAD_REQUEST,"Use at most 72 bytes");
        db.update("update users set password=? where id=?",encoder.encode(password),id);
        db.update("delete from password_codes where user_id=?",id);
        db.update("update auth_sessions set revoked=true where user_id=?",id);
        db.update("insert into campus_log(actor,event,detail) values(?,'Password changed','All sessions revoked')",id);
        events.publishEvent(new AcademicMail.Letter(email,"Smart Attendance • password changed",
            "Your password was changed and all sessions signed out. Contact your administrator if this was unexpected."));
    }
}
