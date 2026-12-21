package com.smartattendance.backend.controller;

import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.security.AccessGuard;
import com.smartattendance.backend.service.PushDelivery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/account/push")
@RequiredArgsConstructor
public class PushController {
    private final AccessGuard guard;
    private final RateLimiter limits;
    private final JdbcTemplate db;
    private final ObjectProvider<PushDelivery> delivery;

    public record Registration(@NotBlank @Size(min=20,max=2048) String token,@NotNull UUID registrationId) {
        @Override public String toString(){return "Registration[redacted]";}
    }

    @PutMapping
    @Transactional
    public void register(Authentication auth,@Valid @RequestBody Registration body){
        long uid=guard.current().getId();
        limits.check("push:"+uid,12);
        if(delivery.getIfAvailable()==null)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Push is disabled");
        String sid=(String) auth.getDetails();
        if(db.queryForList("select id from auth_sessions where id=? and user_id=? and not revoked and expires_at>? for update",
            String.class,sid,uid,System.currentTimeMillis()).isEmpty())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Sign in again");
        db.update("delete from push_devices where session_id=?",sid);
        db.update("""
            insert into push_devices(session_id,device_token,registration_id) values(?,?,?)
            on conflict(device_token) do update set session_id=excluded.session_id,registration_id=excluded.registration_id
            """,sid,body.token(),body.registrationId().toString());
    }

    @DeleteMapping
    public void disable(Authentication auth){
        db.update("delete from push_devices where session_id=?",auth.getDetails());
    }
}
