package com.callos.platform.api.v1;

import com.callos.platform.organization.TeamService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Organization teams endpoints for Manager scope (RBAC-005 / TBD-009).
 */
@RestController
@RequestMapping("/api/v1/teams")
@Tag(name = "Teams", description = "Team hierarchy management within the active organization")
public class TeamController {

    private final TeamService teamService;
    private final AuthorizationService authorizationService;

    public TeamController(TeamService teamService, AuthorizationService authorizationService) {
        this.teamService = teamService;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    @Operation(summary = "List teams in the active organization")
    public List<TeamService.TeamView> listTeams() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return teamService.listTeams(principal);
    }

    @PostMapping
    @Operation(summary = "Create a new team in the active organization")
    public ResponseEntity<TeamService.TeamView> createTeam(
            @Valid @RequestBody CreateTeamRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.TEAMS_MANAGE);
        TeamService.TeamView created = teamService.createTeam(
                principal,
                request.name(),
                request.description(),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/{teamId}")
    @Operation(summary = "Update a team in the active organization")
    public TeamService.TeamView updateTeam(
            @PathVariable("teamId") UUID teamId,
            @Valid @RequestBody UpdateTeamRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.TEAMS_MANAGE);
        return teamService.updateTeam(
                principal,
                teamId,
                request.name(),
                request.description(),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record CreateTeamRequest(
            @NotBlank @Size(min = 2, max = 120) String name,
            @Size(max = 255) String description) {}

    public record UpdateTeamRequest(
            @Size(min = 2, max = 120) String name,
            @Size(max = 255) String description) {}
}
