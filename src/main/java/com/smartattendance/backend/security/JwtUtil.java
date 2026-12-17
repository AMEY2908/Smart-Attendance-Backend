package com.smartattendance.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtUtil {
    private static final String ISSUER = "smart-attendance";
    private final SecretKey key;
    private final long lifetime;

    public JwtUtil(@Value("${app.jwt.secret}") String secret,
                   @Value("${app.jwt.expiration-ms}") long lifetime) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("JWT_SECRET must be standard Base64");
        }
        if (bytes.length != 32 || lifetime < 60000 || lifetime > 900000) {
            throw new IllegalArgumentException("Use a Base64 32-byte signing key and a 1–15 minute access lifetime");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.lifetime = lifetime;
    }

    public String issue(Long userId, String sessionId) {
        long now = System.currentTimeMillis();
        return Jwts.builder().issuer(ISSUER).subject(userId.toString())
                .claim("sid", sessionId).claim("kind", "access").id(UUID.randomUUID().toString())
                .issuedAt(new Date(now)).expiration(new Date(now + lifetime))
                .signWith(key, Jwts.SIG.HS256).compact();
    }

    public Claims parseToken(String token) {
        var signed = Jwts.parser().verifyWith(key).requireIssuer(ISSUER)
                .require("kind", "access").build().parseSignedClaims(token);
        var claims = signed.getPayload();
        if (!"HS256".equals(signed.getHeader().getAlgorithm()) || claims.getExpiration() == null
                || claims.getIssuedAt() == null || claims.getIssuedAt().after(new Date())
                || claims.getExpiration().getTime() - claims.getIssuedAt().getTime() > lifetime + 999
                || claims.getSubject() == null || claims.get("sid", String.class) == null) {
            throw new JwtException("Invalid access token");
        }
        return claims;
    }
}
