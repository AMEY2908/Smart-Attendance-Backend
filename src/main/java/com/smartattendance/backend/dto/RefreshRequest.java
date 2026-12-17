package com.smartattendance.backend.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record RefreshRequest(@NotNull @Pattern(regexp = "[a-zA-Z0-9_-]{43}") String refreshToken) {
    @Override public String toString() { return "RefreshRequest[redacted]"; }
}
