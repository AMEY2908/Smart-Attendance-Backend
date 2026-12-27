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

    private final com.smartattendance.backend.security.AccessGuard guard;
    private final UserRepository userRepository;
    private final org.springframework.jdbc.core.JdbcTemplate db;

    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public UserDto getUser(@PathVariable Long id) {
        guard.self(id);
        return userRepository.findById(id)
                .map(UserDto::fromEntity)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    @org.springframework.transaction.annotation.Transactional
    @PutMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public UserDto updateProfile(@PathVariable Long id,
                                  @Valid @RequestBody UpdateProfileRequest request) {
        guard.self(id);
        var user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        if (request.getName() != null && !request.getName().isBlank()) {
            String name = request.getName().strip();
            if (!name.equals(user.getName()))
                db.update("insert into campus_log(actor,event,detail) values(?,?,?)", id,
                        "Profile name changed", user.getName() + " → " + name);
            user.setName(name);
        }
        if (request.getPhoneNumber() != null && !request.getPhoneNumber().isBlank()) {
            user.setPhoneNumber(request.getPhoneNumber());
        }

        if (request.getDepartment() != null) {
            if (user.getRole() != com.smartattendance.backend.model.Role.TEACHER)
                throw new org.springframework.security.access.AccessDeniedException("Only teachers can edit department");
            if (request.getDepartment().isBlank())
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "Department is required");
            user.setDepartment(request.getDepartment().trim());
        }
        userRepository.save(user);
        return UserDto.fromEntity(user);
    }
}
