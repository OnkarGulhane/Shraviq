package com.callos.platform.security;

import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipEntity;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.organization.TeamManagerRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Validates bearer access JWTs and resolves active organization membership strictly from
 * PostgreSQL (ORG-010, RBAC-001). Never trusts client-supplied organization headers alone.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    public static final String ORG_HEADER = "X-Organization-Id";

    private final TokenCryptoService tokenCryptoService;
    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final TeamManagerRepository teamManagerRepository;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(
            TokenCryptoService tokenCryptoService,
            UserRepository userRepository,
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            TeamManagerRepository teamManagerRepository,
            ObjectMapper objectMapper) {
        this.tokenCryptoService = tokenCryptoService;
        this.userRepository = userRepository;
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.teamManagerRepository = teamManagerRepository;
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

        String token = authHeader.substring(7).trim();
        if (token.startsWith(DeviceAuthenticationFilter.DEVICE_TOKEN_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        Optional<TokenCryptoService.AccessTokenClaims> maybeClaims =
                tokenCryptoService.parseAccessToken(token);
        if (maybeClaims.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        TokenCryptoService.AccessTokenClaims claims = maybeClaims.get();
        Optional<UserEntity> maybeUser = userRepository.findById(claims.userId());
        if (maybeUser.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        UserEntity user = maybeUser.get();
        if (!user.isActive() || user.getTokenVersion() != claims.tokenVersion()) {
            filterChain.doFilter(request, response);
            return;
        }

        UUID candidateOrgId = claims.organizationId();
        String headerOrg = request.getHeader(ORG_HEADER);
        if (headerOrg != null && !headerOrg.isBlank()) {
            try {
                candidateOrgId = UUID.fromString(headerOrg.trim());
            } catch (IllegalArgumentException ex) {
                writeReject(
                        response,
                        HttpStatus.BAD_REQUEST,
                        "INVALID_ORGANIZATION_HEADER",
                        "X-Organization-Id must be a valid UUID");
                return;
            }
        }

        UUID activeOrgId = null;
        UUID membershipId = null;
        OrganizationRole role = null;
        Set<Capability> capabilities = Set.of();
        UUID ownTeamId = null;
        Set<UUID> managedTeamIds = Set.of();

        if (candidateOrgId != null) {
            Optional<OrganizationEntity> org = organizationRepository.findById(candidateOrgId);
            Optional<MembershipEntity> membership =
                    membershipRepository.findByOrganizationIdAndUserId(candidateOrgId, user.getId());

            if (org.isEmpty()
                    || !org.get().isActive()
                    || membership.isEmpty()
                    || !membership.get().isActive()) {
                writeReject(
                        response,
                        HttpStatus.FORBIDDEN,
                        "ORGANIZATION_ACCESS_DENIED",
                        "You do not have active membership in the requested organization");
                return;
            }

            MembershipEntity activeMembership = membership.get();
            activeOrgId = org.get().getId();
            membershipId = activeMembership.getId();
            role = activeMembership.getRole();
            capabilities = RolePermissionPolicy.capabilitiesFor(role);
            ownTeamId = activeMembership.getTeamId();

            if (role == OrganizationRole.MANAGER) {
                managedTeamIds = teamManagerRepository.findByIdMembershipId(membershipId).stream()
                        .map(tm -> tm.getId().getTeamId())
                        .collect(Collectors.toUnmodifiableSet());
            }
        }

        AuthenticatedPrincipal principal = new AuthenticatedPrincipal(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                activeOrgId,
                membershipId,
                role,
                capabilities,
                ownTeamId,
                managedTeamIds);

        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        if (role != null) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        }
        for (Capability cap : capabilities) {
            authorities.add(new SimpleGrantedAuthority("CAP_" + cap.name()));
        }

        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(principal, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void writeReject(
            HttpServletResponse response, HttpStatus status, String code, String message)
            throws IOException {
        SecurityErrorWriter.writeError(response, objectMapper, status, code, message);
    }
}
