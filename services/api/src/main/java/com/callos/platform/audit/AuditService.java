package com.callos.platform.audit;

import com.callos.platform.observability.CorrelationIdFilter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Records append-only audit events while stripping forbidden sensitive keys (AUD-001 to AUD-005).
 */
@Service
public class AuditService {

    private static final Set<String> FORBIDDEN_KEY_FRAGMENTS =
            Set.of("password", "token", "secret", "authorization", "cookie");

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(
            UUID organizationId,
            UUID actorUserId,
            String actorEmail,
            String action,
            String resourceType,
            String resourceId,
            Map<String, Object> metadata,
            String ipAddress) {
        String safeJson = serializeSafeMetadata(metadata);
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);

        AuditLogEntity entry = new AuditLogEntity(
                UUID.randomUUID(),
                organizationId,
                actorUserId,
                actorEmail,
                action,
                resourceType,
                resourceId,
                safeJson,
                correlationId,
                ipAddress,
                Instant.now());
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<AuditLogEntity> findForOrganization(
            UUID organizationId, String action, String resourceType, Pageable pageable) {
        String normalizedAction = (action == null || action.isBlank()) ? null : action.trim();
        String normalizedResourceType =
                (resourceType == null || resourceType.isBlank()) ? null : resourceType.trim();
        return auditLogRepository.findTenantAuditLogs(
                organizationId, normalizedAction, normalizedResourceType, pageable);
    }

    private String serializeSafeMetadata(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "{}";
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        metadata.forEach((key, value) -> {
            if (key == null) {
                return;
            }
            String lower = key.toLowerCase(Locale.ROOT);
            boolean forbidden = FORBIDDEN_KEY_FRAGMENTS.stream().anyMatch(lower::contains);
            sanitized.put(key, forbidden ? "[REDACTED]" : value);
        });
        try {
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}
