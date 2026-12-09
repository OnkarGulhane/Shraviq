package com.callos.platform.security;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Shared RBAC scope resolution and phone-masking policy helpers across Call Logs, CRM,
 * Follow-ups, and Opportunities so scope checks are never duplicated.
 */
@Service
public class TenantAccessService {

    private final MembershipRepository membershipRepository;
    private final OrganizationRepository organizationRepository;

    public TenantAccessService(
            MembershipRepository membershipRepository,
            OrganizationRepository organizationRepository) {
        this.membershipRepository = membershipRepository;
        this.organizationRepository = organizationRepository;
    }

    public OrganizationEntity loadActiveOrg(UUID organizationId) {
        return organizationRepository
                .findById(organizationId)
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));
    }

    public boolean shouldMaskPhone(OrganizationEntity org, AuthenticatedPrincipal principal) {
        if (!org.isPhoneMaskingEnabled()) {
            return false;
        }
        return principal.role() == OrganizationRole.EMPLOYEE
                || principal.role() == OrganizationRole.MANAGER;
    }

    public ScopeContext resolveCallScope(AuthenticatedPrincipal principal, UUID requestedEmployeeId) {
        if (principal.hasCapability(Capability.CALLS_READ_ORGANIZATION)) {
            return new ScopeContext(true, Set.of());
        }
        if (principal.hasCapability(Capability.CALLS_READ_TEAM)) {
            Set<UUID> allowed = resolveManagedUserIds(principal);
            if (requestedEmployeeId != null && !allowed.contains(requestedEmployeeId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Requested employee is outside your managed team scope");
            }
            return new ScopeContext(false, allowed);
        }
        if (principal.hasCapability(Capability.CALLS_READ_OWN)) {
            if (requestedEmployeeId != null && !requestedEmployeeId.equals(principal.userId())) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "You can only access your own records");
            }
            return new ScopeContext(false, Set.of(principal.userId()));
        }
        throw new ApiException(
                HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to access this view");
    }

    /**
     * Resolves entity scope for CRM modules (Contacts, Follow-ups, Deals):
     * Owner/Admin (has {@code CALLS_READ_ORGANIZATION}) = org-wide,
     * Manager (has {@code CALLS_READ_TEAM}) = team members + self,
     * Employee (lacks team/org read) = own records only.
     */
    public ScopeContext resolveCrmScope(
            AuthenticatedPrincipal principal, Capability requiredCapability, UUID requestedOwnerId) {
        if (!principal.hasCapability(requiredCapability)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Missing required permission: " + requiredCapability.getCode());
        }
        if (principal.hasCapability(Capability.CALLS_READ_ORGANIZATION)) {
            return new ScopeContext(true, Set.of());
        }
        if (principal.hasCapability(Capability.CALLS_READ_TEAM)) {
            Set<UUID> allowed = resolveManagedUserIds(principal);
            if (requestedOwnerId != null && !allowed.contains(requestedOwnerId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "Requested owner is outside your managed team scope");
            }
            return new ScopeContext(false, allowed);
        }
        if (requestedOwnerId != null && !requestedOwnerId.equals(principal.userId())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You can only access your own assigned records");
        }
        return new ScopeContext(false, Set.of(principal.userId()));
    }

    public void enforceOwnerAccess(ScopeContext scope, UUID ownerUserId, String resourceLabel) {
        if (scope.organizationWide()) {
            return;
        }
        if (ownerUserId == null || !scope.allowedUserIds().contains(ownerUserId)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to access this " + resourceLabel);
        }
    }

    private Set<UUID> resolveManagedUserIds(AuthenticatedPrincipal principal) {
        Set<UUID> allowed = new HashSet<>();
        allowed.add(principal.userId());
        if (!principal.managedTeamIds().isEmpty()) {
            List<MembershipEntity> teamMembers =
                    membershipRepository.findByOrganizationIdAndTeamIdInOrderByCreatedAtAsc(
                            principal.activeOrganizationId(), principal.managedTeamIds());
            teamMembers.stream().filter(MembershipEntity::isActive).forEach(m -> allowed.add(m.getUserId()));
        }
        return Set.copyOf(allowed);
    }

    public record ScopeContext(boolean organizationWide, Set<UUID> allowedUserIds) {}
}
