package com.callos.platform.api.v1;

import com.callos.platform.calls.CallEventSyncService;
import com.callos.platform.calls.CallLogService;
import com.callos.platform.calls.CallType;
import com.callos.platform.crm.ContactService;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import com.callos.platform.security.DevicePrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Call-event ingestion (from paired Android devices) and Call Logs query/export endpoints
 * under {@code /api/v1/call-events}.
 */
@RestController
@RequestMapping("/api/v1/call-events")
@Tag(name = "Call Events", description = "Android idempotent call ingestion, search, filters, export, and amendments")
public class CallEventController {

    private final CallEventSyncService syncService;
    private final CallLogService callLogService;
    private final ContactService contactService;
    private final AuthorizationService authorizationService;

    public CallEventController(
            CallEventSyncService syncService,
            CallLogService callLogService,
            ContactService contactService,
            AuthorizationService authorizationService) {
        this.syncService = syncService;
        this.callLogService = callLogService;
        this.contactService = contactService;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/sync")
    @Operation(summary = "Idempotently ingest a batch of call events from an enrolled Android device (UC-04)")
    public CallEventSyncService.SyncBatchResult syncEvents(
            @Valid @RequestBody SyncBatchRequest request,
            HttpServletRequest httpRequest) {
        DevicePrincipal device = authorizationService.requireDevice();
        List<CallEventSyncService.SyncCallEventItem> items = request.events().stream()
                .map(e -> new CallEventSyncService.SyncCallEventItem(
                        e.clientEventUuid(),
                        e.callType(),
                        e.phoneOriginal(),
                        e.eventTimestamp(),
                        e.deviceTimezoneOffset(),
                        e.durationSeconds(),
                        e.simSource(),
                        e.syncSource(),
                        e.schemaVersion()))
                .toList();
        return syncService.syncBatch(device, items, ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping
    @Operation(summary = "Search, filter, sort, and paginate Call Logs (RBAC-scoped)")
    public CallLogService.CallLogsPageResponse listCallEvents(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "callType", required = false) CallType callType,
            @RequestParam(name = "deviceId", required = false) UUID deviceId,
            @RequestParam(name = "recordingAvailable", required = false) Boolean recordingAvailable,
            @RequestParam(name = "leadStatus", required = false) String leadStatus,
            @RequestParam(name = "dealStatus", required = false) String dealStatus,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "sortBy", defaultValue = "eventTimestamp") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        CallLogService.CallLogFilter filter = new CallLogService.CallLogFilter(
                search, from, to, employeeId, callType, deviceId, recordingAvailable, leadStatus, dealStatus);
        return callLogService.listCalls(principal, filter, page, size, sortBy, sortDir);
    }

    @GetMapping("/export")
    @Operation(summary = "Export currently filtered Call Logs to CSV respecting RBAC scope and masking")
    public ResponseEntity<byte[]> exportCallEvents(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(name = "employeeId", required = false) UUID employeeId,
            @RequestParam(name = "callType", required = false) CallType callType,
            @RequestParam(name = "deviceId", required = false) UUID deviceId,
            @RequestParam(name = "recordingAvailable", required = false) Boolean recordingAvailable,
            @RequestParam(name = "leadStatus", required = false) String leadStatus,
            @RequestParam(name = "dealStatus", required = false) String dealStatus,
            @RequestParam(name = "sortBy", defaultValue = "eventTimestamp") String sortBy,
            @RequestParam(name = "sortDir", defaultValue = "desc") String sortDir,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        CallLogService.CallLogFilter filter = new CallLogService.CallLogFilter(
                search, from, to, employeeId, callType, deviceId, recordingAvailable, leadStatus, dealStatus);
        String csv = callLogService.exportFilteredCsv(
                principal, filter, sortBy, sortDir, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"call-logs.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/{callEventId}")
    @Operation(summary = "View permitted call detail including metadata, device info, and amendments")
    public CallLogService.CallDetailView getCallDetail(@PathVariable("callEventId") UUID callEventId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return callLogService.getCallDetail(principal, callEventId);
    }

    @PostMapping("/{callEventId}/amendments")
    @Operation(summary = "Record an audited amendment without overwriting device-originated call facts (CALL-017)")
    public CallLogService.AmendmentView addAmendment(
            @PathVariable("callEventId") UUID callEventId,
            @Valid @RequestBody AddAmendmentRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return callLogService.addAmendment(
                principal,
                callEventId,
                new CallLogService.AddAmendmentCommand(
                        request.fieldName(), request.amendedValue(), request.reason()),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @PutMapping("/{callEventId}/contact")
    @Operation(summary = "Associate or correct the contact linked to a call event (CALL-008)")
    public ResponseEntity<Void> linkContact(
            @PathVariable("callEventId") UUID callEventId,
            @Valid @RequestBody LinkCallContactRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        contactService.linkCallToContact(
                principal, callEventId, request.contactId(), ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{callEventId}/lead-status")
    @Operation(summary = "Update lead status from a call event and sync its linked contact (CALL-009)")
    public ResponseEntity<Void> updateLeadStatus(
            @PathVariable("callEventId") UUID callEventId,
            @Valid @RequestBody UpdateCallLeadStatusRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        contactService.updateCallLeadStatus(
                principal, callEventId, request.leadStatus(), ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{callEventId}/notes")
    @Operation(summary = "List notes linked to a specific call event (CALL-010)")
    public List<ContactService.NoteView> listCallNotes(
            @PathVariable("callEventId") UUID callEventId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return contactService.listCallNotes(principal, callEventId);
    }

    @PostMapping("/{callEventId}/notes")
    @Operation(summary = "Add a note to a call event and its linked contact (CALL-010)")
    public ResponseEntity<ContactService.NoteView> addCallNote(
            @PathVariable("callEventId") UUID callEventId,
            @Valid @RequestBody AddCallNoteRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        ContactService.NoteView created = contactService.addNote(
                principal,
                new ContactService.AddNoteCommand(null, callEventId, request.body()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    public record LinkCallContactRequest(@NotNull UUID contactId) {}

    public record UpdateCallLeadStatusRequest(@NotBlank @Size(max = 64) String leadStatus) {}

    public record AddCallNoteRequest(@NotBlank @Size(max = 4000) String body) {}

    public record SyncEventDto(
            @NotNull UUID clientEventUuid,
            @NotNull CallType callType,
            @NotBlank @Size(max = 64) String phoneOriginal,
            @NotNull Instant eventTimestamp,
            @Size(max = 16) String deviceTimezoneOffset,
            Integer durationSeconds,
            @Size(max = 64) String simSource,
            @Size(max = 32) String syncSource,
            @Size(max = 16) String schemaVersion) {}

    public record SyncBatchRequest(
            @NotEmpty @Size(max = 100) List<@Valid SyncEventDto> events) {}

    public record AddAmendmentRequest(
            @NotBlank @Size(max = 64) String fieldName,
            @NotBlank @Size(max = 255) String amendedValue,
            @NotBlank @Size(max = 255) String reason) {}
}
