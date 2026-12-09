package com.callos.platform.crm;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages per-organization configurable Lead Statuses seeded with approved PO defaults
 * ({@code New, Contacted, Interested, Qualified, Not Interested, Converted}) (CRM-007).
 */
@Service
public class LeadStatusService {

    private record DefaultSeed(String code, String label, String colorToken, boolean isDefault) {}

    private static final List<DefaultSeed> DEFAULT_SEEDS = List.of(
            new DefaultSeed("NEW", "New", "sky", true),
            new DefaultSeed("CONTACTED", "Contacted", "indigo", false),
            new DefaultSeed("INTERESTED", "Interested", "amber", false),
            new DefaultSeed("QUALIFIED", "Qualified", "violet", false),
            new DefaultSeed("NOT_INTERESTED", "Not Interested", "slate", false),
            new DefaultSeed("CONVERTED", "Converted", "emerald", false));

    private final LeadStatusRepository leadStatusRepository;
    private final AuditService auditService;

    public LeadStatusService(LeadStatusRepository leadStatusRepository, AuditService auditService) {
        this.leadStatusRepository = leadStatusRepository;
        this.auditService = auditService;
    }

    @Transactional
    public void ensureDefaultsSeeded(UUID organizationId) {
        if (leadStatusRepository.existsByOrganizationId(organizationId)) {
            return;
        }
        Instant now = Instant.now();
        int order = 1;
        for (DefaultSeed seed : DEFAULT_SEEDS) {
            leadStatusRepository.save(new LeadStatusEntity(
                    UUID.randomUUID(),
                    organizationId,
                    seed.code(),
                    seed.label(),
                    seed.colorToken(),
                    order++,
                    seed.isDefault(),
                    true,
                    now,
                    now));
        }
    }

    @Transactional
    public List<LeadStatusView> listLeadStatuses(UUID organizationId, boolean includeInactive) {
        ensureDefaultsSeeded(organizationId);
        List<LeadStatusEntity> entities = includeInactive
                ? leadStatusRepository.findByOrganizationIdOrderBySortOrderAscCreatedAtAsc(organizationId)
                : leadStatusRepository.findByOrganizationIdAndActiveTrueOrderBySortOrderAscCreatedAtAsc(
                        organizationId);
        return entities.stream().map(this::toView).toList();
    }

    @Transactional
    public String resolveAndValidateCode(UUID organizationId, String rawCodeOrDefault) {
        ensureDefaultsSeeded(organizationId);
        if (rawCodeOrDefault == null || rawCodeOrDefault.isBlank()) {
            return leadStatusRepository.findByOrganizationIdAndActiveTrueOrderBySortOrderAscCreatedAtAsc(
                            organizationId)
                    .stream()
                    .filter(LeadStatusEntity::isDefault)
                    .map(LeadStatusEntity::getCode)
                    .findFirst()
                    .orElse("NEW");
        }
        String normalized = normalizeCode(rawCodeOrDefault);
        LeadStatusEntity status = leadStatusRepository
                .findByOrganizationIdAndCodeIgnoreCase(organizationId, normalized)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_LEAD_STATUS",
                        "Lead status is not configured for this organization: " + rawCodeOrDefault));
        if (!status.isActive()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "LEAD_STATUS_INACTIVE",
                    "Lead status is deactivated: " + status.getLabel());
        }
        return status.getCode();
    }

    @Transactional
    public LeadStatusView createCustomStatus(
            AuthenticatedPrincipal principal, CreateLeadStatusCommand cmd, String ipAddress) {
        if (!principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only Owner or Admin may customize lead statuses");
        }
        UUID orgId = principal.activeOrganizationId();
        ensureDefaultsSeeded(orgId);

        String label = cmd.label().trim();
        String code = normalizeCode(
                cmd.code() != null && !cmd.code().isBlank() ? cmd.code() : label);
        if (leadStatusRepository.findByOrganizationIdAndCodeIgnoreCase(orgId, code).isPresent()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "DUPLICATE_LEAD_STATUS",
                    "A lead status with code " + code + " already exists");
        }

        List<LeadStatusEntity> existing =
                leadStatusRepository.findByOrganizationIdOrderBySortOrderAscCreatedAtAsc(orgId);
        int nextOrder = existing.isEmpty()
                ? 1
                : existing.get(existing.size() - 1).getSortOrder() + 1;
        String color = (cmd.colorToken() == null || cmd.colorToken().isBlank())
                ? "slate"
                : cmd.colorToken().trim().toLowerCase(Locale.ROOT);

        Instant now = Instant.now();
        LeadStatusEntity entity = new LeadStatusEntity(
                UUID.randomUUID(),
                orgId,
                code,
                label,
                color,
                cmd.sortOrder() != null ? cmd.sortOrder() : nextOrder,
                false,
                true,
                now,
                now);
        leadStatusRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "LEAD_STATUS_CREATED",
                "LeadStatus",
                entity.getId().toString(),
                Map.of("code", code, "label", label),
                ipAddress);

        return toView(entity);
    }

    @Transactional
    public LeadStatusView updateCustomStatus(
            AuthenticatedPrincipal principal,
            UUID statusId,
            UpdateLeadStatusCommand cmd,
            String ipAddress) {
        if (!principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only Owner or Admin may customize lead statuses");
        }
        UUID orgId = principal.activeOrganizationId();
        LeadStatusEntity entity = leadStatusRepository
                .findByIdAndOrganizationId(statusId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "LEAD_STATUS_NOT_FOUND", "Lead status not found"));

        if (cmd.label() != null && !cmd.label().isBlank()) {
            entity.setLabel(cmd.label().trim());
        }
        if (cmd.colorToken() != null && !cmd.colorToken().isBlank()) {
            entity.setColorToken(cmd.colorToken().trim().toLowerCase(Locale.ROOT));
        }
        if (cmd.sortOrder() != null) {
            entity.setSortOrder(cmd.sortOrder());
        }
        if (cmd.active() != null) {
            if (entity.isDefault() && !cmd.active()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "CANNOT_DEACTIVATE_DEFAULT_STATUS",
                        "Cannot deactivate the default lead status");
            }
            entity.setActive(cmd.active());
        }
        entity.setUpdatedAt(Instant.now());
        leadStatusRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "LEAD_STATUS_UPDATED",
                "LeadStatus",
                entity.getId().toString(),
                Map.of("code", entity.getCode(), "label", entity.getLabel(), "active", entity.isActive()),
                ipAddress);

        return toView(entity);
    }

    static String normalizeCode(String input) {
        String upper = input.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_");
        upper = upper.replaceAll("^_+|_+$", "");
        if (upper.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_LEAD_STATUS", "Lead status code cannot be empty");
        }
        return upper.length() <= 64 ? upper : upper.substring(0, 64);
    }

    private LeadStatusView toView(LeadStatusEntity entity) {
        return new LeadStatusView(
                entity.getId(),
                entity.getCode(),
                entity.getLabel(),
                entity.getColorToken(),
                entity.getSortOrder(),
                entity.isDefault(),
                entity.isActive());
    }

    public record CreateLeadStatusCommand(
            String code, String label, String colorToken, Integer sortOrder) {}

    public record UpdateLeadStatusCommand(
            String label, String colorToken, Integer sortOrder, Boolean active) {}

    public record LeadStatusView(
            UUID id,
            String code,
            String label,
            String colorToken,
            int sortOrder,
            boolean isDefault,
            boolean active) {}
}
