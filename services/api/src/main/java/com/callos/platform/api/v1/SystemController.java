package com.callos.platform.api.v1;

import com.callos.platform.api.v1.error.ApiErrorResponse;
import com.callos.platform.config.AppProperties;
import com.callos.platform.observability.CorrelationIdFilter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versioned Phase 1 diagnostic and connectivity endpoints under {@code /api/v1}.
 */
@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System", description = "Service diagnostics and readiness verification")
public class SystemController {

    private static final Logger log = LoggerFactory.getLogger(SystemController.class);

    private final DataSource dataSource;
    private final AppProperties properties;

    public SystemController(DataSource dataSource, AppProperties properties) {
        this.dataSource = dataSource;
        this.properties = properties;
    }

    @GetMapping("/health")
    @Operation(summary = "Check API and database health")
    public ResponseEntity<?> getHealth() {
        boolean dbHealthy = isDatabaseHealthy();
        Instant now = Instant.now();
        if (!dbHealthy) {
            String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiErrorResponse(
                            "DATABASE_UNAVAILABLE",
                            "Primary database dependency is unavailable",
                            HttpStatus.SERVICE_UNAVAILABLE.value(),
                            correlationId == null ? "unavailable" : correlationId,
                            now,
                            List.of()));
        }

        return ResponseEntity.ok(new SystemHealthResponse(
                "UP",
                properties.name() + "-api",
                properties.env(),
                "UP",
                now));
    }

    @GetMapping("/info")
    @Operation(summary = "Return non-sensitive build and environment info")
    public SystemInfoResponse getInfo() {
        return new SystemInfoResponse(
                properties.name(),
                properties.version(),
                properties.apiVersion(),
                properties.env(),
                properties.mode());
    }

    private boolean isDatabaseHealthy() {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1")) {
            statement.execute();
            return true;
        } catch (SQLException ex) {
            log.warn("Database health check failed errorType={}", ex.getClass().getSimpleName());
            return false;
        }
    }

    public record SystemHealthResponse(
            String status,
            String service,
            String environment,
            String database,
            Instant timestampUtc) {}

    public record SystemInfoResponse(
            String appName,
            String version,
            String apiVersion,
            String environment,
            String mode) {}
}
