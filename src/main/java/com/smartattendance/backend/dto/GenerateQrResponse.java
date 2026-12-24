package com.smartattendance.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@lombok.ToString(onlyExplicitlyIncluded = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GenerateQrResponse {
    private String token;       // raw string to encode into the QR image
    private long expiresInSeconds;
    private long rotatesInMs;
    private String expiresAt;
}
