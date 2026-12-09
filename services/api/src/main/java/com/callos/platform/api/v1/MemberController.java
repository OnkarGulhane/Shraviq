package com.callos.platform.api.v1;

import com.callos.platform.identity.AuthService;
import com.callos.platform.organization.MemberAndInvitationService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import com.callos.platform.security.OrganizationRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization member management and invitation lifecycle endpoints under {@code /api/v1}.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Members & Invitations", description = "Organization memberships, invitations, and role controls")
public class MemberController {

    private final MemberAndInvitationService memberService;
    private final AuthorizationService authorizationService;
    private final AuthCookieHelper cookieHelper;

    public MemberController(
            MemberAndInvitationService memberService,
            AuthorizationService authorizationService,
            AuthCookieHelper cookieHelper) {
        this.memberService = memberService;
        this.authorizationService = authorizationService;
        this.cookieHelper = cookieHelper;
    }

    @GetMapping("/members")
    @Operation(summary = "List members for the active organization (RBAC-scoped)")
    public List<MemberAndInvitationService.MemberView> listMembers() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return memberService.listMembers(principal);
    }

    @PatchMapping("/members/{membershipId}")
    @Operation(summary = "Update member role, team assignment, managed teams, or status")
    public MemberAndInvitationService.MemberView updateMember(
            @PathVariable("membershipId") UUID membershipId,
            @Valid @RequestBody UpdateMemberRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.MEMBERS_MANAGE);
        return memberService.updateMember(
                principal,
                membershipId,
                new MemberAndInvitationService.UpdateMemberCommand(
                        request.role(),
                        request.teamId(),
                        request.clearTeam(),
                        request.managedTeamIds(),
                        request.status()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping("/members/invitations")
    @Operation(summary = "List invitations for the active organization")
    public List<MemberAndInvitationService.InvitationView> listInvitations() {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.MEMBERS_MANAGE);
        return memberService.listInvitations(principal);
    }

    @PostMapping("/members/invitations")
    @Operation(summary = "Create and dispatch a single-use expiring employee invitation")
    public ResponseEntity<MemberAndInvitationService.InvitationView> createInvitation(
            @Valid @RequestBody CreateInvitationRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.MEMBERS_MANAGE);
        MemberAndInvitationService.InvitationView created = memberService.createInvitation(
                principal,
                new MemberAndInvitationService.CreateInvitationCommand(
                        request.email(), request.role(), request.teamId()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PostMapping("/members/invitations/{invitationId}/revoke")
    @Operation(summary = "Revoke a pending organization invitation")
    public MemberAndInvitationService.InvitationView revokeInvitation(
            @PathVariable("invitationId") UUID invitationId,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.MEMBERS_MANAGE);
        return memberService.revokeInvitation(
                principal, invitationId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/invitations/accept")
    @Operation(summary = "Accept a single-use organization invitation (UC-02)")
    public ResponseEntity<AuthController.AuthTokenResponse> acceptInvitation(
            @Valid @RequestBody AcceptInvitationRequest request,
            HttpServletRequest httpRequest) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        AuthenticatedPrincipal maybePrincipal = (auth != null
                && auth.isAuthenticated()
                && auth.getPrincipal() instanceof AuthenticatedPrincipal p)
                ? p
                : null;

        AuthService.AuthSessionResult session = memberService.acceptInvitation(
                new MemberAndInvitationService.AcceptInvitationCommand(
                        request.token(), request.fullName(), request.password()),
                maybePrincipal,
                ClientRequestMetadata.extractIp(httpRequest),
                ClientRequestMetadata.extractUserAgent(httpRequest));

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookieHelper.buildRefreshCookie(session.refreshTokenRaw()).toString())
                .body(new AuthController.AuthTokenResponse(session.accessToken(), session.user()));
    }

    public record CreateInvitationRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotNull OrganizationRole role,
            UUID teamId) {}

    public record UpdateMemberRequest(
            OrganizationRole role,
            UUID teamId,
            Boolean clearTeam,
            List<UUID> managedTeamIds,
            @Size(max = 32) String status) {}

    public record AcceptInvitationRequest(
            @NotBlank @Size(max = 255) String token,
            @Size(min = 2, max = 150) String fullName,
            @Size(min = 8, max = 128) String password) {}
}
