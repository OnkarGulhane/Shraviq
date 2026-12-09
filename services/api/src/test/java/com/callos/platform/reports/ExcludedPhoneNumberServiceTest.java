package com.callos.platform.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallType;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class ExcludedPhoneNumberServiceTest {

    private final ExcludedPhoneNumberRepository repo = mock(ExcludedPhoneNumberRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final ExcludedPhoneNumberService service =
            new ExcludedPhoneNumberService(repo, userRepo, auditService);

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
    void restrictsMutationsToOwnerAndAdminAndBlocksDuplicateNormalizedNumbers() {
        UUID orgId = UUID.randomUUID();
        assertThatThrownBy(() -> service.addExcludedNumber(
                principal(orgId, OrganizationRole.MANAGER), "9876543210", "Personal", "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        when(repo.existsByOrganizationIdAndPhoneNormalized(orgId, "+919876543210")).thenReturn(true);

        assertThatThrownBy(() -> service.addExcludedNumber(
                principal(orgId, OrganizationRole.OWNER), "+91 98765-43210", "Internal", "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("DUPLICATE_EXCLUDED_NUMBER"));
    }

    @Test
    void matcherChecksNormalizedAndOriginalPhoneForms() {
        ExcludedPhoneNumberService.ExcludedMatcher matcher =
                new ExcludedPhoneNumberService.ExcludedMatcher(
                        Set.of("+919811100099"), Set.of("09811100099"));

        CallEventEntity matchingCall = new CallEventEntity(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), CallType.INCOMING, "9811100099", "+919811100099",
                Instant.now(), "+05:30", 12, "SIM1", "ANDROID", "1.0",
                Instant.now(), Instant.now(), Instant.now());
        CallEventEntity allowedCall = new CallEventEntity(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), CallType.INCOMING, "9876543210", "+919876543210",
                Instant.now(), "+05:30", 60, "SIM1", "ANDROID", "1.0",
                Instant.now(), Instant.now(), Instant.now());

        assertThat(matcher.matches(matchingCall)).isTrue();
        assertThat(matcher.matches(allowedCall)).isFalse();
    }
}
