package com.callos.platform.organization;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.AppProperties;
import com.callos.platform.events.EntitlementChecker;
import com.callos.platform.identity.AuthService;
import com.callos.platform.identity.EmailPort;
import com.callos.platform.identity.RefreshSessionRepository;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RateLimiterPort;
import com.callos.platform.security.TokenCryptoService;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages organization memberships, single-use expiring invitations, manager team scoping,
 * last-owner protection, and instant deactivation revocation (ORG-005..007, RBAC-005).
 */
@Service
public class MemberAndInvitationService {

    private static final Duration INVITE_RATE_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_INVITE_CREATE_PER_ORG = 30;
    private static final int MAX_INVITE_ACCEPT_PER_IP = 10;

    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final TeamRepository teamRepository;
    private final TeamManagerRepository teamManagerRepository;
    private final InvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final RefreshSessionRepository refreshSessionRepository;
    private final AuthorizationService authorizationService;
    private final AuthService authService;
    private final TokenCryptoService tokenCryptoService;
    private final RateLimiterPort rateLimiter;
    private final EmailPort emailPort;
    private final AuditService auditService;
    private final AppProperties properties;
    private final EntitlementChecker entitlementChecker;

    public MemberAndInvitationService(
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            TeamRepository teamRepository,
            TeamManagerRepository teamManagerRepository,
            InvitationRepository invitationRepository,
            UserRepository userRepository,
            RefreshSessionRepository refreshSessionRepository,
            AuthorizationService authorizationService,
            AuthService authService,
            TokenCryptoService tokenCryptoService,
            RateLimiterPort rateLimiter,
            EmailPort emailPort,
            AuditService auditService,
            AppProperties properties) {
        this(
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
                properties,
                EntitlementChecker.noop());
    }

    @Autowired
    public MemberAndInvitationService(
            OrganizationRepository organizationRepository,
            MembershipRepository membershipRepository,
            TeamRepository teamRepository,
            TeamManagerRepository teamManagerRepository,
            InvitationRepository invitationRepository,
            UserRepository userRepository,
            RefreshSessionRepository refreshSessionRepository,
            AuthorizationService authorizationService,
            AuthService authService,
            TokenCryptoService tokenCryptoService,
            RateLimiterPort rateLimiter,
            EmailPort emailPort,
            AuditService auditService,
            AppProperties properties,
            EntitlementChecker entitlementChecker) {
        this.organizationRepository = organizationRepository;
        this.membershipRepository = membershipRepository;
        this.teamRepository = teamRepository;
        this.teamManagerRepository = teamManagerRepository;
        this.invitationRepository = invitationRepository;
        this.userRepository = userRepository;
        this.refreshSessionRepository = refreshSessionRepository;
        this.authorizationService = authorizationService;
        this.authService = authService;
        this.tokenCryptoService = tokenCryptoService;
        this.rateLimiter = rateLimiter;
        this.emailPort = emailPort;
        this.auditService = auditService;
        this.properties = properties;
        this.entitlementChecker = entitlementChecker != null ? entitlementChecker : EntitlementChecker.noop();
    }

    @Transactional(readOnly = true)
    public List<MemberView> listMembers(AuthenticatedPrincipal principal) {
        UUID orgId = principal.activeOrganizationId();
        List<MembershipEntity> memberships;

        if (principal.hasCapability(Capability.MEMBERS_MANAGE)) {
            memberships = membershipRepository.findByOrganizationIdOrderByCreatedAtAsc(orgId);
        } else if (principal.hasCapability(Capability.CALLS_READ_TEAM)) {
            Set<UUID> managedIds = principal.managedTeamIds();
            if (managedIds.isEmpty()) {
                memberships = membershipRepository.findByIdAndOrganizationId(principal.membershipId(), orgId)
                        .map(List::of)
                        .orElse(List.of());
            } else {
                List<MembershipEntity> teamMembers =
                        membershipRepository.findByOrganizationIdAndTeamIdInOrderByCreatedAtAsc(orgId, managedIds);
                Set<UUID> seenIds = teamMembers.stream().map(MembershipEntity::getId).collect(Collectors.toSet());
                List<MembershipEntity> combined = new java.util.ArrayList<>(teamMembers);
                if (!seenIds.contains(principal.membershipId())) {
                    membershipRepository.findByIdAndOrganizationId(principal.membershipId(), orgId)
                            .ifPresent(combined::add);
                }
                memberships = combined;
            }
        } else {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "FORBIDDEN", "You do not have permission to view members");
        }

        if (memberships.isEmpty()) {
            return List.of();
        }

        List<UUID> userIds = memberships.stream().map(MembershipEntity::getUserId).toList();
        Map<UUID, UserEntity> usersById = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        List<UUID> membershipIds = memberships.stream().map(MembershipEntity::getId).toList();
        Map<UUID, Set<UUID>> managedTeamsByMember = teamManagerRepository
                .findByIdMembershipIdIn(membershipIds)
                .stream()
                .collect(Collectors.groupingBy(
                        tm -> tm.getId().getMembershipId(),
                        Collectors.mapping(tm -> tm.getId().getTeamId(), Collectors.toUnmodifiableSet())));

        return memberships.stream()
                .map(m -> toMemberView(
                        m,
                        usersById.get(m.getUserId()),
                        managedTeamsByMember.getOrDefault(m.getId(), Set.of())))
                .toList();
    }

    @Transactional
    public InvitationView createInvitation(
            AuthenticatedPrincipal principal, CreateInvitationCommand cmd, String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        rateLimiter.assertAllowed(
                "invite:create", orgId.toString(), MAX_INVITE_CREATE_PER_ORG, INVITE_RATE_WINDOW);

        if (!authorizationService.canAssignOrManageRole(principal.role(), cmd.role())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ROLE_ASSIGNMENT_FORBIDDEN",
                    "You do not have permission to invite a member with that role");
        }

        if (cmd.teamId() != null) {
            teamRepository
                    .findByIdAndOrganizationId(cmd.teamId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST, "TEAM_NOT_FOUND", "Selected team does not belong to this organization"));
        }

        String normalizedEmail = cmd.email().trim().toLowerCase(Locale.ROOT);
        Optional<UserEntity> existingUser = userRepository.findByEmailNormalized(normalizedEmail);
        if (existingUser.isPresent()) {
            Optional<MembershipEntity> existingMembership =
                    membershipRepository.findByOrganizationIdAndUserId(orgId, existingUser.get().getId());
            if (existingMembership.isPresent() && existingMembership.get().isActive()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "ALREADY_MEMBER",
                        "User already holds an active membership in this organization");
            }
        }

        if (invitationRepository.existsByOrganizationIdAndEmailNormalizedAndStatus(
                orgId, normalizedEmail, "PENDING")) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVITATION_ALREADY_PENDING",
                    "A pending invitation already exists for this email address");
        }

        OrganizationEntity org = organizationRepository
                .findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));

        entitlementChecker.assertSeatAvailable(orgId);

        Instant now = Instant.now();
        String rawToken = tokenCryptoService.generateOpaqueToken();
        String tokenHash = tokenCryptoService.sha256Hex(rawToken);

        InvitationEntity invitation = new InvitationEntity(
                UUID.randomUUID(),
                orgId,
                normalizedEmail,
                cmd.role(),
                cmd.teamId(),
                tokenHash,
                "PENDING",
                principal.userId(),
                now.plusSeconds(properties.auth().invitationTtlSeconds()),
                now);
        invitationRepository.save(invitation);

        String acceptUrl = properties.webBaseUrl().replaceAll("/+$", "")
                + "/accept-invite?token=" + rawToken;
        emailPort.sendInvitationEmail(new EmailPort.InvitationEmail(
                normalizedEmail, org.getName(), cmd.role().name(), acceptUrl));

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "MEMBER_INVITED",
                "Invitation",
                invitation.getId().toString(),
                Map.of("inviteeEmail", normalizedEmail, "role", cmd.role().name()),
                ipAddress);

        return toInvitationView(invitation);
    }

    @Transactional(readOnly = true)
    public List<InvitationView> listInvitations(AuthenticatedPrincipal principal) {
        return invitationRepository
                .findByOrganizationIdOrderByCreatedAtDesc(principal.activeOrganizationId())
                .stream()
                .map(MemberAndInvitationService::toInvitationView)
                .toList();
    }

    @Transactional
    public InvitationView revokeInvitation(
            AuthenticatedPrincipal principal, UUID invitationId, String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        InvitationEntity invitation = invitationRepository
                .findByIdAndOrganizationId(invitationId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "INVITATION_NOT_FOUND", "Invitation not found"));

        if (!"PENDING".equals(invitation.getStatus())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVITATION_NOT_PENDING",
                    "Only pending invitations can be revoked");
        }
        invitation.setStatus("REVOKED");
        invitationRepository.save(invitation);

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "INVITATION_REVOKED",
                "Invitation",
                invitation.getId().toString(),
                Map.of("inviteeEmail", invitation.getEmailNormalized()),
                ipAddress);

        return toInvitationView(invitation);
    }

    @Transactional
    public AuthService.AuthSessionResult acceptInvitation(
            AcceptInvitationCommand cmd,
            AuthenticatedPrincipal maybePrincipal,
            String ipAddress,
            String userAgent) {
        rateLimiter.assertAllowed("invite:accept", ipAddress, MAX_INVITE_ACCEPT_PER_IP, INVITE_RATE_WINDOW);

        if (cmd.token() == null || cmd.token().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_INVITATION", "Invitation token is invalid or expired");
        }

        Instant now = Instant.now();
        String tokenHash = tokenCryptoService.sha256Hex(cmd.token().trim());
        InvitationEntity invitation = invitationRepository
                .findByTokenHash(tokenHash)
                .filter(inv -> "PENDING".equals(inv.getStatus()) && !inv.getExpiresAt().isBefore(now))
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_INVITATION",
                        "Invitation token is invalid or expired"));

        OrganizationEntity org = organizationRepository
                .findById(invitation.getOrganizationId())
                .filter(OrganizationEntity::isActive)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "ORGANIZATION_INACTIVE",
                        "Target organization is no longer active"));

        UserEntity user = resolveInviteeUser(invitation, cmd, maybePrincipal, now);

        Optional<MembershipEntity> existingMembership =
                membershipRepository.findByOrganizationIdAndUserId(org.getId(), user.getId());

        MembershipEntity membership;
        if (existingMembership.isPresent()) {
            membership = existingMembership.get();
            if (membership.isActive()) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "ALREADY_MEMBER",
                        "You are already an active member of this organization");
            }
            membership.setRole(invitation.getRole());
            membership.setTeamId(invitation.getTeamId());
            membership.setStatus("ACTIVE");
            membership.bumpVersion();
            membership.setUpdatedAt(now);
        } else {
            membership = new MembershipEntity(
                    UUID.randomUUID(),
                    org.getId(),
                    user.getId(),
                    invitation.getRole(),
                    invitation.getTeamId(),
                    "ACTIVE",
                    0L,
                    now,
                    now);
        }
        membershipRepository.save(membership);

        invitation.setStatus("ACCEPTED");
        invitation.setAcceptedAt(now);
        invitationRepository.save(invitation);

        auditService.record(
                org.getId(),
                user.getId(),
                user.getEmail(),
                "INVITATION_ACCEPTED",
                "Membership",
                membership.getId().toString(),
                Map.of("role", membership.getRole().name()),
                ipAddress);

        return authService.issueNewSession(user, org.getId(), ipAddress, userAgent);
    }

    @Transactional
    public MemberView updateMember(
            AuthenticatedPrincipal principal,
            UUID membershipId,
            UpdateMemberCommand cmd,
            String ipAddress) {
        UUID orgId = principal.activeOrganizationId();
        MembershipEntity target = membershipRepository
                .findByIdAndOrganizationId(membershipId, orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND", "Member not found"));

        if (!authorizationService.canAssignOrManageRole(principal.role(), target.getRole())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ROLE_ASSIGNMENT_FORBIDDEN",
                    "You do not have permission to modify this member");
        }

        OrganizationRole nextRole = cmd.role() != null ? cmd.role() : target.getRole();
        if (!authorizationService.canAssignOrManageRole(principal.role(), nextRole)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "ROLE_ASSIGNMENT_FORBIDDEN",
                    "You do not have permission to assign that role");
        }

        String nextStatus = cmd.status() != null ? cmd.status().trim().toUpperCase(Locale.ROOT) : target.getStatus();
        if (!"ACTIVE".equals(nextStatus) && !"DEACTIVATED".equals(nextStatus)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Status must be ACTIVE or DEACTIVATED");
        }

        boolean wasActiveOwner = target.getRole() == OrganizationRole.OWNER && target.isActive();
        boolean remainsActiveOwner = nextRole == OrganizationRole.OWNER && "ACTIVE".equals(nextStatus);
        if (wasActiveOwner && !remainsActiveOwner) {
            long activeOwners = membershipRepository.countByOrganizationIdAndRoleAndStatus(
                    orgId, OrganizationRole.OWNER, "ACTIVE");
            if (activeOwners <= 1) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "LAST_OWNER_PROTECTED",
                        "Organization must retain at least one active owner");
            }
        }

        if (cmd.clearTeam() != null && cmd.clearTeam()) {
            target.setTeamId(null);
        } else if (cmd.teamId() != null) {
            teamRepository
                    .findByIdAndOrganizationId(cmd.teamId(), orgId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.BAD_REQUEST, "TEAM_NOT_FOUND", "Team does not belong to this organization"));
            target.setTeamId(cmd.teamId());
        }

        target.setRole(nextRole);
        target.setStatus(nextStatus);
        target.bumpVersion();
        target.setUpdatedAt(Instant.now());
        membershipRepository.save(target);

        Set<UUID> nextManagedTeams = syncManagedTeams(orgId, target, cmd.managedTeamIds());

        if ("DEACTIVATED".equals(nextStatus)) {
            refreshSessionRepository.revokeForUserInOrganization(
                    target.getUserId(), orgId, Instant.now());
        }

        auditService.record(
                orgId,
                principal.userId(),
                principal.email(),
                "DEACTIVATED".equals(nextStatus) ? "MEMBER_DEACTIVATED" : "MEMBER_UPDATED",
                "Membership",
                target.getId().toString(),
                Map.of("role", nextRole.name(), "status", nextStatus),
                ipAddress);

        UserEntity user = userRepository.findById(target.getUserId()).orElse(null);
        return toMemberView(target, user, nextManagedTeams);
    }

    private UserEntity resolveInviteeUser(
            InvitationEntity invitation,
            AcceptInvitationCommand cmd,
            AuthenticatedPrincipal maybePrincipal,
            Instant now) {
        if (maybePrincipal != null) {
            if (!maybePrincipal.email().equalsIgnoreCase(invitation.getEmailNormalized())) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "INVITATION_EMAIL_MISMATCH",
                        "Signed-in account email does not match the invitation email");
            }
            return userRepository
                    .findById(maybePrincipal.userId())
                    .filter(UserEntity::isActive)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "User is not active"));
        }

        Optional<UserEntity> existingUser =
                userRepository.findByEmailNormalized(invitation.getEmailNormalized());
        if (existingUser.isPresent()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "SIGN_IN_REQUIRED",
                    "An account with this email already exists; sign in before accepting the invitation");
        }

        if (cmd.fullName() == null || cmd.fullName().isBlank() || cmd.password() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "REGISTRATION_FIELDS_REQUIRED",
                    "Full name and password are required to create your account");
        }
        authService.validatePasswordPolicy(cmd.password());

        UserEntity created = new UserEntity(
                UUID.randomUUID(),
                invitation.getEmailNormalized(),
                invitation.getEmailNormalized(),
                cmd.fullName().trim(),
                tokenCryptoService.hashPassword(cmd.password()),
                true,
                "ACTIVE",
                0L,
                now,
                now);
        return userRepository.save(created);
    }

    private Set<UUID> syncManagedTeams(
            UUID orgId, MembershipEntity target, Collection<UUID> requestedManagedTeamIds) {
        if (target.getRole() != OrganizationRole.MANAGER) {
            teamManagerRepository.deleteByIdMembershipId(target.getId());
            return Set.of();
        }
        if (requestedManagedTeamIds == null) {
            return teamManagerRepository.findByIdMembershipId(target.getId()).stream()
                    .map(tm -> tm.getId().getTeamId())
                    .collect(Collectors.toUnmodifiableSet());
        }
        Set<UUID> uniqueTeamIds = new HashSet<>(requestedManagedTeamIds);
        if (!uniqueTeamIds.isEmpty()) {
            List<TeamEntity> validTeams = teamRepository.findByOrganizationIdAndIdIn(orgId, uniqueTeamIds);
            if (validTeams.size() != uniqueTeamIds.size()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "TEAM_NOT_FOUND",
                        "One or more managed teams do not belong to this organization");
            }
        }
        teamManagerRepository.deleteByIdMembershipId(target.getId());
        for (UUID teamId : uniqueTeamIds) {
            teamManagerRepository.save(new TeamManagerEntity(teamId, target.getId()));
        }
        return Set.copyOf(uniqueTeamIds);
    }

    private static MemberView toMemberView(
            MembershipEntity membership, UserEntity user, Set<UUID> managedTeamIds) {
        return new MemberView(
                membership.getId(),
                membership.getUserId(),
                user != null ? user.getEmail() : "",
                user != null ? user.getFullName() : "",
                membership.getRole(),
                membership.getTeamId(),
                managedTeamIds,
                membership.getStatus(),
                membership.getCreatedAt(),
                membership.getUpdatedAt());
    }

    private static InvitationView toInvitationView(InvitationEntity inv) {
        return new InvitationView(
                inv.getId(),
                inv.getEmailNormalized(),
                inv.getRole(),
                inv.getTeamId(),
                inv.getStatus(),
                inv.getExpiresAt(),
                inv.getAcceptedAt(),
                inv.getCreatedAt());
    }

    public record CreateInvitationCommand(String email, OrganizationRole role, UUID teamId) {}

    public record AcceptInvitationCommand(String token, String fullName, String password) {}

    public record UpdateMemberCommand(
            OrganizationRole role,
            UUID teamId,
            Boolean clearTeam,
            List<UUID> managedTeamIds,
            String status) {}

    public record MemberView(
            UUID membershipId,
            UUID userId,
            String email,
            String fullName,
            OrganizationRole role,
            UUID teamId,
            Set<UUID> managedTeamIds,
            String status,
            Instant createdAt,
            Instant updatedAt) {}

    public record InvitationView(
            UUID id,
            String email,
            OrganizationRole role,
            UUID teamId,
            String status,
            Instant expiresAt,
            Instant acceptedAt,
            Instant createdAt) {}
}
