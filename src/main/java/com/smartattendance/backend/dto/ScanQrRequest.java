package com.smartattendance.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ScanQrRequest {
    @NotBlank
    private String token;

    @NotNull
    private Long studentId;

    private Double latitude;
    private Double longitude;
}
