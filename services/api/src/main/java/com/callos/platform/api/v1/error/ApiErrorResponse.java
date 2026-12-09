package com.callos.platform.api.v1.error;

import java.time.Instant;
import java.util.List;

/**
 * Standardized API error response contract (API-002 / SRS §8.1).
 * Never carries stack traces, SQL, secrets, or internal host details.
 */
public record ApiErrorResponse(
        String code,
        String message,
        int status,
        String correlationId,
        Instant timestampUtc,
        List<FieldValidationError> fieldErrors) {

    public record FieldValidationError(String field, String reason) {}
}
