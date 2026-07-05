package com.smartattendance.backend.controller;

import com.smartattendance.backend.dto.UpdateProfileRequest;
import com.smartattendance.backend.dto.UserDto;
import com.smartattendance.backend.exception.ResourceNotFoundException;
import com.smartattendance.backend.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public UserDto getUser(@PathVariable Long id) {
        return userRepository.findById(id)
                .map(UserDto::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public UserDto updateProfile(@PathVariable Long id,
                                  @Valid @RequestBody UpdateProfileRequest request) {
        var user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (request.getName() != null && !request.getName().isBlank()) {
            user.setName(request.getName());
        }
        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()) {
            user.setPhoneNumber(request.getPhoneNumber());
        }

        userRepository.save(user);
        return UserDto.fromEntity(user);
    }
}
