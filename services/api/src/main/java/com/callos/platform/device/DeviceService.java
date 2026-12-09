package com.callos.platform.device;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.DeviceAuthenticationFilter;
import com.callos.platform.security.DevicePrincipal;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.TokenCryptoService;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages short-lived Android device pairing tokens, device enrollment, revocable credentials,
 * capability flags, and safe sync diagnostics (DEV-001..015).
 */
@Service
public class DeviceService {

    private static final String PAIR_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Duration PAIRING_TOKEN_TTL = Duration.ofMinutes(10);
    private static final Duration DEVICE_CREDENTIAL_TTL = Duration.ofDays(90);
    private static final Duration PAIR_RATE_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_PAIR_ATTEMPTS_PER_IP = 10;
    private static final int MAX_PAIR_TOKEN_GEN_PER_ORG = 30;

    private final DevicePairingTokenRepository pairingTokenRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceCredentialRepository credentialRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final TokenCryptoService tokenCryptoService;
    private final RateLimiterPort rateLimiter;
    private final AuditService auditService;

    public DeviceService(
            DevicePairingTokenRepository pairingTokenRepository,
            DeviceRepository deviceRepository,
            DeviceCredentialRepository credentialRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            MembershipRepository membershipRepository,
            TokenCryptoService tokenCryptoService,
            RateLimiterPort rateLimiter,
            AuditService auditService) {
        this.pairingTokenRepository = pairingTokenRepository;
        this.deviceRepository = deviceRepository;
        this.credentialRepository = credentialRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.tokenCryptoService = tokenCryptoService;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
    }

    @Transactional
    public PairingTokenView createPairingToken(
            AuthenticatedPrincipal principal, UUID requestedTargetUserId, String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        rateLimiter.assertAllowed(
                "devices:pair-token", orgId.toString(), MAX_PAIR_TOKEN_GEN_PER_ORG, PAIR_RATE_WINDOW);

        UUID targetUserId = (requestedTargetUserId == null) ? principal.userId() : requestedTargetUserId;
        if (!targetUserId.equals(principal.userId())
                && !principal.hasCapability(Capability.DEVICES_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only admins can generate pairing tokens for other employees");
        }
        if (targetUserId.equals(principal.userId())
                && !principal.hasCapability(Capability.DEVICES_MANAGE)
                && !principal.hasCapability(Capability.CALLS_READ_OWN)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "You do not have permission to pair a device");
        }

        MembershipEntity membership = membershipRepository
                .findByOrganizationIdAndUserId(orgId, targetUserId)
                .filter(MembershipEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "TARGET_MEMBER_NOT_ACTIVE",
                        "Target employee does not hold an active membership in this organization"));

        OrganizationEntity org = organizationRepository
                .findById(orgId)
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));

        Instant now = Instant.now();
        Instant expiresAt = now.plus(PAIRING_TOKEN_TTL);
        String rawPairingCode = generatePairingCode();
        String tokenHash = tokenCryptoService.sha256Hex(rawPairingCode);

        DevicePairingTokenEntity entity = new DevicePairingTokenEntity(
                UUID.randomUUID(),
                orgId,
                membership.getUserId(),
                tokenHash,
                expiresAt,
                principal.userId(),
                now);
        pairingTokenRepository.save(entity);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "DEVICE_PAIRING_TOKEN_CREATED",
                "DevicePairingToken",
                entity.getId().toString(),
                Map.of("targetUserId", targetUserId.toString()),
                ipAddress);

        return new PairingTokenView(
                entity.getId(),
                rawPairingCode,
                org.getOrganizationCode(),
                org.getName(),
                targetUserId,
                expiresAt);
    }

    @Transactional
    public PairDeviceResult pairDevice(PairDeviceCommand cmd, String ipAddress) {
        rateLimiter.assertAllowed("devices:pair", ipAddress, MAX_PAIR_ATTEMPTS_PER_IP, PAIR_RATE_WINDOW);

        if (cmd.pairingToken() == null || cmd.pairingToken().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_PAIRING_TOKEN",
                    "Device pairing token is invalid or expired");
        }

        Instant now = Instant.now();
        String tokenHash = tokenCryptoService.sha256Hex(cmd.pairingToken().trim());
        DevicePairingTokenEntity token = pairingTokenRepository
                .findByTokenHash(tokenHash)
                .filter(t -> t.getUsedAt() == null && !t.getExpiresAt().isBefore(now))
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_PAIRING_TOKEN",
                        "Device pairing token is invalid or expired"));

        OrganizationEntity org = organizationRepository
                .findById(token.getOrganizationId())
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "ORGANIZATION_INACTIVE",
                        "Organization is no longer active"));

        UserEntity user = userRepository
                .findById(token.getUserId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "USER_INACTIVE",
                        "User account is inactive"));

        MembershipEntity membership = membershipRepository
                .findByOrganizationIdAndUserId(org.getId(), user.getId())
                .filter(MembershipEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.FORBIDDEN,
                        "MEMBERSHIP_INACTIVE",
                        "Employee membership is no longer active"));

        DeviceEntity device = deviceRepository
                .findByOrganizationIdAndAppDeviceId(org.getId(), cmd.appDeviceId().trim())
                .map(existing -> {
                    existing.setUserId(membership.getUserId());
                    existing.setModel(cmd.model().trim());
                    existing.setOsVersion(cmd.osVersion().trim());
                    existing.setAppVersion(cmd.appVersion().trim());
                    existing.setRecordingCapable(Boolean.TRUE.equals(cmd.recordingCapable()));
                    existing.setCapabilityNotes(trimToNull(cmd.capabilityNotes()));
                    existing.setStatus("ACTIVE");
                    existing.setRevokedAt(null);
                    existing.setRevokedByUserId(null);
                    existing.setLastSeenAt(now);
                    existing.setUpdatedAt(now);
                    return existing;
                })
                .orElseGet(() -> {
                    DeviceEntity created = new DeviceEntity(
                            UUID.randomUUID(),
                            org.getId(),
                            membership.getUserId(),
                            cmd.appDeviceId().trim(),
                            cmd.model().trim(),
                            cmd.osVersion().trim(),
                            cmd.appVersion().trim(),
                            Boolean.TRUE.equals(cmd.recordingCapable()),
                            trimToNull(cmd.capabilityNotes()),
                            "ACTIVE",
                            now,
                            now);
                    created.setLastSeenAt(now);
                    return created;
                });
        deviceRepository.save(device);

        // Rotate any previously active credentials for this device
        credentialRepository.updateActiveStatusForDevice(device.getId(), "ROTATED", now);

        String rawDeviceToken =
                DeviceAuthenticationFilter.DEVICE_TOKEN_PREFIX + tokenCryptoService.generateOpaqueToken();
        String credentialHash = tokenCryptoService.sha256Hex(rawDeviceToken);
        Instant credentialExpiresAt = now.plus(DEVICE_CREDENTIAL_TTL);

        DeviceCredentialEntity credential = new DeviceCredentialEntity(
                UUID.randomUUID(),
                org.getId(),
                device.getId(),
                credentialHash,
                "ACTIVE",
                credentialExpiresAt,
                now);
        credentialRepository.save(credential);

        token.setUsedAt(now);
        pairingTokenRepository.save(token);

        auditService.record(
                org.getId(),
                user.getId(),
                user.getEmail(),
                "DEVICE_PAIRED",
                "Device",
                device.getId().toString(),
                Map.of(
                        "model", device.getModel(),
                        "osVersion", device.getOsVersion(),
                        "recordingCapable", device.isRecordingCapable()),
                ipAddress);

        return new PairDeviceResult(
                device.getId(),
                org.getId(),
                org.getName(),
                org.getOrganizationCode(),
                user.getId(),
                user.getFullName(),
                rawDeviceToken,
                credentialExpiresAt);
    }

    @Transactional(readOnly = true)
    public List<DeviceView> listDevices(AuthenticatedPrincipal principal) {
        UUID orgId = principal.activeOrganizationId();
        List<DeviceEntity> devices;
        if (principal.hasCapability(Capability.DEVICES_MANAGE)) {
            devices = deviceRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);
        } else if (principal.hasCapability(Capability.CALLS_READ_OWN)) {
            devices = deviceRepository.findByOrganizationIdAndUserIdOrderByCreatedAtDesc(
                    orgId, principal.userId());
        } else {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to view devices");
        }

        if (devices.isEmpty()) {
            return List.of();
        }
        List<UUID> userIds = devices.stream().map(DeviceEntity::getUserId).distinct().toList();
        Map<UUID, UserEntity> usersById = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        return devices.stream()
                .map(d -> toView(d, usersById.get(d.getUserId())))
                .toList();
    }

    @Transactional
    public DeviceView revokeDevice(
            AuthenticatedPrincipal principal, UUID deviceId, String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        DeviceEntity device = deviceRepository
                .findByIdAndOrganizationId(deviceId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "DEVICE_NOT_FOUND", "Device not found"));

        Instant now = Instant.now();
        device.setStatus("REVOKED");
        device.setRevokedAt(now);
        device.setRevokedByUserId(principal.userId());
        device.setUpdatedAt(now);
        deviceRepository.save(device);

        credentialRepository.updateActiveStatusForDevice(device.getId(), "REVOKED", now);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "DEVICE_REVOKED",
                "Device",
                device.getId().toString(),
                Map.of("targetUserId", device.getUserId().toString(), "model", device.getModel()),
                ipAddress);

        UserEntity owner = userRepository.findById(device.getUserId()).orElse(null);
        return toView(device, owner);
    }

    @Transactional
    public void updateSyncStatus(
            DevicePrincipal devicePrincipal,
            Boolean recordingCapable,
            String capabilityNotes,
            String appVersion,
            String osVersion,
            String errorCategory,
            String errorMessage) {
        DeviceEntity device = deviceRepository
                .findByIdAndOrganizationId(devicePrincipal.deviceId(), devicePrincipal.organizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "DEVICE_UNAUTHORIZED", "Device not found"));

        Instant now = Instant.now();
        device.setLastSeenAt(now);
        if (recordingCapable != null) {
            device.setRecordingCapable(recordingCapable);
        }
        if (capabilityNotes != null) {
            device.setCapabilityNotes(trimToNull(capabilityNotes));
        }
        if (appVersion != null && !appVersion.isBlank()) {
            device.setAppVersion(appVersion.trim());
        }
        if (osVersion != null && !osVersion.isBlank()) {
            device.setOsVersion(osVersion.trim());
        }
        device.setLastSyncErrorCategory(trimToNull(errorCategory));
        device.setLastSyncErrorMessage(trimToNull(errorMessage));
        device.setUpdatedAt(now);
        deviceRepository.save(device);
    }

    private String generatePairingCode() {
        StringBuilder sb = new StringBuilder("PAIR-");
        for (int i = 0; i < 10; i++) {
            sb.append(PAIR_ALPHABET.charAt(SECURE_RANDOM.nextInt(PAIR_ALPHABET.length())));
        }
        return sb.toString();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static DeviceView toView(DeviceEntity d, UserEntity user) {
        return new DeviceView(
                d.getId(),
                d.getOrganizationId(),
                d.getUserId(),
                user != null ? user.getFullName() : "",
                user != null ? user.getEmail() : "",
                d.getAppDeviceId(),
                d.getModel(),
                d.getOsVersion(),
                d.getAppVersion(),
                d.isRecordingCapable(),
                d.getCapabilityNotes(),
                d.getStatus(),
                d.getLastSeenAt(),
                d.getLastSyncAt(),
                d.getLastSyncErrorCategory(),
                d.getLastSyncErrorMessage(),
                d.getRevokedAt(),
                d.getCreatedAt());
    }

    public record PairingTokenView(
            UUID id,
            String pairingToken,
            String organizationCode,
            String organizationName,
            UUID targetUserId,
            Instant expiresAt) {}

    public record PairDeviceCommand(
            String pairingToken,
            String appDeviceId,
            String model,
            String osVersion,
            String appVersion,
            Boolean recordingCapable,
            String capabilityNotes) {}

    public record PairDeviceResult(
            UUID deviceId,
            UUID organizationId,
            String organizationName,
            String organizationCode,
            UUID userId,
            String employeeName,
            String deviceToken,
            Instant expiresAt) {}

    public record DeviceView(
            UUID id,
            UUID organizationId,
            UUID userId,
            String employeeName,
            String employeeEmail,
            String appDeviceId,
            String model,
            String osVersion,
            String appVersion,
            boolean recordingCapable,
            String capabilityNotes,
            String status,
            Instant lastSeenAt,
            Instant lastSyncAt,
            String lastSyncErrorCategory,
            String lastSyncErrorMessage,
            Instant revokedAt,
            Instant createdAt) {}
}
