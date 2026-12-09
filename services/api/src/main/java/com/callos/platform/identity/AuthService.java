package com.callos.platform.identity;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.AppProperties;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.organization.TeamManagerRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TokenCryptoService;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles user registration, login, refresh-token rotation + reuse detection, organization
 * context switching, password reset, and password change (AUTH-001..AUTH-010, SET-004).
 */
@Service
public class AuthService {

    private static final Duration AUTH_RATE_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_LOGIN_ATTEMPTS = 10;
    private static final int MAX_REGISTER_ATTEMPTS = 10;
    private static final int MAX_RESET_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final RefreshSessionRepository refreshSessionRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final TeamManagerRepository teamManagerRepository;
    private final TokenCryptoService tokenCryptoService;
    private final RateLimiterPort rateLimiter;
    private final EmailPort emailPort;
    private final AuditService auditService;
    private final AppProperties properties;

    public AuthService(
            UserRepository userRepository,
            RefreshSessionRepository refreshSessionRepository,
            PasswordResetTokenRepository passwordResetTokenRepository,
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            TeamManagerRepository teamManagerRepository,
            TokenCryptoService tokenCryptoService,
            RateLimiterPort rateLimiter,
            EmailPort emailPort,
            AuditService auditService,
            AppProperties properties) {
        this.userRepository = userRepository;
        this.refreshSessionRepository = refreshSessionRepository;
        this.passwordResetTokenRepository = passwordResetTokenRepository;
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.teamManagerRepository = teamManagerRepository;
        this.tokenCryptoService = tokenCryptoService;
        this.rateLimiter = rateLimiter;
        this.emailPort = emailPort;
        this.auditService = auditService;
        this.properties = properties;
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthSessionResult register(
            String email, String fullName, String rawPassword, String ipAddress, String userAgent) {
        rateLimiter.assertAllowed("auth:register", ipAddress, MAX_REGISTER_ATTEMPTS, AUTH_RATE_WINDOW);

        String trimmedEmail = email.trim();
        String normalizedEmail = normalizeEmail(trimmedEmail);
        validatePasswordPolicy(rawPassword);

        if (userRepository.existsByEmailNormalized(normalizedEmail)) {
            auditService.record(
                    null,
                    null,
                    null,
                    "AUTH_REGISTER_REJECTED",
                    "User",
                    null,
                    Map.of("reason", "duplicate_identifier"),
                    ipAddress);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "REGISTRATION_FAILED",
                    "Unable to complete registration with the provided details");
        }

        Instant now = Instant.now();
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                trimmedEmail,
                normalizedEmail,
                fullName.trim(),
                tokenCryptoService.hashPassword(rawPassword),
                false,
                "ACTIVE",
                0L,
                now,
                now);
        userRepository.save(user);

        auditService.record(
                null,
                user.getId(),
                user.getEmail(),
                "AUTH_REGISTER",
                "User",
                user.getId().toString(),
                Map.of(),
                ipAddress);

        return issueNewSession(user, null, ipAddress, userAgent);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthSessionResult login(
            String email, String rawPassword, UUID requestedOrgId, String ipAddress, String userAgent) {
        String normalizedEmail = normalizeEmail(email);
        rateLimiter.assertAllowed(
                "auth:login", ipAddress + ":" + normalizedEmail, MAX_LOGIN_ATTEMPTS, AUTH_RATE_WINDOW);

        Optional<UserEntity> maybeUser = userRepository.findByEmailNormalized(normalizedEmail);
        if (maybeUser.isEmpty()
                || !maybeUser.get().isActive()
                || !tokenCryptoService.matchesPassword(rawPassword, maybeUser.get().getPasswordHash())) {
            auditService.record(
                    null,
                    maybeUser.map(UserEntity::getId).orElse(null),
                    null,
                    "AUTH_LOGIN_FAILED",
                    "User",
                    null,
                    Map.of("reason", "invalid_credentials"),
                    ipAddress);
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_CREDENTIALS",
                    "Invalid email or password");
        }

        UserEntity user = maybeUser.get();
        List<MembershipSummary> memberships = loadActiveMemberships(user.getId());
        UUID selectedOrgId = resolveInitialOrg(memberships, requestedOrgId);

        auditService.record(
                selectedOrgId,
                user.getId(),
                user.getEmail(),
                "AUTH_LOGIN_SUCCESS",
                "User",
                user.getId().toString(),
                Map.of(),
                ipAddress);

        return issueNewSession(user, selectedOrgId, ipAddress, userAgent);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public AuthSessionResult refresh(
            String rawRefreshToken,
            String originHeader,
            String requestedWithHeader,
            String ipAddress,
            String userAgent) {
        validateCookieEndpointCsrf(originHeader, requestedWithHeader);
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "Refresh session is missing");
        }

        Instant now = Instant.now();
        String tokenHash = tokenCryptoService.sha256Hex(rawRefreshToken.trim());
        RefreshSessionEntity session = refreshSessionRepository
                .findByTokenHash(tokenHash)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "Session is invalid or expired"));

        if (session.getRevokedAt() != null || session.getReplacedByTokenHash() != null) {
            refreshSessionRepository.revokeFamily(session.getFamilyId(), now);
            auditService.record(
                    session.getActiveOrganizationId(),
                    session.getUserId(),
                    null,
                    "AUTH_REFRESH_REUSE_DETECTED",
                    "RefreshSession",
                    session.getFamilyId().toString(),
                    Map.of("revokedFamily", true),
                    ipAddress);
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "SESSION_REVOKED", "Session is no longer valid");
        }

        if (session.getExpiresAt().isBefore(now)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "SESSION_EXPIRED", "Session has expired");
        }

        UserEntity user = userRepository
                .findById(session.getUserId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "INVALID_SESSION", "Account is inactive"));

        UUID candidateOrgId = session.getActiveOrganizationId();
        List<MembershipSummary> memberships = loadActiveMemberships(user.getId());
        UUID activeOrgId = (candidateOrgId != null
                && memberships.stream().anyMatch(m -> m.organizationId().equals(candidateOrgId)))
                ? candidateOrgId
                : null;

        String nextRawRefresh = tokenCryptoService.generateOpaqueToken();
        String nextHash = tokenCryptoService.sha256Hex(nextRawRefresh);

        session.setRevokedAt(now);
        session.setReplacedByTokenHash(nextHash);
        refreshSessionRepository.save(session);

        RefreshSessionEntity rotated = new RefreshSessionEntity(
                UUID.randomUUID(),
                user.getId(),
                activeOrgId,
                session.getFamilyId(),
                nextHash,
                now.plusSeconds(properties.auth().refreshTokenTtlSeconds()),
                userAgent,
                ipAddress,
                now);
        refreshSessionRepository.save(rotated);

        String accessToken = tokenCryptoService.createAccessToken(
                user.getId(), user.getEmail(), user.getTokenVersion(), activeOrgId, session.getFamilyId());

        return new AuthSessionResult(
                accessToken,
                nextRawRefresh,
                buildUserSessionView(user, activeOrgId, memberships));
    }

    @Transactional
    public void logout(
            String rawRefreshToken, String originHeader, String requestedWithHeader, String ipAddress) {
        validateCookieEndpointCsrf(originHeader, requestedWithHeader);
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        String tokenHash = tokenCryptoService.sha256Hex(rawRefreshToken.trim());
        refreshSessionRepository.findByTokenHash(tokenHash).ifPresent(session -> {
            refreshSessionRepository.revokeFamily(session.getFamilyId(), Instant.now());
            auditService.record(
                    session.getActiveOrganizationId(),
                    session.getUserId(),
                    null,
                    "AUTH_LOGOUT",
                    "RefreshSession",
                    session.getFamilyId().toString(),
                    Map.of(),
                    ipAddress);
        });
    }

    @Transactional
    public AuthSessionResult switchOrganization(
            AuthenticatedPrincipal principal,
            UUID organizationId,
            String rawRefreshToken,
            String ipAddress) {
        UserEntity user = userRepository
                .findById(principal.userId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "User is not active"));

        List<MembershipSummary> memberships = loadActiveMemberships(user.getId());
        boolean hasMembership = memberships.stream()
                .anyMatch(m -> m.organizationId().equals(organizationId));
        if (!hasMembership) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ORGANIZATION_ACCESS_DENIED",
                    "You do not have active membership in the requested organization");
        }

        UUID familyId = UUID.randomUUID();
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            String tokenHash = tokenCryptoService.sha256Hex(rawRefreshToken.trim());
            Optional<RefreshSessionEntity> sessionOpt = refreshSessionRepository.findByTokenHash(tokenHash);
            if (sessionOpt.isPresent()
                    && sessionOpt.get().getUserId().equals(user.getId())
                    && sessionOpt.get().getRevokedAt() == null) {
                RefreshSessionEntity session = sessionOpt.get();
                session.setActiveOrganizationId(organizationId);
                refreshSessionRepository.save(session);
                familyId = session.getFamilyId();
            }
        }

        auditService.record(
                organizationId,
                user.getId(),
                user.getEmail(),
                "AUTH_ORG_SWITCHED",
                "Organization",
                organizationId.toString(),
                Map.of(),
                ipAddress);

        String accessToken = tokenCryptoService.createAccessToken(
                user.getId(), user.getEmail(), user.getTokenVersion(), organizationId, familyId);

        return new AuthSessionResult(
                accessToken, null, buildUserSessionView(user, organizationId, memberships));
    }

    @Transactional
    public void forgotPassword(String email, String ipAddress) {
        String normalizedEmail = normalizeEmail(email);
        rateLimiter.assertAllowed(
                "auth:forgot", ipAddress + ":" + normalizedEmail, MAX_RESET_ATTEMPTS, AUTH_RATE_WINDOW);

        Optional<UserEntity> maybeUser = userRepository.findByEmailNormalized(normalizedEmail);
        if (maybeUser.isEmpty() || !maybeUser.get().isActive()) {
            return;
        }

        UserEntity user = maybeUser.get();
        Instant now = Instant.now();
        passwordResetTokenRepository.invalidateActiveForUser(user.getId(), now);

        String rawToken = tokenCryptoService.generateOpaqueToken();
        String tokenHash = tokenCryptoService.sha256Hex(rawToken);
        PasswordResetTokenEntity resetToken = new PasswordResetTokenEntity(
                UUID.randomUUID(),
                user.getId(),
                tokenHash,
                now.plusSeconds(properties.auth().passwordResetTtlSeconds()),
                now);
        passwordResetTokenRepository.save(resetToken);

        String resetUrl = properties.webBaseUrl().replaceAll("/+$", "")
                + "/reset-password?token=" + rawToken;
        emailPort.sendPasswordResetEmail(
                new EmailPort.PasswordResetEmail(user.getEmail(), user.getFullName(), resetUrl));

        auditService.record(
                null,
                user.getId(),
                user.getEmail(),
                "AUTH_PASSWORD_RESET_REQUESTED",
                "User",
                user.getId().toString(),
                Map.of(),
                ipAddress);
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, String ipAddress) {
        rateLimiter.assertAllowed("auth:reset", ipAddress, MAX_RESET_ATTEMPTS, AUTH_RATE_WINDOW);
        validatePasswordPolicy(newPassword);

        if (rawToken == null || rawToken.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN", "Password reset token is invalid or expired");
        }

        Instant now = Instant.now();
        String tokenHash = tokenCryptoService.sha256Hex(rawToken.trim());
        PasswordResetTokenEntity tokenEntity = passwordResetTokenRepository
                .findByTokenHash(tokenHash)
                .filter(t -> t.getUsedAt() == null && !t.getExpiresAt().isBefore(now))
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RESET_TOKEN",
                        "Password reset token is invalid or expired"));

        UserEntity user = userRepository
                .findById(tokenEntity.getUserId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RESET_TOKEN",
                        "Password reset token is invalid or expired"));

        tokenEntity.setUsedAt(now);
        passwordResetTokenRepository.save(tokenEntity);

        user.setPasswordHash(tokenCryptoService.hashPassword(newPassword));
        user.bumpTokenVersion();
        user.setUpdatedAt(now);
        userRepository.save(user);

        refreshSessionRepository.revokeAllForUser(user.getId(), now);

        auditService.record(
                null,
                user.getId(),
                user.getEmail(),
                "AUTH_PASSWORD_RESET_COMPLETED",
                "User",
                user.getId().toString(),
                Map.of(),
                ipAddress);
    }

    @Transactional
    public AuthSessionResult changePassword(
            AuthenticatedPrincipal principal,
            String currentPassword,
            String newPassword,
            String ipAddress,
            String userAgent) {
        validatePasswordPolicy(newPassword);

        UserEntity user = userRepository
                .findById(principal.userId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "User is not active"));

        if (!tokenCryptoService.matchesPassword(currentPassword, user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD",
                    "Current password is incorrect");
        }
        if (tokenCryptoService.matchesPassword(newPassword, user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_UNCHANGED",
                    "New password must differ from the current password");
        }

        Instant now = Instant.now();
        user.setPasswordHash(tokenCryptoService.hashPassword(newPassword));
        user.bumpTokenVersion();
        user.setUpdatedAt(now);
        userRepository.save(user);

        refreshSessionRepository.revokeAllForUser(user.getId(), now);

        auditService.record(
                principal.activeOrganizationId(),
                user.getId(),
                user.getEmail(),
                "AUTH_PASSWORD_CHANGED",
                "User",
                user.getId().toString(),
                Map.of(),
                ipAddress);

        return issueNewSession(user, principal.activeOrganizationId(), ipAddress, userAgent);
    }

    @Transactional(readOnly = true)
    public UserSessionView getMe(AuthenticatedPrincipal principal) {
        UserEntity user = userRepository
                .findById(principal.userId())
                .filter(UserEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "User is not active"));

        List<MembershipSummary> memberships = loadActiveMemberships(user.getId());
        return buildUserSessionView(user, principal.activeOrganizationId(), memberships);
    }

    public AuthSessionResult issueNewSession(
            UserEntity user, UUID activeOrgId, String ipAddress, String userAgent) {
        Instant now = Instant.now();
        UUID familyId = UUID.randomUUID();
        String rawRefresh = tokenCryptoService.generateOpaqueToken();
        String refreshHash = tokenCryptoService.sha256Hex(rawRefresh);

        RefreshSessionEntity session = new RefreshSessionEntity(
                UUID.randomUUID(),
                user.getId(),
                activeOrgId,
                familyId,
                refreshHash,
                now.plusSeconds(properties.auth().refreshTokenTtlSeconds()),
                userAgent,
                ipAddress,
                now);
        refreshSessionRepository.save(session);

        String accessToken = tokenCryptoService.createAccessToken(
                user.getId(), user.getEmail(), user.getTokenVersion(), activeOrgId, familyId);

        List<MembershipSummary> memberships = loadActiveMemberships(user.getId());
        return new AuthSessionResult(
                accessToken, rawRefresh, buildUserSessionView(user, activeOrgId, memberships));
    }

    public void validatePasswordPolicy(String rawPassword) {
        if (!tokenCryptoService.meetsPasswordPolicy(rawPassword)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "WEAK_PASSWORD",
                    "Password must be 8-128 characters and include uppercase, lowercase, and a number");
        }
    }

    private void validateCookieEndpointCsrf(String originHeader, String requestedWithHeader) {
        if (requestedWithHeader == null || requestedWithHeader.isBlank()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "CSRF_VALIDATION_FAILED",
                    "Missing required request verification header");
        }
        if (originHeader != null && !originHeader.isBlank()) {
            String normalizedOrigin = normalizeOrigin(originHeader);
            boolean allowed = properties.cors().allowedOrigins().stream()
                    .map(String::trim)
                    .anyMatch(o -> o.equalsIgnoreCase(normalizedOrigin));
            if (!allowed) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "CSRF_ORIGIN_REJECTED",
                        "Request origin is not authorized");
            }
        }
    }

    private String normalizeOrigin(String rawOrigin) {
        try {
            URI uri = URI.create(rawOrigin.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return rawOrigin.trim();
            }
            return uri.getPort() > 0
                    ? uri.getScheme() + "://" + uri.getHost() + ":" + uri.getPort()
                    : uri.getScheme() + "://" + uri.getHost();
        } catch (IllegalArgumentException ex) {
            return rawOrigin.trim();
        }
    }

    private List<MembershipSummary> loadActiveMemberships(UUID userId) {
        List<MembershipEntity> memberships =
                membershipRepository.findByUserIdAndStatusOrderByCreatedAtAsc(userId, "ACTIVE");
        if (memberships.isEmpty()) {
            return List.of();
        }
        List<UUID> orgIds = memberships.stream().map(MembershipEntity::getOrganizationId).toList();
        Map<UUID, OrganizationEntity> orgsById = organizationRepository.findAllById(orgIds).stream()
                .filter(OrganizationEntity::isActive)
                .collect(java.util.stream.Collectors.toMap(OrganizationEntity::getId, o -> o));

        return memberships.stream()
                .filter(m -> orgsById.containsKey(m.getOrganizationId()))
                .map(m -> {
                    OrganizationEntity org = orgsById.get(m.getOrganizationId());
                    Set<String> caps = RolePermissionPolicy.capabilitiesFor(m.getRole()).stream()
                            .map(Capability::getCode)
                            .collect(java.util.stream.Collectors.toUnmodifiableSet());
                    return new MembershipSummary(
                            m.getId(),
                            org.getId(),
                            org.getName(),
                            org.getOrganizationCode(),
                            org.getTimezone(),
                            m.getRole(),
                            caps,
                            m.getTeamId());
                })
                .toList();
    }

    private UUID resolveInitialOrg(List<MembershipSummary> memberships, UUID requestedOrgId) {
        if (requestedOrgId != null) {
            boolean matches = memberships.stream()
                    .anyMatch(m -> m.organizationId().equals(requestedOrgId));
            if (!matches) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "ORGANIZATION_ACCESS_DENIED",
                        "You do not have active membership in the requested organization");
            }
            return requestedOrgId;
        }
        return memberships.size() == 1 ? memberships.get(0).organizationId() : null;
    }

    private UserSessionView buildUserSessionView(
            UserEntity user, UUID activeOrgId, List<MembershipSummary> memberships) {
        MembershipSummary activeMembership = activeOrgId == null
                ? null
                : memberships.stream()
                        .filter(m -> m.organizationId().equals(activeOrgId))
                        .findFirst()
                        .orElse(null);

        return new UserSessionView(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.isEmailVerified(),
                activeMembership != null ? activeMembership.organizationId() : null,
                activeMembership != null ? activeMembership.role() : null,
                activeMembership != null ? activeMembership.capabilities() : Set.of(),
                memberships);
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public record MembershipSummary(
            UUID membershipId,
            UUID organizationId,
            String organizationName,
            String organizationCode,
            String timezone,
            OrganizationRole role,
            Set<String> capabilities,
            UUID teamId) {}

    public record UserSessionView(
            UUID userId,
            String email,
            String fullName,
            boolean emailVerified,
            UUID activeOrganizationId,
            OrganizationRole activeRole,
            Set<String> capabilities,
            List<MembershipSummary> memberships) {}

    public record AuthSessionResult(
            String accessToken,
            String refreshTokenRaw,
            UserSessionView user) {}
}
