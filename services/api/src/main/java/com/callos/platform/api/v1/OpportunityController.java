package com.callos.platform.api.v1;

import com.callos.platform.deals.OpportunityService;
import com.callos.platform.deals.OpportunityStatus;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Opportunities / Deals endpoints supporting pipeline creation, filtering, summary metrics,
 * Close Deal (Won/Lost), Reopen Deal, and immutable transition history (DEAL-001..011).
 */
@RestController
@RequestMapping("/api/v1/opportunities")
@Tag(name = "Opportunities / Deals", description = "Opportunity creation, closure, reopening, and metrics")
public class OpportunityController {

    private final OpportunityService opportunityService;
    private final AuthorizationService authorizationService;

    public OpportunityController(
            OpportunityService opportunityService, AuthorizationService authorizationService) {
        this.opportunityService = opportunityService;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    @Operation(summary = "List opportunities, filtered metrics, and call totals (RBAC-scoped)")
    public OpportunityService.OpportunitiesPageResponse listOpportunities(
            @RequestParam(name = "ownerUserId", required = false) UUID ownerUserId,
            @RequestParam(name = "status", required = false) OpportunityStatus status,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(name = "dateBasis", defaultValue = "lastActivityAt") String dateBasis,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sortBy", defaultValue = "lastActivityAt") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return opportunityService.listOpportunities(
                principal,
                new OpportunityService.OpportunityFilter(
                        ownerUserId, status, from, to, dateBasis, search),
                page,
                size,
                sortBy,
                sortDir);
    }

    @PostMapping
    @Operation(summary = "Create an opportunity linked to a contact and owner (DEAL-001, DEAL-002)")
    public ResponseEntity<OpportunityService.OpportunityDetailView> createOpportunity(
            @Valid @RequestBody CreateOpportunityRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        OpportunityService.OpportunityDetailView created = opportunityService.createOpportunity(
                principal,
                new OpportunityService.CreateOpportunityCommand(
                        request.contactId(),
                        request.ownerUserId(),
                        request.title(),
                        request.amount(),
                        request.currency(),
                        request.expectedCloseDate(),
                        request.notes()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{opportunityId}")
    @Operation(summary = "Get opportunity details and complete status transition history (DEAL-005)")
    public OpportunityService.OpportunityDetailView getOpportunity(
            @PathVariable("opportunityId") UUID opportunityId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return opportunityService.getOpportunityDetail(principal, opportunityId);
    }

    @PostMapping("/{opportunityId}/close")
    @Operation(summary = "Close a deal as CLOSED_WON or CLOSED_LOST with required outcome and reason (DEAL-009)")
    public OpportunityService.OpportunityDetailView closeOpportunity(
            @PathVariable("opportunityId") UUID opportunityId,
            @Valid @RequestBody CloseOpportunityRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return opportunityService.closeOpportunity(
                principal,
                opportunityId,
                new OpportunityService.CloseOpportunityCommand(
                        request.outcome(),
                        request.closeReason(),
                        request.actualCloseAt(),
                        request.amount()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/{opportunityId}/reopen")
    @Operation(summary = "Reopen a closed deal without erasing prior closure history (DEAL-010)")
    public OpportunityService.OpportunityDetailView reopenOpportunity(
            @PathVariable("opportunityId") UUID opportunityId,
            @Valid @RequestBody ReopenOpportunityRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return opportunityService.reopenOpportunity(
                principal,
                opportunityId,
                new OpportunityService.ReopenOpportunityCommand(request.reason()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record CreateOpportunityRequest(
            @NotNull UUID contactId,
            UUID ownerUserId,
            @NotBlank @Size(max = 200) String title,
            BigDecimal amount,
            @Size(max = 8) String currency,
            LocalDate expectedCloseDate,
            @Size(max = 2000) String notes) {}

    public record CloseOpportunityRequest(
            @NotNull OpportunityStatus outcome,
            @NotBlank @Size(max = 500) String closeReason,
            Instant actualCloseAt,
            BigDecimal amount) {}

    public record ReopenOpportunityRequest(
            @NotBlank @Size(max = 500) String reason) {}
}
