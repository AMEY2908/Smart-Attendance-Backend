package com.smartattendance.backend.security;

import com.smartattendance.backend.exception.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import static java.nio.charset.StandardCharsets.US_ASCII;

@Component
public class SessionStore {
    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();

    public SessionStore(JdbcTemplate db) { this.db = db; }

    public record Session(String id, long userId, String refreshToken) {
        @Override public String toString() { return "Session[redacted]"; }
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    public Session start(long userId) {
        String id = UUID.randomUUID().toString();
        db.update("insert into auth_sessions(id, user_id, expires_at) values (?, ?, ?)",
                id, userId, System.currentTimeMillis() + Duration.ofDays(7).toMillis());
        String label = "Unknown device";
        var context = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (context instanceof org.springframework.web.context.request.ServletRequestAttributes attrs) {
            String value = attrs.getRequest().getHeader("X-Device-Label");
            if (value != null && value.matches("[a-zA-Z0-9 ._()-]{1,96}") && !value.isBlank()) label = value.strip();
        }
        db.update("update auth_sessions set device_label=?, last_seen=? where id=?",label,System.currentTimeMillis(),id);
        return issue(id, userId);
    }

    private Session issue(String id, long userId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("insert into refresh_tokens(digest, session_id) values (?, ?)", hash(token), id);
        return new Session(id, userId, token);
    }

    public boolean active(String id, long userId) {
        boolean valid = db.queryForObject("select count(*) from auth_sessions where id=? and user_id=? and not revoked and expires_at>?",
                Integer.class, id, userId, System.currentTimeMillis()) == 1;
        long now=System.currentTimeMillis();
        if(valid) db.update("update auth_sessions set last_seen=? where id=? and last_seen<? and not revoked",now,id,now-60000);
        return valid;
    }

    // Keep consumed digests until absolute expiry. Reuse revokes the entire login.
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Session rotate(String token) {
        String digest = hash(token);
        var ids = db.queryForList("select session_id from refresh_tokens where digest=?", String.class, digest);
        if (ids.isEmpty()) throw invalid();
        String id = ids.getFirst();
        var users = db.queryForList("select user_id from auth_sessions where id=? and not revoked and expires_at>? for update",
                Long.class, id, System.currentTimeMillis());
        if (users.isEmpty()) throw invalid();
        if (db.update("update refresh_tokens set consumed=true where digest=? and not consumed", digest) != 1) {
            revoke(token);
            throw invalid();
        }
        return issue(id, users.getFirst());
    }

    public void revoke(String token) {
        db.update("update auth_sessions set revoked=true where id=(select session_id from refresh_tokens where digest=?)",
                hash(token));
    }

    @Scheduled(fixedDelay = 3600000)
    public void purgeExpired() {
        db.update("delete from auth_sessions where expires_at<=? or revoked", System.currentTimeMillis());
    }

    private UnauthorizedException invalid() { return new UnauthorizedException("Please sign in again"); }
}
