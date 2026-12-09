package com.callos.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class FollowUpServiceTest {

    private final FollowUpRepository followUpRepo = mock(FollowUpRepository.class);
    private final ContactRepository contactRepo = mock(ContactRepository.class);
    private final CallEventRepository callRepo = mock(CallEventRepository.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService tenantAccessService =
            new TenantAccessService(membershipRepo, orgRepo);
    private final AuditService auditService = mock(AuditService.class);

    private final FollowUpService service = new FollowUpService(
            followUpRepo,
            contactRepo,
            callRepo,
            membershipRepo,
            userRepo,
            tenantAccessService,
            auditService);

    private AuthenticatedPrincipal principal(UUID userId, UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                userId,
                "u@example.com",
                "User",
                orgId,
                UUID.randomUUID(),
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                Set.of());
    }

    @Test
    void enforcesEmployeeScopeAndValidatesActiveOwnerMembership() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID otherEmpId = UUID.randomUUID();
        AuthenticatedPrincipal employee = principal(empId, orgId, OrganizationRole.EMPLOYEE);

        assertThatThrownBy(() -> service.listFollowUps(
                employee,
                new FollowUpService.FollowUpFilter(null, otherEmpId, null, null, null, null),
                0,
                20))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        AuthenticatedPrincipal owner = principal(empId, orgId, OrganizationRole.OWNER);
        when(membershipRepo.findByOrganizationIdAndUserId(orgId, otherEmpId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createFollowUp(
                owner,
                new FollowUpService.CreateFollowUpCommand(
                        null, null, otherEmpId, "Call back", null, Instant.now().plusSeconds(3600)),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_OWNER"));
    }
}
