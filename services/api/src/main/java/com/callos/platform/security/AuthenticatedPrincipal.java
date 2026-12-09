package com.callos.platform.security;

import java.util.Set;
import java.util.UUID;

/**
 * Authenticated user and active-organization context resolved strictly on the backend (ORG-010).
 */
public record AuthenticatedPrincipal(
        UUID userId,
        String email,
        String fullName,
        UUID activeOrganizationId,
        UUID membershipId,
        OrganizationRole role,
        Set<Capability> capabilities,
        UUID ownTeamId,
        Set<UUID> managedTeamIds) {

    public AuthenticatedPrincipal {
        capabilities = (capabilities == null) ? Set.of() : Set.copyOf(capabilities);
        managedTeamIds = (managedTeamIds == null) ? Set.of() : Set.copyOf(managedTeamIds);
    }

    public boolean hasCapability(Capability capability) {
        return capabilities.contains(capability);
    }
}
