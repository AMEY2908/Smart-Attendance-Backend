package com.smartattendance.backend.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@lombok.ToString(onlyExplicitlyIncluded = true)
public class LoginRequest {
    @NotBlank
    @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max=254)
    private String email;

    @NotBlank
    @jakarta.validation.constraints.Size(max=72)
    private String password;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @jakarta.validation.constraints.AssertTrue(message="Password is too long")
    public boolean isPasswordLengthValid() {
        return password == null || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72;
    }
}
