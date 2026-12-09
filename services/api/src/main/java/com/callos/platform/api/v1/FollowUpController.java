package com.callos.platform.api.v1;

import com.callos.platform.crm.FollowUpService;
import com.callos.platform.crm.FollowUpStatus;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Follow-up creation, scheduling (UTC storage / org timezone rendering), and completion endpoints
 * under {@code /api/v1/follow-ups} (CRM-009, CRM-010, CALL-011).
 */
@RestController
@RequestMapping("/api/v1/follow-ups")
@Tag(name = "Follow-ups", description = "Follow-up task creation, assignment, due dates, and completion")
public class FollowUpController {

    private final FollowUpService followUpService;
    private final AuthorizationService authorizationService;

    public FollowUpController(
            FollowUpService followUpService, AuthorizationService authorizationService) {
        this.followUpService = followUpService;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    @Operation(summary = "List, filter, and paginate scheduled follow-ups (RBAC-scoped)")
    public FollowUpService.FollowUpsPageResponse listFollowUps(
            @RequestParam(name = "status", required = false) FollowUpStatus status,
            @RequestParam(name = "ownerUserId", required = false) UUID ownerUserId,
            @RequestParam(name = "contactId", required = false) UUID contactId,
            @RequestParam(name = "dueFrom", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dueFrom,
            @RequestParam(name = "dueTo", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant dueTo,
            @RequestParam(name = "overdueOnly", required = false) Boolean overdueOnly,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return followUpService.listFollowUps(
                principal,
                new FollowUpService.FollowUpFilter(
                        status, ownerUserId, contactId, dueFrom, dueTo, overdueOnly),
                page,
                size);
    }

    @PostMapping
    @Operation(summary = "Create a follow-up linked to a contact and/or call event (CRM-009, CRM-010)")
    public ResponseEntity<FollowUpService.FollowUpView> createFollowUp(
            @Valid @RequestBody CreateFollowUpRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        FollowUpService.FollowUpView view = followUpService.createFollowUp(
                principal,
                new FollowUpService.CreateFollowUpCommand(
                        request.contactId(),
                        request.callEventId(),
                        request.ownerUserId(),
                        request.title(),
                        request.notes(),
                        request.dueAt()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @PatchMapping("/{followUpId}")
    @Operation(summary = "Reschedule, reassign, complete, or cancel a follow-up")
    public FollowUpService.FollowUpView updateFollowUp(
            @PathVariable("followUpId") UUID followUpId,
            @Valid @RequestBody UpdateFollowUpRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return followUpService.updateFollowUp(
                principal,
                followUpId,
                new FollowUpService.UpdateFollowUpCommand(
                        request.title(),
                        request.notes(),
                        request.dueAt(),
                        request.ownerUserId(),
                        request.status()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record CreateFollowUpRequest(
            UUID contactId,
            UUID callEventId,
            UUID ownerUserId,
            @NotBlank @Size(max = 200) String title,
            @Size(max = 1000) String notes,
            @NotNull Instant dueAt) {}

    public record UpdateFollowUpRequest(
            @Size(max = 200) String title,
            @Size(max = 1000) String notes,
            Instant dueAt,
            UUID ownerUserId,
            FollowUpStatus status) {}
}
