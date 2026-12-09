package com.callos.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.AppProperties;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.organization.TeamManagerRepository;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.TokenCryptoService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AuthServiceTest {

    private final UserRepository userRepository = mock(UserRepository.class);
    private final RefreshSessionRepository refreshSessionRepository = mock(RefreshSessionRepository.class);
    private final PasswordResetTokenRepository passwordResetTokenRepository =
            mock(PasswordResetTokenRepository.class);
    private final OrganizationRepository organizationRepository = mock(OrganizationRepository.class);
    private final MembershipRepository membershipRepository = mock(MembershipRepository.class);
    private final TeamManagerRepository teamManagerRepository = mock(TeamManagerRepository.class);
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

    private final AuthService authService = new AuthService(
            userRepository,
            refreshSessionRepository,
            passwordResetTokenRepository,
            organizationRepository,
            membershipRepository,
            teamManagerRepository,
            tokenCryptoService,
            rateLimiter,
            emailPort,
            auditService,
            properties);

    @Test
    void loginReturnsConsistentGenericErrorForUnknownEmailAndWrongPassword() {
        when(userRepository.findByEmailNormalized("missing@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login("missing@example.com", "Pass1234", null, "1.1.1.1", "ua"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getCode()).isEqualTo("INVALID_CREDENTIALS");
                    assertThat(apiEx.getMessage()).isEqualTo("Invalid email or password");
                });

        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                "real@example.com",
                "real@example.com",
                "Real User",
                tokenCryptoService.hashPassword("CorrectPass1"),
                true,
                "ACTIVE",
                0L,
                Instant.now(),
                Instant.now());
        when(userRepository.findByEmailNormalized("real@example.com")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login("real@example.com", "WrongPass1", null, "1.1.1.1", "ua"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                    assertThat(apiEx.getCode()).isEqualTo("INVALID_CREDENTIALS");
                    assertThat(apiEx.getMessage()).isEqualTo("Invalid email or password");
                });
    }

    @Test
    void refreshRevokesEntireSessionFamilyOnTokenReuseDetection() {
        UUID familyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String rawToken = "reused-raw-token";
        String tokenHash = tokenCryptoService.sha256Hex(rawToken);

        RefreshSessionEntity alreadyRotated = new RefreshSessionEntity(
                UUID.randomUUID(),
                userId,
                null,
                familyId,
                tokenHash,
                Instant.now().plusSeconds(3600),
                "ua",
                "1.1.1.1",
                Instant.now().minusSeconds(60));
        alreadyRotated.setRevokedAt(Instant.now().minusSeconds(30));
        alreadyRotated.setReplacedByTokenHash("next-hash");

        when(refreshSessionRepository.findByTokenHash(tokenHash)).thenReturn(Optional.of(alreadyRotated));

        assertThatThrownBy(() -> authService.refresh(
                rawToken, "http://localhost:3000", "callos-web", "1.1.1.1", "ua"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("SESSION_REVOKED"));

        verify(refreshSessionRepository).revokeFamily(eq(familyId), any(Instant.class));
    }

    @Test
    void refreshRejectsMissingCsrfHeaderOrUntrustedOrigin() {
        assertThatThrownBy(() -> authService.refresh("tok", "http://localhost:3000", null, "1.1.1.1", "ua"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("CSRF_VALIDATION_FAILED"));

        assertThatThrownBy(() -> authService.refresh("tok", "https://evil.example.com", "callos-web", "1.1.1.1", "ua"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("CSRF_ORIGIN_REJECTED"));
    }

    @Test
    void forgotPasswordDoesNotSendEmailOrThrowForUnknownAccount() {
        when(userRepository.findByEmailNormalized("unknown@example.com")).thenReturn(Optional.empty());

        authService.forgotPassword("unknown@example.com", "1.1.1.1");

        verify(emailPort, never()).sendPasswordResetEmail(any());
        verify(passwordResetTokenRepository, never()).save(any());
    }

    @Test
    void resetPasswordRejectsExpiredOrAlreadyUsedToken() {
        String raw = "expired-token";
        String hash = tokenCryptoService.sha256Hex(raw);
        PasswordResetTokenEntity expired = new PasswordResetTokenEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                hash,
                Instant.now().minusSeconds(10),
                Instant.now().minusSeconds(1810));
        when(passwordResetTokenRepository.findByTokenHash(hash)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.resetPassword(raw, "NewValidPass1", "1.1.1.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo("INVALID_RESET_TOKEN"));
    }
}
