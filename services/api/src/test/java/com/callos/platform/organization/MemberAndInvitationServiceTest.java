package com.callos.platform.organization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.AppProperties;
import com.callos.platform.identity.AuthService;
import com.callos.platform.identity.EmailPort;
import com.callos.platform.identity.RefreshSessionRepository;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TokenCryptoService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MemberAndInvitationServiceTest {

    private final OrganizationRepository organizationRepository = mock(OrganizationRepository.class);
    private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
    private final TeamRepository teamRepository = mock(TeamRepository.class);
    private final TeamManagerRepository teamManagerRepository = mock(TeamManagerRepository.class);
    private final InvitationRepository invitationRepository = mock(InvitationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final RefreshSessionRepository refreshSessionRepository = mock(RefreshSessionRepository.class);
    private final AuthorizationService authorizationService = new AuthorizationService();
    private final AuthService authService = mock(AuthService.class);
    private final AppProperties properties = new AppProperties(
            "callos",
            "test",
            "api",
            "0.1.0",
            "v1",
            "http://localhost:3000",
            new AppProperties.CorsProperties(List.of("http://localhost:3000")),
            new AppProperties.AuthProperties(
                    "01234567890123456789012345678901", 900L, 604800L, "callos_refresh", false, 1800L, 604800L),
            AppProperties.EmailProperties.defaults());
    private final TokenCryptoService tokenCryptoService = new TokenCryptoService(properties);
    private final RateLimiterPort rateLimiter = mock(RateLimiterPort.class);
    private final EmailPort emailPort = mock(EmailPort.class);
    private final AuditService auditService = mock(AuditService.class);

    private final MemberAndInvitationService service = new MemberAndInvitationService(
            organizationRepository,
            membershipRepository,
            teamRepository,
            teamManagerRepository,
            invitationRepository,
            userRepository,
            refreshSessionRepository,
            authorizationService,
            authService,
            tokenCryptoService,
            rateLimiter,
            emailPort,
            auditService,
            properties);

    private AuthenticatedPrincipal principal(UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                UUID.randomUUID(),
                "actor@example.com",
                "Actor",
                orgId,
                UUID.randomUUID(),
                role,
                RolePermissionPolicy.capabilitiesFor(role),
                null,
                Set.of());
    }

    @Test
    void protectsLastActiveOwnerFromDemotionOrDeactivation() {
        UUID orgId = UUID.randomUUID();
        UUID ownerMembershipId = UUID.randomUUID();
        MembershipEntity ownerMembership = new MembershipEntity(
                ownerMembershipId,
                orgId,
                UUID.randomUUID(),
                OrganizationRole.OWNER,
                null,
                "ACTIVE",
                0L,
                Instant.now(),
                Instant.now());

        when(membershipRepository.findByIdAndOrganizationId(ownerMembershipId, orgId))
                .thenReturn(Optional.of(ownerMembership));
        when(membershipRepository.countByOrganizationIdAndRoleAndStatus(
                orgId, OrganizationRole.OWNER, "ACTIVE"))
                .thenReturn(1L);

        AuthenticatedPrincipal owner = principal(orgId, OrganizationRole.OWNER);

        assertThatThrownBy(() -> service.updateMember(
                owner,
                ownerMembershipId,
                new MemberAndInvitationService.UpdateMemberCommand(
                        OrganizationRole.ADMIN, null, null, null, null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(((ApiException) ex).getCode()).isEqualTo("LAST_OWNER_PROTECTED");
                });
    }

    @Test
    void forbidsAdminFromInvitingOrModifyingAnOwner() {
        UUID orgId = UUID.randomUUID();
        AuthenticatedPrincipal admin = principal(orgId, OrganizationRole.ADMIN);

        assertThatThrownBy(() -> service.createInvitation(
                admin,
                new MemberAndInvitationService.CreateInvitationCommand(
                        "newowner@example.com", OrganizationRole.OWNER, null),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("ROLE_ASSIGNMENT_FORBIDDEN"));
    }

    @Test
    void revokesOrgRefreshSessionsImmediatelyWhenMemberIsDeactivated() {
        UUID orgId = UUID.randomUUID();
        UUID empUserId = UUID.randomUUID();
        UUID empMembershipId = UUID.randomUUID();
        MembershipEntity employeeMembership = new MembershipEntity(
                empMembershipId,
                orgId,
                empUserId,
                OrganizationRole.EMPLOYEE,
                null,
                "ACTIVE",
                0L,
                Instant.now(),
                Instant.now());

        when(membershipRepository.findByIdAndOrganizationId(empMembershipId, orgId))
                .thenReturn(Optional.of(employeeMembership));
        when(userRepository.findById(empUserId))
                .thenReturn(Optional.of(new UserEntity(
                        empUserId, "e@example.com", "e@example.com", "Emp", "hash", true, "ACTIVE", 0L, Instant.now(), Instant.now())));

        AuthenticatedPrincipal admin = principal(orgId, OrganizationRole.ADMIN);
        MemberAndInvitationService.MemberView updated = service.updateMember(
                admin,
                empMembershipId,
                new MemberAndInvitationService.UpdateMemberCommand(
                        null, null, null, null, "DEACTIVATED"),
                "1.1.1.1");

        assertThat(updated.status()).isEqualTo("DEACTIVATED");
        verify(refreshSessionRepository)
                .revokeForUserInOrganization(eq(empUserId), eq(orgId), any(Instant.class));
    }
}
