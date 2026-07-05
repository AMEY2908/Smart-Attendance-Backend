package com.smartattendance.backend.dto;

import com.smartattendance.backend.model.AttendanceStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ManualAttendanceRequest {
    @NotNull(message = "Status is required")
    private AttendanceStatus status;
}
