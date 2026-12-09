package com.callos.platform.device;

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
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TokenCryptoService;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DeviceServiceTest {

    private final DevicePairingTokenRepository pairingTokenRepository =
            mock(DevicePairingTokenRepository.class);
    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final DeviceCredentialRepository credentialRepository =
            mock(DeviceCredentialRepository.class);
    private final OrganizationRepository organizationRepository = mock(OrganizationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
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
    private final AuditService auditService = mock(AuditService.class);

    private final DeviceService service = new DeviceService(
            pairingTokenRepository,
            deviceRepository,
            credentialRepository,
            organizationRepository,
            userRepository,
            membershipRepository,
            tokenCryptoService,
            rateLimiter,
            auditService);

    private AuthenticatedPrincipal principal(UUID userId, UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                userId,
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
    void employeeCanGenerateSelfPairingTokenButCannotGenerateForAnotherEmployee() {
        UUID orgId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        AuthenticatedPrincipal emp = principal(empId, orgId, OrganizationRole.EMPLOYEE);

        assertThatThrownBy(() -> service.createPairingToken(emp, otherId, "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        MembershipEntity membership = new MembershipEntity(
                UUID.randomUUID(), orgId, empId, OrganizationRole.EMPLOYEE, null, "ACTIVE", 0L, Instant.now(), Instant.now());
        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-123456", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());

        when(membershipRepository.findByOrganizationIdAndUserId(orgId, empId))
                .thenReturn(Optional.of(membership));
        when(organizationRepository.findById(orgId)).thenReturn(Optional.of(org));

        DeviceService.PairingTokenView view = service.createPairingToken(emp, null, "1.1.1.1");
        assertThat(view.pairingToken()).startsWith("PAIR-");
        assertThat(view.organizationCode()).isEqualTo("ORG-123456");
        assertThat(view.targetUserId()).isEqualTo(empId);
    }

    @Test
    void rejectsExpiredOrUsedPairingToken() {
        String raw = "PAIR-EXPIRED";
        String hash = tokenCryptoService.sha256Hex(raw);
        DevicePairingTokenEntity expired = new DevicePairingTokenEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                hash,
                Instant.now().minusSeconds(60),
                UUID.randomUUID(),
                Instant.now().minusSeconds(660));
        when(pairingTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> service.pairDevice(
                new DeviceService.PairDeviceCommand(raw, "app-dev-1", "Pixel 8", "14", "1.0.0", false, "Metadata only"),
                "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_PAIRING_TOKEN"));
    }

    @Test
    void revokingDeviceMarksRevokedAndRevokesActiveCredentials() {
        UUID orgId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        DeviceEntity device = new DeviceEntity(
                deviceId, orgId, userId, "app-1", "Samsung A54", "14", "1.0.0", false, null, "ACTIVE", Instant.now(), Instant.now());

        when(deviceRepository.findByIdAndOrganizationId(deviceId, orgId)).thenReturn(Optional.of(device));
        when(userRepository.findById(userId)).thenReturn(Optional.of(new UserEntity(
                userId, "emp@example.com", "emp@example.com", "Emp", "hash", true, "ACTIVE", 0L, Instant.now(), Instant.now())));

        DeviceService.DeviceView revoked =
                service.revokeDevice(principal(UUID.randomUUID(), orgId, OrganizationRole.ADMIN), deviceId, "1.1.1.1");

        assertThat(revoked.status()).isEqualTo("REVOKED");
        verify(credentialRepository).updateActiveStatusForDevice(eq(deviceId), eq("REVOKED"), any(Instant.class));
    }
}
