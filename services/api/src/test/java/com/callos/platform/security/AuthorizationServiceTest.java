package com.callos.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.callos.platform.api.v1.error.ApiException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class AuthorizationServiceTest {

    private final AuthorizationService authorizationService = new AuthorizationService();

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void enforcesAuthenticatedPrincipalActiveOrgAndCapabilities() {
        assertThatThrownBy(authorizationService::requireAuthenticated)
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED));

        AuthenticatedPrincipal noOrg = new AuthenticatedPrincipal(
                UUID.randomUUID(), "u@example.com", "User", null, null, null, Set.of(), null, Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(noOrg, null, List.of()));

        assertThatThrownBy(authorizationService::requireActiveOrganization)
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("ORGANIZATION_CONTEXT_REQUIRED"));

        AuthenticatedPrincipal employee = new AuthenticatedPrincipal(
                UUID.randomUUID(),
                "emp@example.com",
                "Emp",
                UUID.randomUUID(),
                UUID.randomUUID(),
                OrganizationRole.EMPLOYEE,
                RolePermissionPolicy.capabilitiesFor(OrganizationRole.EMPLOYEE),
                null,
                Set.of());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(employee, null, List.of()));

        assertThat(authorizationService.requireCapability(Capability.CALLS_READ_OWN)).isEqualTo(employee);
        assertThatThrownBy(() -> authorizationService.requireCapability(Capability.AUDIT_READ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void enforcesRoleHierarchyForMemberManagement() {
        assertThat(authorizationService.canAssignOrManageRole(OrganizationRole.OWNER, OrganizationRole.OWNER)).isTrue();
        assertThat(authorizationService.canAssignOrManageRole(OrganizationRole.ADMIN, OrganizationRole.ADMIN)).isTrue();
        assertThat(authorizationService.canAssignOrManageRole(OrganizationRole.ADMIN, OrganizationRole.OWNER)).isFalse();
        assertThat(authorizationService.canAssignOrManageRole(OrganizationRole.MANAGER, OrganizationRole.EMPLOYEE)).isFalse();
    }
}
