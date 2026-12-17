package com.smartattendance.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
@lombok.ToString(onlyExplicitlyIncluded = true)
public class ScanQrRequest {
    @NotNull @jakarta.validation.constraints.Positive
    private Long courseId;
    @NotBlank @jakarta.validation.constraints.Size(max=128)
    private String token;

    @NotNull
    private Long studentId;

    @NotNull @jakarta.validation.constraints.Positive
    private Double accuracyMeters;
    @NotNull
    private Long capturedAtMs;
    @NotNull private Double latitude;
    @NotNull private Double longitude;
}
