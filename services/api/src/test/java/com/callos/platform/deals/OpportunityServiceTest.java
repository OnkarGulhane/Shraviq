package com.callos.platform.deals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.crm.ContactRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OpportunityServiceTest {

    private final OpportunityRepository oppRepo = mock(OpportunityRepository.class);
    private final OpportunityStatusHistoryRepository historyRepo =
            mock(OpportunityStatusHistoryRepository.class);
    private final ContactRepository contactRepo = mock(ContactRepository.class);
    private final CallEventRepository callRepo = mock(CallEventRepository.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService tenantAccessService =
            new TenantAccessService(membershipRepo, orgRepo);
    private final AuditService auditService = mock(AuditService.class);

    private final OpportunityService service = new OpportunityService(
            oppRepo,
            historyRepo,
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
    void validatesCurrencyPrecisionAndDateBasis() {
        assertThat(OpportunityService.normalizeAmount(new BigDecimal("12500.456")))
                .isEqualByComparingTo("12500.46");
        assertThat(OpportunityService.normalizeCurrency("usd", "INR")).isEqualTo("USD");

        assertThatThrownBy(() -> OpportunityService.normalizeAmount(new BigDecimal("-1.00")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_AMOUNT"));

        assertThatThrownBy(() -> OpportunityService.normalizeCurrency("INVALID", "INR"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_CURRENCY"));

        UUID orgId = UUID.randomUUID();
        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        assertThatThrownBy(() -> service.listOpportunities(
                principal(UUID.randomUUID(), orgId, OrganizationRole.OWNER),
                new OpportunityService.OpportunityFilter(null, null, null, null, "badColumn", null),
                0,
                20,
                "lastActivityAt",
                "desc"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_DATE_BASIS"));
    }

    @Test
    void enforcesCloseOutcomeReasonAndReopenPrecondition() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID oppId = UUID.randomUUID();
        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        OpportunityEntity openDeal = new OpportunityEntity(
                oppId, orgId, UUID.randomUUID(), ownerId, "Enterprise License",
                OpportunityStatus.OPEN, new BigDecimal("50000.00"), "INR", null, null,
                Instant.now(), Instant.now(), Instant.now());
        when(oppRepo.findByIdAndOrganizationId(oppId, orgId)).thenReturn(Optional.of(openDeal));

        AuthenticatedPrincipal owner = principal(ownerId, orgId, OrganizationRole.OWNER);

        assertThatThrownBy(() -> service.closeOpportunity(
                owner,
                oppId,
                new OpportunityService.CloseOpportunityCommand(
                        OpportunityStatus.OPEN, "Not valid", null, null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_CLOSE_OUTCOME"));

        assertThatThrownBy(() -> service.closeOpportunity(
                owner,
                oppId,
                new OpportunityService.CloseOpportunityCommand(
                        OpportunityStatus.CLOSED_WON, "   ", null, null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("MISSING_CLOSE_REASON"));

        assertThatThrownBy(() -> service.reopenOpportunity(
                owner,
                oppId,
                new OpportunityService.ReopenOpportunityCommand("Need retry"),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("NOT_CLOSED"));
    }
}
