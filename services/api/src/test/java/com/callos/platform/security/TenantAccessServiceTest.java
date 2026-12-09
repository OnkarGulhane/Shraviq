package com.callos.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TenantAccessServiceTest {

    private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
    private final OrganizationRepository organizationRepository = mock(OrganizationRepository.class);
    private final TenantAccessService service =
            new TenantAccessService(membershipRepository, organizationRepository);

    private AuthenticatedPrincipal principal(
            UUID userId, UUID orgId, OrganizationRole role, Set<UUID> managedTeamIds) {
        return new AuthenticatedPrincipal(
                userId,
                "user@example.com",
                "User",
                orgId,
                UUID.randomUUID(),
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                managedTeamIds);
    }

    @Test
    void appliesPhoneMaskingOnlyToEmployeeAndManagerWhenEnabled() {
        UUID orgId = UUID.randomUUID();
        OrganizationEntity maskedOrg = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, true, "ACTIVE", Instant.now(), Instant.now());

        assertThat(service.shouldMaskPhone(maskedOrg, principal(UUID.randomUUID(), orgId, OrganizationRole.EMPLOYEE, Set.of())))
                .isTrue();
        assertThat(service.shouldMaskPhone(maskedOrg, principal(UUID.randomUUID(), orgId, OrganizationRole.MANAGER, Set.of())))
                .isTrue();
        assertThat(service.shouldMaskPhone(maskedOrg, principal(UUID.randomUUID(), orgId, OrganizationRole.OWNER, Set.of())))
                .isFalse();
        assertThat(service.shouldMaskPhone(maskedOrg, principal(UUID.randomUUID(), orgId, OrganizationRole.ADMIN, Set.of())))
                .isFalse();
    }

    @Test
    void enforcesTeamAndOwnScopeForCrmEntities() {
        UUID orgId = UUID.randomUUID();
        UUID teamId = UUID.randomUUID();
        UUID managerId = UUID.randomUUID();
        UUID teamRepId = UUID.randomUUID();
        UUID outsiderRepId = UUID.randomUUID();

        MembershipEntity teamRep = new MembershipEntity(
                UUID.randomUUID(), orgId, teamRepId, OrganizationRole.EMPLOYEE, teamId, "ACTIVE", 0L, Instant.now(), Instant.now());
        when(membershipRepository.findByOrganizationIdAndTeamIdInOrderByCreatedAtAsc(orgId, Set.of(teamId)))
                .thenReturn(List.of(teamRep));

        AuthenticatedPrincipal manager =
                principal(managerId, orgId, OrganizationRole.MANAGER, Set.of(teamId));
        TenantAccessService.ScopeContext mgrScope =
                service.resolveCrmScope(manager, Capability.OPPORTUNITIES_MANAGE, null);
        assertThat(mgrScope.organizationWide()).isFalse();
        assertThat(mgrScope.allowedUserIds()).containsExactlyInAnyOrder(managerId, teamRepId);

        assertThatThrownBy(() -> service.enforceOwnerAccess(mgrScope, outsiderRepId, "opportunity"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        AuthenticatedPrincipal billingUser =
                principal(UUID.randomUUID(), orgId, OrganizationRole.BILLING_USER, Set.of());
        assertThatThrownBy(() -> service.resolveCrmScope(billingUser, Capability.CONTACTS_MANAGE, null))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
