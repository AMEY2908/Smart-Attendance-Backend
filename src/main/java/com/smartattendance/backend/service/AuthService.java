package com.smartattendance.backend.service;

import com.smartattendance.backend.dto.*;
import com.smartattendance.backend.exception.UnauthorizedException;
import com.smartattendance.backend.repository.UserRepository;
import com.smartattendance.backend.security.JwtUtil;
import com.smartattendance.backend.security.SessionStore;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtUtil jwt;
    private final SessionStore sessions;
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtUtil jwt, SessionStore sessions) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.sessions = sessions;
        dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    @org.springframework.transaction.annotation.Transactional
    public LoginResponse login(LoginRequest request) {
        var user = users.forLogin(request.getEmail()).orElseGet(()->users.forLogin(request.getEmail().toLowerCase(java.util.Locale.ROOT)).orElse(null));
        if (!encoder.matches(request.getPassword(), user == null ? dummyHash : user.getPassword()) || user == null) {
            throw new UnauthorizedException("Invalid email or password");
        }
        return response(sessions.start(user.getId()));
    }

    public LoginResponse refresh(String token) { return response(sessions.rotate(token)); }
    public void logout(String token) { sessions.revoke(token); }

    private LoginResponse response(SessionStore.Session session) {
        var user = users.findById(session.userId()).orElseThrow(() -> new UnauthorizedException("Please sign in again"));
        return LoginResponse.builder().token(jwt.issue(user.getId(), session.id()))
                .refreshToken(session.refreshToken()).user(UserDto.fromEntity(user)).build();
    }
}
