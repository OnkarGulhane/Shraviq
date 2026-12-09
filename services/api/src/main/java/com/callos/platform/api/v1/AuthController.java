package com.callos.platform.api.v1;

import com.callos.platform.identity.AuthService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Versioned authentication and active-session lifecycle endpoints under {@code /api/v1/auth}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Registration, login, session rotation, password reset, and active org switching")
public class AuthController {

    private final AuthService authService;
    private final AuthorizationService authorizationService;
    private final AuthCookieHelper cookieHelper;

    public AuthController(
            AuthService authService,
            AuthorizationService authorizationService,
            AuthCookieHelper cookieHelper) {
        this.authService = authService;
        this.authorizationService = authorizationService;
        this.cookieHelper = cookieHelper;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account")
    public ResponseEntity<AuthTokenResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {
        AuthService.AuthSessionResult result = authService.register(
                request.email(),
                request.fullName(),
                request.password(),
                ClientRequestMetadata.extractIp(httpRequest),
                ClientRequestMetadata.extractUserAgent(httpRequest));
        return withRefreshCookie(HttpStatus.CREATED, result);
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with email and password")
    public ResponseEntity<AuthTokenResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        AuthService.AuthSessionResult result = authService.login(
                request.email(),
                request.password(),
                request.organizationId(),
                ClientRequestMetadata.extractIp(httpRequest),
                ClientRequestMetadata.extractUserAgent(httpRequest));
        return withRefreshCookie(HttpStatus.OK, result);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh cookie and issue a fresh short-lived access token")
    public ResponseEntity<AuthTokenResponse> refresh(
            @RequestHeader(value = HttpHeaders.ORIGIN, required = false) String origin,
            @RequestHeader(value = "X-Requested-With", required = false) String requestedWith,
            HttpServletRequest httpRequest) {
        String rawCookie = cookieHelper.extractRefreshCookie(httpRequest);
        AuthService.AuthSessionResult result = authService.refresh(
                rawCookie,
                origin,
                requestedWith,
                ClientRequestMetadata.extractIp(httpRequest),
                ClientRequestMetadata.extractUserAgent(httpRequest));
        return withRefreshCookie(HttpStatus.OK, result);
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the active refresh session family and clear cookie")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = HttpHeaders.ORIGIN, required = false) String origin,
            @RequestHeader(value = "X-Requested-With", required = false) String requestedWith,
            HttpServletRequest httpRequest) {
        String rawCookie = cookieHelper.extractRefreshCookie(httpRequest);
        authService.logout(
                rawCookie,
                origin,
                requestedWith,
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookieHelper.clearRefreshCookie().toString())
                .build();
    }

    @PostMapping("/switch-organization")
    @Operation(summary = "Select or switch the active organization for the current user")
    public ResponseEntity<AuthTokenResponse> switchOrganization(
            @Valid @RequestBody SwitchOrganizationRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireAuthenticated();
        String rawCookie = cookieHelper.extractRefreshCookie(httpRequest);
        AuthService.AuthSessionResult result = authService.switchOrganization(
                principal,
                request.organizationId(),
                rawCookie,
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.ok(new AuthTokenResponse(result.accessToken(), result.user()));
    }

    @PostMapping("/password/forgot")
    @Operation(summary = "Request a single-use password reset email")
    public ResponseEntity<Map<String, String>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.forgotPassword(request.email(), ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.accepted().body(Map.of(
                "message",
                "If an account matches that email, password reset instructions have been sent."));
    }

    @PostMapping("/password/reset")
    @Operation(summary = "Complete password reset using a single-use token")
    public ResponseEntity<Map<String, String>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest request,
            HttpServletRequest httpRequest) {
        authService.resetPassword(
                request.token(), request.newPassword(), ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.ok(Map.of("message", "Password has been reset successfully."));
    }

    @PostMapping("/password/change")
    @Operation(summary = "Change current password after verifying existing password (SET-004)")
    public ResponseEntity<AuthTokenResponse> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireAuthenticated();
        AuthService.AuthSessionResult result = authService.changePassword(
                principal,
                request.currentPassword(),
                request.newPassword(),
                ClientRequestMetadata.extractIp(httpRequest),
                ClientRequestMetadata.extractUserAgent(httpRequest));
        return withRefreshCookie(HttpStatus.OK, result);
    }

    @GetMapping("/me")
    @Operation(summary = "Return authenticated user, memberships, and active organization capabilities")
    public AuthService.UserSessionView me() {
        AuthenticatedPrincipal principal = authorizationService.requireAuthenticated();
        return authService.getMe(principal);
    }

    private ResponseEntity<AuthTokenResponse> withRefreshCookie(
            HttpStatus status, AuthService.AuthSessionResult result) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookieHelper.buildRefreshCookie(result.refreshTokenRaw()).toString())
                .body(new AuthTokenResponse(result.accessToken(), result.user()));
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotBlank @Size(min = 8, max = 128) String password) {}

    public record LoginRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 1, max = 128) String password,
            UUID organizationId) {}

    public record SwitchOrganizationRequest(@NotNull UUID organizationId) {}

    public record ForgotPasswordRequest(@NotBlank @Email @Size(max = 255) String email) {}

    public record ResetPasswordRequest(
            @NotBlank @Size(max = 255) String token,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {}

    public record ChangePasswordRequest(
            @NotBlank @Size(min = 1, max = 128) String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {}

    public record AuthTokenResponse(String accessToken, AuthService.UserSessionView user) {}
}
