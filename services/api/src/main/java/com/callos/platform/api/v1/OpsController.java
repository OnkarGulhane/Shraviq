package com.callos.platform.api.v1;

import com.callos.platform.ops.OpsDiagnosticsService;
import com.callos.platform.ops.OpsDiagnosticsService.OpsDiagnosticsView;
import com.callos.platform.ops.OpsDiagnosticsService.RetentionPolicyView;
import com.callos.platform.ops.OpsDiagnosticsService.UpdateRetentionPolicyCommand;
import com.callos.platform.ops.RetentionSweepService;
import com.callos.platform.ops.RetentionSweepService.RetentionSweepResult;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Owner/Admin operational readiness diagnostics and data retention governance endpoints
 * (Phase 10 — TBD-017, TBD-018, TBD-019, NFR-OBS-*).
 */
@RestController
@RequestMapping("/api/v1/ops")
@Tag(name = "Operations", description = "Production readiness diagnostics, queue health, and data retention")
public class OpsController {

    private final OpsDiagnosticsService opsDiagnosticsService;
    private final RetentionSweepService retentionSweepService;
    private final AuthorizationService authorizationService;

    public OpsController(
            OpsDiagnosticsService opsDiagnosticsService,
            RetentionSweepService retentionSweepService,
            AuthorizationService authorizationService) {
        this.opsDiagnosticsService = opsDiagnosticsService;
        this.retentionSweepService = retentionSweepService;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/diagnostics")
    @Operation(summary = "Get DB pool, queue depths, SLA targets, and data retention overview")
    public OpsDiagnosticsView getDiagnostics() {
        return opsDiagnosticsService.getDiagnostics();
    }

    @PutMapping("/retention-policy")
    @Operation(summary = "Configure organization data retention windows (preserves 8-year GST invoices)")
    public RetentionPolicyView updateRetentionPolicy(
            @Valid @RequestBody UpdateRetentionPolicyRequest request, HttpServletRequest httpRequest) {
        return opsDiagnosticsService.updateRetentionPolicy(
                new UpdateRetentionPolicyCommand(
                        request.callRetentionDays(),
                        request.recordingRetentionDays(),
                        request.exportRetentionDays(),
                        request.webhookRetentionDays(),
                        request.auditRetentionDays()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/retention/sweep")
    @Operation(summary = "Execute an audited dry-run or live retention purge sweep for the organization")
    public RetentionSweepResult runRetentionSweep(
            @RequestParam(name = "dryRun", defaultValue = "false") boolean dryRun,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.SETTINGS_MANAGE);
        return retentionSweepService.sweepOrganization(
                principal.activeOrganizationId(),
                principal.userId(),
                principal.email(),
                dryRun ? "DRY_RUN" : "MANUAL",
                dryRun,
                ClientRequestMetadata.extractIp(httpRequest));
    }

    public record UpdateRetentionPolicyRequest(
            @Min(90) @Max(3650) int callRetentionDays,
            @Min(30) @Max(3650) int recordingRetentionDays,
            @Min(1) @Max(90) int exportRetentionDays,
            @Min(7) @Max(365) int webhookRetentionDays,
            @Min(90) @Max(2555) int auditRetentionDays) {}
}
