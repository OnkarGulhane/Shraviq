package com.callos.platform.api.v1;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiErrorResponse;
import com.callos.platform.config.AppProperties;
import com.callos.platform.observability.CorrelationIdFilter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class SystemControllerTest {

    private final DataSource dataSource = mock(DataSource.class);
    private final AppProperties properties = new AppProperties(
            "callos", "staging", "api", "0.1.0-SNAPSHOT", "v1", "https://app.example.com",
            new AppProperties.CorsProperties(List.of("https://app.example.com")),
            AppProperties.AuthProperties.defaults(),
            AppProperties.EmailProperties.defaults());
    private final SystemController controller = new SystemController(dataSource, properties);

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void returnsUpWhenDatabaseProbeSucceeds() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT 1")).thenReturn(statement);
        when(statement.execute()).thenReturn(true);

        ResponseEntity<?> response = controller.getHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isInstanceOf(SystemController.SystemHealthResponse.class);
        SystemController.SystemHealthResponse body =
                (SystemController.SystemHealthResponse) response.getBody();
        assertThat(body.status()).isEqualTo("UP");
        assertThat(body.database()).isEqualTo("UP");
        assertThat(body.service()).isEqualTo("callos-api");
        assertThat(body.environment()).isEqualTo("staging");
    }

    @Test
    void returnsServiceUnavailableWhenDatabaseThrowsSqlException() throws Exception {
        MDC.put(CorrelationIdFilter.MDC_KEY, "corr-db-down");
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        ResponseEntity<?> response = controller.getHealth();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isInstanceOf(ApiErrorResponse.class);
        ApiErrorResponse body = (ApiErrorResponse) response.getBody();
        assertThat(body.code()).isEqualTo("DATABASE_UNAVAILABLE");
        assertThat(body.status()).isEqualTo(503);
        assertThat(body.correlationId()).isEqualTo("corr-db-down");
        assertThat(body.message()).doesNotContain("Connection refused");
    }

    @Test
    void returnsNonSensitiveSystemInfo() {
        SystemController.SystemInfoResponse info = controller.getInfo();

        assertThat(info.appName()).isEqualTo("callos");
        assertThat(info.version()).isEqualTo("0.1.0-SNAPSHOT");
        assertThat(info.apiVersion()).isEqualTo("v1");
        assertThat(info.environment()).isEqualTo("staging");
        assertThat(info.mode()).isEqualTo("api");
    }
}
