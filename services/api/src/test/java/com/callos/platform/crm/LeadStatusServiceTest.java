package com.callos.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class LeadStatusServiceTest {

    private final LeadStatusRepository repo = mock(LeadStatusRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final LeadStatusService service = new LeadStatusService(repo, auditService);

    private AuthenticatedPrincipal principal(UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                UUID.randomUUID(),
                "user@example.com",
                "User",
                orgId,
                UUID.randomUUID(),
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                Set.of());
    }

    @Test
    void seedsAllSixApprovedDefaultStatusesWhenOrgHasNone() {
        UUID orgId = UUID.randomUUID();
        when(repo.existsByOrganizationId(orgId)).thenReturn(false);

        service.ensureDefaultsSeeded(orgId);

        verify(repo, times(6)).save(any(LeadStatusEntity.class));
    }

    @Test
    void enforcesSettingsManageForCustomStatusAndBlocksDefaultDeactivation() {
        UUID orgId = UUID.randomUUID();
        UUID statusId = UUID.randomUUID();

        assertThatThrownBy(() -> service.createCustomStatus(
                principal(orgId, OrganizationRole.EMPLOYEE),
                new LeadStatusService.CreateLeadStatusCommand(null, "VIP Followup", "emerald", null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        LeadStatusEntity defaultNew = new LeadStatusEntity(
                statusId, orgId, "NEW", "New", "sky", 1, true, true, Instant.now(), Instant.now());
        when(repo.findByIdAndOrganizationId(statusId, orgId)).thenReturn(Optional.of(defaultNew));

        assertThatThrownBy(() -> service.updateCustomStatus(
                principal(orgId, OrganizationRole.OWNER),
                statusId,
                new LeadStatusService.UpdateLeadStatusCommand(null, null, null, false),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("CANNOT_DEACTIVATE_DEFAULT_STATUS"));
    }

    @Test
    void normalizesCustomCodesConsistently() {
        assertThat(LeadStatusService.normalizeCode("Hot Enterprise Lead!"))
                .isEqualTo("HOT_ENTERPRISE_LEAD");
    }
}
