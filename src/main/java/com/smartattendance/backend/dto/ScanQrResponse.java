package com.smartattendance.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScanQrResponse {
    private boolean success;
    private String message;
    private String courseName;
    private String status;
    private String markedAt;
}
