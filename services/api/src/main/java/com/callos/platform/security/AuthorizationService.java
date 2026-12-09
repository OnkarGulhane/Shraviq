package com.callos.platform.security;

import com.callos.platform.api.v1.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Central authorization helper enforcing active tenant context and capabilities (RBAC-001, RBAC-003).
 */
@Service
public class AuthorizationService {

    public AuthenticatedPrincipal requireAuthenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedPrincipal principal)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "UNAUTHORIZED",
                    "Authentication is required to access this resource");
        }
        return principal;
    }

    public AuthenticatedPrincipal requireActiveOrganization() {
        AuthenticatedPrincipal principal = requireAuthenticated();
        if (principal.activeOrganizationId() == null || principal.membershipId() == null) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ORGANIZATION_CONTEXT_REQUIRED",
                    "An active organization selection is required");
        }
        return principal;
    }

    public AuthenticatedPrincipal requireCapability(Capability capability) {
        AuthenticatedPrincipal principal = requireActiveOrganization();
        if (!principal.hasCapability(capability)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to perform this action");
        }
        return principal;
    }

    public DevicePrincipal requireDevice() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof DevicePrincipal devicePrincipal)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "DEVICE_UNAUTHORIZED",
                    "Valid device credentials are required");
        }
        return devicePrincipal;
    }

    public boolean canAssignOrManageRole(OrganizationRole actorRole, OrganizationRole targetRole) {
        if (actorRole == OrganizationRole.OWNER) {
            return true;
        }
        if (actorRole == OrganizationRole.ADMIN) {
            return targetRole != OrganizationRole.OWNER;
        }
        return false;
    }
}
