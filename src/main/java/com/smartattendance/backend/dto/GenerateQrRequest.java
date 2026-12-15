package com.smartattendance.backend.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class GenerateQrRequest {
    @NotNull
    private Long courseId;

    @NotNull
    private Long teacherId;

    @NotNull
    private Double latitude;

    @NotNull
    private Double longitude;
}
