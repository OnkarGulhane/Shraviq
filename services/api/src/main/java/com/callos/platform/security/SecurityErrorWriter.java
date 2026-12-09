package com.callos.platform.security;

import com.callos.platform.api.v1.error.ApiErrorResponse;
import com.callos.platform.observability.CorrelationIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Shared JSON error writer for Spring Security filters and entry points.
 */
public final class SecurityErrorWriter {

    private SecurityErrorWriter() {}

    public static void writeError(
            HttpServletResponse response,
            ObjectMapper objectMapper,
            HttpStatus status,
            String code,
            String message) throws IOException {
        SecurityContextHolder.clearContext();
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        if (correlationId == null || correlationId.isBlank()) {
            correlationId = "unavailable";
        }
        ApiErrorResponse payload = new ApiErrorResponse(
                code, message, status.value(), correlationId, Instant.now(), List.of());
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), payload);
    }
}
