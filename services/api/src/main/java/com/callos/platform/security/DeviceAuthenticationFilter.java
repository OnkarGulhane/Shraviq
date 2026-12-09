package com.callos.platform.security;

import com.callos.platform.device.DeviceCredentialEntity;
import com.callos.platform.device.DeviceCredentialRepository;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates enrolled Android devices via revocable {@code Bearer dev_<token>} credentials
 * and rejects revoked devices or deactivated memberships immediately (DEV-004, DEV-012).
 */
@Component
public class DeviceAuthenticationFilter extends OncePerRequestFilter {

    public static final String DEVICE_TOKEN_PREFIX = "dev_";

    private final TokenCryptoService tokenCryptoService;
    private final DeviceCredentialRepository credentialRepository;
    private final DeviceRepository deviceRepository;
    private final OrganizationRepository organizationRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final ObjectMapper objectMapper;

    public DeviceAuthenticationFilter(
            TokenCryptoService tokenCryptoService,
            DeviceCredentialRepository credentialRepository,
            DeviceRepository deviceRepository,
            OrganizationRepository organizationRepository,
            UserRepository userRepository,
            MembershipRepository membershipRepository,
            ObjectMapper objectMapper) {
        this.tokenCryptoService = tokenCryptoService;
        this.credentialRepository = credentialRepository;
        this.deviceRepository = deviceRepository;
        this.organizationRepository = organizationRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String rawToken = authHeader.substring(7).trim();
        if (!rawToken.startsWith(DEVICE_TOKEN_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String credentialHash = tokenCryptoService.sha256Hex(rawToken);
        Optional<DeviceCredentialEntity> maybeCredential =
                credentialRepository.findByCredentialHash(credentialHash);

        Instant now = Instant.now();
        if (maybeCredential.isEmpty()) {
            writeReject(response, "DEVICE_UNAUTHORIZED", "Device credential is invalid");
            return;
        }

        DeviceCredentialEntity credential = maybeCredential.get();
        if (!credential.isActive()
                || (credential.getExpiresAt() != null && credential.getExpiresAt().isBefore(now))) {
            writeReject(response, "DEVICE_REVOKED", "Device credential has been revoked or expired");
            return;
        }

        Optional<DeviceEntity> maybeDevice = deviceRepository.findById(credential.getDeviceId());
        if (maybeDevice.isEmpty() || maybeDevice.get().isRevoked()) {
            writeReject(response, "DEVICE_REVOKED", "Device enrollment has been revoked");
            return;
        }

        DeviceEntity device = maybeDevice.get();
        Optional<OrganizationEntity> org = organizationRepository.findById(device.getOrganizationId());
        Optional<UserEntity> user = userRepository.findById(device.getUserId());
        Optional<MembershipEntity> membership = membershipRepository.findByOrganizationIdAndUserId(
                device.getOrganizationId(), device.getUserId());

        if (org.isEmpty()
                || !org.get().isActive()
                || user.isEmpty()
                || !user.get().isActive()
                || membership.isEmpty()
                || !membership.get().isActive()) {
            writeReject(
                    response,
                    "DEVICE_ACCESS_DENIED",
                    "Associated employee membership or organization is no longer active");
            return;
        }

        DevicePrincipal principal = new DevicePrincipal(
                device.getId(),
                device.getOrganizationId(),
                device.getUserId(),
                device.getAppDeviceId());

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_DEVICE_CLIENT")));
        SecurityContextHolder.getContext().setAuthentication(auth);

        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void writeReject(HttpServletResponse response, String code, String message)
            throws IOException {
        SecurityErrorWriter.writeError(response, objectMapper, HttpStatus.UNAUTHORIZED, code, message);
    }
}
