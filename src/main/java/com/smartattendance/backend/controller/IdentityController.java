package com.smartattendance.backend.controller;

import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.config.RateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.*;
import java.time.*;
import java.security.*;
import java.util.*;
import static org.springframework.http.HttpStatus.*;

@RestController @RequiredArgsConstructor @Transactional @RequestMapping("/api/identity")
public class IdentityController {
    private final JdbcTemplate db;
    private final AccessGuard guard;
    private final RateLimiter limits;
    private static final SecureRandom random=new SecureRandom();
    private static String digest(String token){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private void log(String event,long target){
        db.update("insert into campus_log(actor,event,detail) values(?,?,?)",guard.current().getId(),event,"Student "+target);
    }
    @GetMapping("/profile")
    public Map<String,Object> profile(){
        return db.queryForMap("select portrait,weekly_digest from users where id=?",guard.current().getId());
    }
    @PostMapping("/weekly")
    public void weekly(@RequestParam boolean enabled){
        db.update("update users set weekly_digest=? where id=?",enabled,guard.current().getId());
    }
    public record Image(@NotNull @Size(max=175000) String jpeg){public String toString(){return "[private photo]";}}
    @PostMapping("/photo")
    public void photo(@Valid @RequestBody Image body){
        long id=guard.current().getId();
        limits.check("avatar:"+id,6);
        byte[] photo=null;
        if(!body.jpeg().isEmpty()){
            try(var input=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(body.jpeg())))){
                var reader=javax.imageio.ImageIO.getImageReadersByFormatName("JPEG").next();
                try{
                    reader.setInput(input);
                    if(reader.getWidth(0)>512 || reader.getHeight(0)>512)throw new IOException();
                    var buffer=new ByteArrayOutputStream();
                    if(!javax.imageio.ImageIO.write(reader.read(0),"jpg",buffer) || buffer.size()>131072)throw new IOException();
                    photo=buffer.toByteArray();
                }finally{reader.dispose();}
            }catch(IOException | IllegalArgumentException e){throw new ResponseStatusException(BAD_REQUEST,"Choose a smaller JPEG");}
        }
        if(photo==null)db.update("update users set portrait=null where id=?",id);
        else db.update("update users set portrait=? where id=?",photo,id);
    }
    @GetMapping("/review/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Map<String,Object> review(@PathVariable long id){
        return info(id,true);
    }
    private Map<String,Object> info(long id,boolean review){
        var result=db.queryForList("""
            select id,roll_number,department,semester,academic_year,cohort,section,valid_until::text as expiry,
            case when ? then name else issued_name end as name,
            case when ? then portrait else issued_photo end as photo,
            coalesce(card_active and valid_until>=current_date,false) as active
            from users where id=? and role='STUDENT'
            """,review,review,id);
        if(result.isEmpty())throw new ResponseStatusException(NOT_FOUND,"Unknown card");
        return result.getFirst();
    }
    public record Issue(LocalDate until,String name,String photoHash){}
    @PostMapping("/issue/{id}") @PreAuthorize("hasRole('ADMIN')")
    public void issue(@PathVariable long id,@RequestBody Issue body){
        var rows=db.queryForList("select id from users where id=? and role='STUDENT' for update",id);
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"Student missing");
        var row=info(id,true);
        if(body.until()==null){
            db.update("update users set card_active=false,issued_photo=null,issued_name=null,valid_until=null where id=?",id);
            log("ID disabled",id);
        }else{
            if(body.until().isBefore(LocalDate.now()) || row.get("photo")==null || row.get("academic_year")==null ||
                row.get("semester")==null || row.get("department")==null || !Objects.equals(body.name(),row.get("name")) ||
                !Objects.equals(body.photoHash(),digest(Base64.getEncoder().encodeToString((byte[])row.get("photo")))))
                throw new ResponseStatusException(CONFLICT,"Review photo, placement and date");
            db.update("update users set issued_photo=portrait,issued_name=name,valid_until=?,card_active=true where id=?",body.until(),id);
            log("ID issued",id);
        }
        db.update("delete from card_passes where user_id=?",id);
    }
    @PostMapping("/pass") @PreAuthorize("hasRole('STUDENT')")
    public Map<String,Object> pass(Authentication auth){
        long id=guard.current().getId();
        limits.check("card:"+id,12);
        db.queryForList("select id from users where id=? for update",id);
        var row=info(id,false);
        if(Boolean.TRUE.equals(row.get("active"))){
            byte[] bytes=new byte[32];random.nextBytes(bytes);
            String code="SAID-"+Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            db.update("""
                insert into card_passes(user_id,session_id,digest,expires) values(?,?,?,localtimestamp+interval '60 seconds')
                on conflict(user_id) do update set session_id=excluded.session_id,digest=excluded.digest,expires=excluded.expires
                """,id,auth.getDetails().toString(),digest(code));
            row.put("token",code);
        }
        return row;
    }
    public record Scan(@NotBlank @Size(max=80) String token){public String toString(){return "Scan[redacted]";}}
    @PostMapping("/verify") @PreAuthorize("hasAnyRole('ADMIN','TEACHER')")
    public Map<String,Object> verify(@Valid @RequestBody Scan body){
        limits.check("verify-id:"+guard.current().getId(),60);
        var rows=db.queryForList("""
            delete from card_passes p using auth_sessions s where p.digest=? and p.expires>localtimestamp
              and p.session_id=s.id and s.user_id=p.user_id and not s.revoked and s.expires_at>? returning p.user_id
            """,Long.class,digest(body.token()),System.currentTimeMillis());
        if(rows.isEmpty())throw new ResponseStatusException(BAD_REQUEST,"Expired or already used");
        long id=rows.getFirst();
        var row=info(id,false);
        if(!Boolean.TRUE.equals(row.get("active")))throw new ResponseStatusException(BAD_REQUEST,"Inactive");
        log("ID verified",id);
        return row;
    }
    @GetMapping("/audit") @PreAuthorize("hasRole('ADMIN')")
    public List<Map<String,Object>> audit(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="0") long before){
        if(q.length()>80)throw new ResponseStatusException(BAD_REQUEST,"Shorten search");
        return db.queryForList("""
            select l.id,l.happened::text as stamp,l.actor,coalesce(u.name,'System') as name,l.event,l.detail
            from campus_log l left join users u on u.id=l.actor where l.id<? and
            position(lower(?) in lower(concat_ws(' ',l.happened,l.actor,u.name,l.event,l.detail)))>0 order by l.id desc limit 50
            """,before<=0?Long.MAX_VALUE:before,q.strip());
    }
}
