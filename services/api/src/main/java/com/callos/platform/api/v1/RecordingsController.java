package com.callos.platform.api.v1;

import com.callos.platform.recordings.RecordingService;
import com.callos.platform.recordings.RecordingSourceType;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.ClientRequestMetadata;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Private call recording upload sessions, verification, expiring playback streaming,
 * quota/consent inspection, and retention/deletion controls (REC-001..012, TBD-004).
 */
@RestController
@RequestMapping("/api/v1/recordings")
@Tag(name = "Recordings", description = "Private audio storage, upload verification, and short-lived playback")
public class RecordingsController {

    private final RecordingService recordingService;
    private final AuthorizationService authorizationService;

    public RecordingsController(
            RecordingService recordingService, AuthorizationService authorizationService) {
        this.recordingService = recordingService;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/upload-session")
    @Operation(summary = "Create short-lived upload session after verifying consent, quota, and source")
    public ResponseEntity<RecordingService.UploadSessionView> createUploadSession(
            @Valid @RequestBody CreateUploadSessionRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        RecordingService.UploadSessionView session = recordingService.createUploadSession(
                principal,
                new RecordingService.CreateUploadSessionCommand(
                        request.callEventId(),
                        request.ownerUserId(),
                        request.sourceType(),
                        request.sourceDeviceId(),
                        request.consentAttested(),
                        request.filename(),
                        request.contentType(),
                        request.sizeBytes(),
                        request.durationSeconds(),
                        request.checksumSha256()),
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(session);
    }

    @PutMapping("/{recordingId}/upload")
    @Operation(summary = "Upload raw audio bytes to private storage using upload session token")
    public ResponseEntity<Void> uploadPayloadPut(
            @PathVariable("recordingId") UUID recordingId,
            @RequestParam(name = "token") String token,
            @RequestBody byte[] payload,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        recordingService.uploadAudioBytes(
                principal,
                recordingId,
                token,
                payload,
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{recordingId}/complete")
    @Operation(summary = "Verify stored audio signature, checksum, and size and mark recording AVAILABLE")
    public RecordingService.RecordingView completeUpload(
            @PathVariable("recordingId") UUID recordingId,
            @RequestBody(required = false) CompleteUploadRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        String token = request != null ? request.uploadToken() : null;
        return recordingService.completeUpload(
                principal, recordingId, token, ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping
    @Operation(summary = "List authorized recordings and quota summary")
    public RecordingService.RecordingPageResponse listRecordings(
            @RequestParam(name = "ownerUserId", required = false) UUID ownerUserId,
            @RequestParam(name = "callEventId", required = false) UUID callEventId,
            @RequestParam(name = "status", required = false) RecordingStatus status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return recordingService.listRecordings(
                principal,
                new RecordingService.RecordingFilter(ownerUserId, callEventId, status),
                page,
                size);
    }

    @GetMapping("/quota")
    @Operation(summary = "Get active organization recording policy, consent text, and quota summary")
    public RecordingService.QuotaSummaryView getQuotaSummary() {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return recordingService.getQuotaSummary(principal);
    }

    @GetMapping("/{recordingId}")
    @Operation(summary = "Get recording metadata and transcription status")
    public RecordingService.RecordingView getRecording(
            @PathVariable("recordingId") UUID recordingId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return recordingService.getRecording(principal, recordingId);
    }

    @PostMapping("/{recordingId}/playback-url")
    @Operation(summary = "Issue short-lived authorized playback URL (REC-007, REC-010)")
    public RecordingService.PlaybackUrlView issuePlaybackUrl(
            @PathVariable("recordingId") UUID recordingId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return recordingService.issuePlaybackUrl(
                principal, recordingId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @GetMapping("/{recordingId}/stream")
    @Operation(summary = "Stream audio payload after verifying short-lived playback token and access")
    public ResponseEntity<byte[]> streamRecording(
            @PathVariable("recordingId") UUID recordingId,
            @RequestParam(name = "token") String token,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        RecordingService.StreamedRecordingPayload payload = recordingService.streamRecording(
                principal, recordingId, token, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"" + payload.filename() + "\"")
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    @PatchMapping("/{recordingId}/retention")
    @Operation(summary = "Update retention state or LEGAL_HOLD status (Owner/Admin only)")
    public RecordingService.RecordingView updateRetention(
            @PathVariable("recordingId") UUID recordingId,
            @Valid @RequestBody UpdateRetentionRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return recordingService.updateRetention(
                principal,
                recordingId,
                request.retentionState(),
                request.retainUntil(),
                ClientRequestMetadata.extractIp(httpRequest));
    }

    @DeleteMapping("/{recordingId}")
    @Operation(summary = "Purge private recording audio and transcripts unless on LEGAL_HOLD (Owner/Admin only)")
    public ResponseEntity<Void> deleteRecording(
            @PathVariable("recordingId") UUID recordingId,
            @RequestParam(name = "reason", required = false) String reason,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        recordingService.deleteRecording(
                principal, recordingId, reason, ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.noContent().build();
    }

    public record CreateUploadSessionRequest(
            UUID callEventId,
            UUID ownerUserId,
            RecordingSourceType sourceType,
            UUID sourceDeviceId,
            @NotNull Boolean consentAttested,
            @NotBlank @Size(max = 255) String filename,
            @NotBlank @Size(max = 120) String contentType,
            @Positive long sizeBytes,
            Integer durationSeconds,
            @NotBlank @Size(min = 64, max = 64) String checksumSha256) {}

    public record CompleteUploadRequest(String uploadToken) {}

    public record UpdateRetentionRequest(
            @NotNull RetentionState retentionState,
            Instant retainUntil) {}
}
