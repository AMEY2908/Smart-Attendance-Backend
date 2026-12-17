package com.smartattendance.backend.controller;

import com.smartattendance.backend.config.RateLimiter;
import com.smartattendance.backend.dto.*;
import com.smartattendance.backend.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.Locale;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    private final RateLimiter limits;

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        limits.check("login-ip:" + request.getRemoteAddr(), 30);
        limits.check("login-user:" + body.getEmail().toLowerCase(Locale.ROOT), 6);
        return auth.login(body);
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(@Valid @RequestBody RefreshRequest body, HttpServletRequest request) {
        limits.check("refresh:" + request.getRemoteAddr(), 120);
        return auth.refresh(body.refreshToken());
    }

//    @PostMapping("/logout")
//    @ResponseStatus(HttpStatus.NO_CONTENT)
//    public void logout(@Valid @RequestBody RefreshRequest body) {
//        auth.logout(body.refreshToken());
//    }
@PostMapping("/logout")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void logout(
        @Valid @RequestBody RefreshRequest body,
        HttpServletRequest request) {

    limits.check("logout:" + request.getRemoteAddr(), 120);
    auth.logout(body.refreshToken());
}
}
