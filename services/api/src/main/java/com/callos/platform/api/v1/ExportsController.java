package com.callos.platform.api.v1;

import com.callos.platform.calls.CallType;
import com.callos.platform.exports.ExportFormat;
import com.callos.platform.exports.ExportService;
import com.callos.platform.exports.ExportService.DownloadedExportPayload;
import com.callos.platform.exports.ExportService.ExportExecutionOutcome;
import com.callos.platform.exports.ExportType;
import com.callos.platform.exports.ExportWorkerProcessor;
import com.callos.platform.reports.ReportsService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Synchronous (up to 1,000 rows) and asynchronous CSV/XLSX report exports with private storage
 * and expiring download tokens under {@code /api/v1/exports} (EXP-001..007, TBD-020).
 */
@RestController
@RequestMapping("/api/v1/exports")
@Tag(name = "Exports", description = "CSV and XLSX synchronous and asynchronous report exports")
public class ExportsController {

    private final ExportService exportService;
    private final ExportWorkerProcessor workerProcessor;
    private final AuthorizationService authorizationService;

    public ExportsController(
            ExportService exportService,
            ExportWorkerProcessor workerProcessor,
            AuthorizationService authorizationService) {
        this.exportService = exportService;
        this.workerProcessor = workerProcessor;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/reports")
    @Operation(summary = "Generate CSV/XLSX report immediately (<=1,000 rows) or enqueue async job (>1,000 rows)")
    public ResponseEntity<?> requestReportExport(
            @Valid @RequestBody CreateReportExportRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        ExportExecutionOutcome outcome = exportService.requestReportExport(
                principal,
                new ExportService.ExportRequestCommand(
                        request.exportType(),
                        request.format(),
                        new ReportsService.ReportFilter(
                                request.fromDate(),
                                request.toDate(),
                                request.employeeId(),
                                request.callType(),
                                request.excludeNumbers()),
                        request.forceAsync()),
                ClientRequestMetadata.extractIp(httpRequest));

        if (outcome instanceof ExportExecutionOutcome.Immediate immediate) {
            return ResponseEntity.ok()
                    .header(
                            HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + immediate.fileName() + "\"")
                    .contentType(MediaType.parseMediaType(immediate.contentType()))
                    .body(immediate.bytes());
        }
        ExportExecutionOutcome.Queued queued = (ExportExecutionOutcome.Queued) outcome;
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(queued.job());
    }

    @GetMapping
    @Operation(summary = "List recent export jobs visible to the current user scope")
    public List<ExportService.ExportJobView> listExportJobs() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return exportService.listJobs(principal);
    }

    @GetMapping("/{jobId}")
    @Operation(summary = "Get status and details for a specific export job")
    public ExportService.ExportJobView getExportJob(@PathVariable("jobId") UUID jobId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return exportService.getJob(principal, jobId);
    }

    @PostMapping("/{jobId}/download-url")
    @Operation(summary = "Mint an authorized expiring download URL for a completed export job (EXP-004)")
    public ExportService.DownloadUrlView issueDownloadUrl(@PathVariable("jobId") UUID jobId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return exportService.issueExpiringDownloadUrl(principal, jobId);
    }

    @GetMapping("/{jobId}/download")
    @Operation(summary = "Download completed export artifact after verifying scope, token, and TTL")
    public ResponseEntity<byte[]> downloadExport(
            @PathVariable("jobId") UUID jobId,
            @RequestParam(name = "token", required = false) String token) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        DownloadedExportPayload payload = exportService.downloadArtifact(principal, jobId, token);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + payload.fileName() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    /**
     * Allows explicit worker sweep invocation in integration/ops verification.
     */
    @PostMapping("/process-pending")
    @Operation(summary = "Trigger processing of queued background export jobs")
    public ResponseEntity<Void> processPending() {
        authorizationService.requireCapability(com.callos.platform.security.Capability.EXPORTS_CREATE);
        workerProcessor.processPendingJobs();
        return ResponseEntity.noContent().build();
    }

    public record CreateReportExportRequest(
            ExportType exportType,
            ExportFormat format,
            LocalDate fromDate,
            LocalDate toDate,
            UUID employeeId,
            CallType callType,
            Boolean excludeNumbers,
            Boolean forceAsync) {}
}
