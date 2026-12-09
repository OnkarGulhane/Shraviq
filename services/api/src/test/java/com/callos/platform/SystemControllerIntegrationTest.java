package com.callos.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SystemControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void healthEndpointReturnsUpAndGeneratesCorrelationId() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/system/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("callos-api"))
                .andExpect(jsonPath("$.database").value("UP"))
                .andExpect(jsonPath("$.environment").value("test"))
                .andReturn();

        String correlationId = result.getResponse().getHeader("X-Correlation-Id");
        assertThat(correlationId).isNotBlank();
    }

    @Test
    void validInboundCorrelationIdIsEchoedAndUnsafeValueIsReplaced() throws Exception {
        mockMvc.perform(get("/api/v1/system/info").header("X-Correlation-Id", "req-abc-123"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "req-abc-123"))
                .andExpect(jsonPath("$.apiVersion").value("v1"))
                .andExpect(jsonPath("$.mode").value("api"));

        MvcResult sanitized = mockMvc.perform(
                        get("/api/v1/system/info").header("X-Correlation-Id", "bad\nvalue\rinject"))
                .andExpect(status().isOk())
                .andReturn();

        String returnedId = sanitized.getResponse().getHeader("X-Correlation-Id");
        assertThat(returnedId).isNotBlank();
        assertThat(returnedId).doesNotContain("\n").doesNotContain("\r").isNotEqualTo("bad\nvalue\rinject");
    }

    @Test
    void actuatorLivenessAndReadinessProbesAreUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void unauthenticatedRouteIsDeniedWithSafeApiErrorPayload() throws Exception {
        mockMvc.perform(get("/api/v1/protected-placeholder"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void corsAllowsConfiguredOriginAndRejectsUntrustedOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/system/health")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));

        mockMvc.perform(options("/api/v1/system/health")
                        .header("Origin", "https://evil.example.com")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void flywayBaselineMigrationCreatedBootstrapRecord() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM system_bootstrap WHERE id = 'phase-1-baseline' AND schema_version = 'V1'",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }
}
