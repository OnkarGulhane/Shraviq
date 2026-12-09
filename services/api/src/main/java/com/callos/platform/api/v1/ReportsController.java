package com.callos.platform.api.v1;

import com.callos.platform.calls.CallType;
import com.callos.platform.reports.ExcludedPhoneNumberService;
import com.callos.platform.reports.ReportsService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Analytics Reports (Summary, Employee Summary, P1 breakdowns, Call History) and
 * Excluded Phone Numbers management endpoints under {@code /api/v1/reports}.
 */
@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports & Excluded Numbers", description = "Analytics reports, timezone-aware breakdowns, and report exclusion rules")
public class ReportsController {

    private final ReportsService reportsService;
    private final ExcludedPhoneNumberService excludedService;
    private final AuthorizationService authorizationService;

    public ReportsController(
            ReportsService reportsService,
            ExcludedPhoneNumberService excludedService,
            AuthorizationService authorizationService) {
        this.reportsService = reportsService;
        this.excludedService = excludedService;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/summary")
    @Operation(summary = "Compute summary, employee summaries, and P1 breakdown analytics (RPT-001..012)")
    public ReportsService.SummaryReportResponse getSummary(
            @RequestParam(name = "fromDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(name = "toDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "callType", required = false) CallType callType,
            @RequestParam(name = "excludeNumbers", defaultValue = "true") boolean excludeNumbers) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return reportsService.getSummaryReport(
                principal,
                new ReportsService.ReportFilter(
                        fromDate, toDate, employeeId, callType, excludeNumbers));
    }

    @GetMapping("/call-history")
    @Operation(summary = "Paginated Call History report sharing identical report filters & exclusions")
    public ReportsService.CallHistoryReportPage getCallHistory(
            @RequestParam(name = "fromDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(name = "toDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "callType", required = false) CallType callType,
            @RequestParam(name = "excludeNumbers", defaultValue = "true") boolean excludeNumbers,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return reportsService.getCallHistoryReport(
                principal,
                new ReportsService.ReportFilter(
                        fromDate, toDate, employeeId, callType, excludeNumbers),
                page,
                size);
    }

    @GetMapping("/excluded-numbers")
    @Operation(summary = "List excluded phone numbers configured for reports (EXC-001..005)")
    public List<ExcludedPhoneNumberService.ExcludedNumberView> listExcludedNumbers() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return excludedService.listExcludedNumbers(principal);
    }

    @PostMapping("/excluded-numbers")
    @Operation(summary = "Add an excluded phone number for reports (Owner/Admin only)")
    public ResponseEntity<ExcludedPhoneNumberService.ExcludedNumberView> addExcludedNumber(
            @Valid @RequestBody AddExcludedNumberRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        ExcludedPhoneNumberService.ExcludedNumberView created = excludedService.addExcludedNumber(
                principal,
                request.phoneNumber(),
                request.reason(),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @DeleteMapping("/excluded-numbers/{exclusionId}")
    @Operation(summary = "Remove an excluded phone number (Owner/Admin only)")
    public ResponseEntity<Void> removeExcludedNumber(
            @PathVariable("exclusionId") UUID exclusionId,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        excludedService.removeExcludedNumber(
                principal, exclusionId, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    public record AddExcludedNumberRequest(
            @NotBlank @Size(max = 64) String phoneNumber,
            @Size(max = 255) String reason) {}
}
