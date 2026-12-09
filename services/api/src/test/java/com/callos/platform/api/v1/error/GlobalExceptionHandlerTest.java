package com.callos.platform.api.v1.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.observability.CorrelationIdFilter;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void formatsValidationErrorsWithCorrelationId() {
        MDC.put(CorrelationIdFilter.MDC_KEY, "corr-val-1");
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        bindingResult.addError(new FieldError("payload", "email", "must be a valid email"));
        bindingResult.addError(new FieldError("payload", "name", null, false, null, null, null));

        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        when(ex.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ApiErrorResponse> response = handler.handleValidation(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.getBody().correlationId()).isEqualTo("corr-val-1");
        assertThat(response.getBody().fieldErrors()).containsExactly(
                new ApiErrorResponse.FieldValidationError("email", "must be a valid email"),
                new ApiErrorResponse.FieldValidationError("name", "Invalid value"));
    }

    @Test
    void returnsNotFoundWithFallbackCorrelationIdWhenMdcIsEmpty() {
        NoResourceFoundException ex = new NoResourceFoundException(HttpMethod.GET, "/api/v1/missing");

        ResponseEntity<ApiErrorResponse> response = handler.handleNotFound(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(response.getBody().correlationId()).isEqualTo("unavailable");
        assertThat(response.getBody().fieldErrors()).isEmpty();
    }

    @Test
    void unexpectedExceptionNeverLeaksInternalMessage() {
        MDC.put(CorrelationIdFilter.MDC_KEY, "corr-500");
        RuntimeException ex = new RuntimeException("jdbc:postgresql://secret-host:5432/db");

        ResponseEntity<ApiErrorResponse> response = handler.handleUnexpected(ex);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.getBody().message()).isEqualTo("An unexpected error occurred");
        assertThat(response.getBody().message()).doesNotContain("secret-host");
        assertThat(response.getBody().correlationId()).isEqualTo("corr-500");
    }
}
