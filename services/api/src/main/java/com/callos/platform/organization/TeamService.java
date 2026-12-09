package com.callos.platform.organization;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.security.AuthenticatedPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages lightweight organization teams for manager scoping (RBAC-005 / TBD-009).
 */
@Service
public class TeamService {

    private final TeamRepository teamRepository;
    private final AuditService auditService;

    public TeamService(TeamRepository teamRepository, AuditService auditService) {
        this.teamRepository = teamRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<TeamView> listTeams(AuthenticatedPrincipal principal) {
        return teamRepository.findByOrganizationIdOrderByNameAsc(principal.activeOrganizationId())
                .stream()
                .map(TeamService::toView)
                .toList();
    }

    @Transactional
    public TeamView createTeam(
            AuthenticatedPrincipal principal, String name, String description, String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        String trimmedName = name.trim();
        if (teamRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, trimmedName)) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "DUPLICATE_TEAM", "A team with this name already exists");
        }
        Instant now = Instant.now();
        TeamEntity entity = new TeamEntity(
                UUID.randomUUID(),
                orgId,
                trimmedName,
                description == null ? null : description.trim(),
                now,
                now);
        teamRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "TEAM_CREATED",
                "Team",
                entity.getId().toString(),
                Map.of("name", trimmedName),
                ipAddress);
        return toView(entity);
    }

    @Transactional
    public TeamView updateTeam(
            AuthenticatedPrincipal principal,
            UUID teamId,
            String name,
            String description,
            String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        TeamEntity entity = teamRepository
                .findByIdAndOrganizationId(teamId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Team not found"));

        if (name != null && !name.isBlank()) {
            String trimmedName = name.trim();
            if (!trimmedName.equalsIgnoreCase(entity.getName())
                    && teamRepository.existsByOrganizationIdAndNameIgnoreCase(orgId, trimmedName)) {
                throw new ApiException(
                        HttpStatus.CONFLICT, "DUPLICATE_TEAM", "A team with this name already exists");
            }
            entity.setName(trimmedName);
        }
        if (description != null) {
            String trimmedDesc = description.trim();
            entity.setDescription(trimmedDesc.isEmpty() ? null : trimmedDesc);
        }
        entity.setUpdatedAt(Instant.now());
        teamRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "TEAM_UPDATED",
                "Team",
                entity.getId().toString(),
                Map.of("name", entity.getName()),
                ipAddress);
        return toView(entity);
    }

    private static TeamView toView(TeamEntity entity) {
        return new TeamView(
                entity.getId(),
                entity.getOrganizationId(),
                entity.getName(),
                entity.getDescription(),
                entity.getCreatedAt());
    }

    public record TeamView(
            UUID id, UUID organizationId, String name, String description, Instant createdAt) {}
}
