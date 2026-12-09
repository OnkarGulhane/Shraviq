package com.callos.platform.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.callos.platform.observability.CorrelationIdFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;

class AuditServiceTest {

    private final AuditLogRepository repository = mock(AuditLogRepository.class);
    private final AuditService auditService = new AuditService(repository, new ObjectMapper());

    @AfterEach
    void cleanup() {
        MDC.clear();
    }

    @Test
    void redactsSensitiveMetadataKeysAndBindsCorrelationId() {
        MDC.put(CorrelationIdFilter.MDC_KEY, "corr-audit-1");
        UUID orgId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("password", "PlainSecret1");
        metadata.put("refreshToken", "tok-123");
        metadata.put("apiSecretKey", "sec-456");
        metadata.put("role", "MANAGER");

        auditService.record(
                orgId, actorId, "admin@example.com", "MEMBER_UPDATED", "Membership", "m-1", metadata, "10.0.0.1");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(repository).save(captor.capture());

        AuditLogEntity saved = captor.getValue();
        assertThat(saved.getOrganizationId()).isEqualTo(orgId);
        assertThat(saved.getCorrelationId()).isEqualTo("corr-audit-1");
        assertThat(saved.getMetadataJson())
                .contains("\"role\":\"MANAGER\"")
                .contains("[REDACTED]")
                .doesNotContain("PlainSecret1")
                .doesNotContain("tok-123")
                .doesNotContain("sec-456");
    }

    @Test
    void handlesEmptyOrNullMetadataSafely() {
        auditService.record(null, null, null, "AUTH_LOGIN_FAILED", "User", null, null, "127.0.0.1");

        ArgumentCaptor<AuditLogEntity> captor = ArgumentCaptor.forClass(AuditLogEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getMetadataJson()).isEqualTo("{}");
    }
}
