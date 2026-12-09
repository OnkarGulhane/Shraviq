package com.callos.platform.api.v1;

import com.callos.platform.audit.AuditLogEntity;
import com.callos.platform.audit.AuditService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tenant-scoped audit log retrieval endpoint restricted by {@code audit.read} (AUD-004).
 */
@RestController
@RequestMapping("/api/v1/audit-logs")
@Tag(name = "Audit", description = "Tenant-scoped security and business audit logs")
public class AuditLogController {

    private final AuditService auditService;
    private final AuthorizationService authorizationService;

    public AuditLogController(AuditService auditService, AuthorizationService authorizationService) {
        this.auditService = auditService;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    @Operation(summary = "List audit log records for the active organization")
    public PagedAuditLogResponse listAuditLogs(
            @RequestParam(name = "action", required = false) String action,
            @RequestParam(name = "resourceType", required = false) String resourceType,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.AUDIT_READ);
        int boundedPage = Math.max(0, page);
        int boundedSize = Math.min(Math.max(1, size), 100);

        Page<AuditLogEntity> results = auditService.findForOrganization(
                principal.activeOrganizationId(),
                action,
                resourceType,
                PageRequest.of(boundedPage, boundedSize));

        List<AuditLogItem> items = results.getContent().stream()
                .map(entry -> new AuditLogItem(
                        entry.getId(),
                        entry.getActorUserId(),
                        entry.getActorEmail(),
                        entry.getAction(),
                        entry.getResourceType(),
                        entry.getResourceId(),
                        entry.getMetadataJson(),
                        entry.getCorrelationId(),
                        entry.getCreatedAt()))
                .toList();

        return new PagedAuditLogResponse(
                items, results.getNumber(), results.getSize(), results.getTotalElements(), results.getTotalPages());
    }

    public record AuditLogItem(
            UUID id,
            UUID actorUserId,
            String actorEmail,
            String action,
            String resourceType,
            String resourceId,
            String metadataJson,
            String correlationId,
            Instant createdAt) {}

    public record PagedAuditLogResponse(
            List<AuditLogItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}
}
