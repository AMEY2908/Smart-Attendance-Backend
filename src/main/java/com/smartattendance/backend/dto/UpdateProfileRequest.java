package com.smartattendance.backend.dto;

import lombok.Data;

@Data
public class UpdateProfileRequest {
    private String name;
    @jakarta.validation.constraints.Size(min = 1, max = 100)
    private String department;
    private String phoneNumber;
}
