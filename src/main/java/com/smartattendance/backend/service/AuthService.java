package com.smartattendance.backend.service;

import com.smartattendance.backend.dto.LoginRequest;
import com.smartattendance.backend.dto.LoginResponse;
import com.smartattendance.backend.dto.UserDto;
import com.smartattendance.backend.model.User;
import com.smartattendance.backend.repository.UserRepository;
import com.smartattendance.backend.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public LoginResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new RuntimeException("Invalid email or password"));

        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new RuntimeException("Invalid email or password");
        }

        String token = jwtUtil.generateToken(user.getId(), user.getEmail(), user.getRole().name());

        return LoginResponse.builder()
                .token(token)
                .user(UserDto.fromEntity(user))
                .build();
    }
}
