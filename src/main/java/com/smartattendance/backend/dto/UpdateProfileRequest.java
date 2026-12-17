package com.smartattendance.backend.dto;

import lombok.Data;

@Data
public class UpdateProfileRequest {
    @jakarta.validation.constraints.Size(min=1, max=100)
    private String name;
    @jakarta.validation.constraints.Size(min = 1, max = 100)
    private String department;
    @jakarta.validation.constraints.Pattern(regexp="[+0-9 ()-]{0,24}")
    private String phoneNumber;
}
