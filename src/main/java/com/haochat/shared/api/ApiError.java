package com.haochat.shared.api;

import java.time.Instant;
import java.util.List;

public record ApiError(
        String code,
        String message,
        String requestId,
        Instant timestamp,
        List<FieldViolation> violations) {

    public ApiError {
        violations = violations == null ? List.of() : List.copyOf(violations);
    }
}
