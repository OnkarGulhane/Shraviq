package com.callos.platform.calls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CallLogServiceTest {

    private final CallEventRepository callEventRepository = mock(CallEventRepository.class);
    private final CallEventAmendmentRepository amendmentRepository = mock(CallEventAmendmentRepository.class);
    private final OrganizationRepository organizationRepository = mock(OrganizationRepository.class);
    private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
    private final TenantAccessService tenantAccessService =
            new TenantAccessService(membershipRepository, organizationRepository);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final AuditService auditService = mock(AuditService.class);

    private final CallLogService service = new CallLogService(
            callEventRepository,
            amendmentRepository,
            tenantAccessService,
            userRepository,
            deviceRepository,
            auditService);

    private AuthenticatedPrincipal principal(UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                UUID.randomUUID(),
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
    void rejectsUnsupportedSortColumns() {
        UUID orgId = UUID.randomUUID();
        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));

        CallLogService.CallLogFilter emptyFilter =
                new CallLogService.CallLogFilter(null, null, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.listCalls(
                principal(orgId, OrganizationRole.OWNER), emptyFilter, 0, 20, "sqlInjectionCol", "desc"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_SORT_FIELD"));
    }

    @Test
    void forbidsEmployeeFromAddingCallAmendmentsAndValidatesFieldName() {
        UUID orgId = UUID.randomUUID();
        UUID callId = UUID.randomUUID();

        assertThatThrownBy(() -> service.addAmendment(
                principal(orgId, OrganizationRole.EMPLOYEE),
                callId,
                new CallLogService.AddAmendmentCommand("durationSeconds", "120", "Corrected"),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> service.addAmendment(
                principal(orgId, OrganizationRole.OWNER),
                callId,
                new CallLogService.AddAmendmentCommand("invalidField", "120", "Corrected"),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_AMENDMENT_FIELD"));
    }

    @Test
    void escapesCsvFormulaInjectionPrefixes() {
        assertThat(CallLogService.csvCell("=CMD()")).isEqualTo("\"'=CMD()\"");
        assertThat(CallLogService.csvCell("+1234")).isEqualTo("\"'+1234\"");
        assertThat(CallLogService.csvCell("-500")).isEqualTo("\"'-500\"");
        assertThat(CallLogService.csvCell("@SUM(A1)")).isEqualTo("\"'@SUM(A1)\"");
        assertThat(CallLogService.csvCell("Normal \"Name\"")).isEqualTo("\"Normal \"\"Name\"\"\"");
    }
}
