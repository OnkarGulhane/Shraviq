package com.callos.platform.api.v1;

import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.security.Capability;
import com.callos.platform.security.ClientRequestMetadata;
import com.callos.platform.transcription.TranscriptionService;
import com.callos.platform.transcription.TranscriptionWorkerProcessor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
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
 * Asynchronous transcription job lifecycle, bounded retries, cancellation, and raw
 * verbatim transcript retrieval under {@code /api/v1} (AI-001..009, UC-07).
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Transcription", description = "Asynchronous STT jobs and raw call transcripts")
public class TranscriptionsController {

    private final TranscriptionService transcriptionService;
    private final TranscriptionWorkerProcessor workerProcessor;
    private final AuthorizationService authorizationService;

    public TranscriptionsController(
            TranscriptionService transcriptionService,
            TranscriptionWorkerProcessor workerProcessor,
            AuthorizationService authorizationService) {
        this.transcriptionService = transcriptionService;
        this.workerProcessor = workerProcessor;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/recordings/{recordingId}/transcription-jobs")
    @Operation(summary = "Create and queue an idempotent transcription job for an available recording (AI-003, AI-004)")
    public ResponseEntity<TranscriptionService.TranscriptionJobView> startTranscription(
            @PathVariable("recordingId") UUID recordingId,
            @Valid @RequestBody(required = false) StartTranscriptionRequest request,
            HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        String languageCode = request != null ? request.languageCode() : null;
        Boolean reprocess = request != null ? request.reprocess() : Boolean.FALSE;
        TranscriptionService.TranscriptionJobView created = transcriptionService.startTranscription(
                principal,
                recordingId,
                languageCode,
                reprocess,
                ClientRequestMetadata.extractIp(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/recordings/{recordingId}/transcript")
    @Operation(summary = "Retrieve verbatim transcript and timestamped segments for a recording (AI-006, AI-009)")
    public TranscriptionService.TranscriptView getTranscriptForRecording(
            @PathVariable("recordingId") UUID recordingId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return transcriptionService.getTranscriptForRecording(principal, recordingId);
    }

    @GetMapping("/transcription-jobs")
    @Operation(summary = "List transcription jobs visible in the caller's RBAC scope")
    public List<TranscriptionService.TranscriptionJobView> listJobs(
            @RequestParam(name = "recordingId", required = false) UUID recordingId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return transcriptionService.listJobs(principal, recordingId);
    }

    @GetMapping("/transcription-jobs/{jobId}")
    @Operation(summary = "Get transcription job status and safe failure metadata (AI-007)")
    public TranscriptionService.TranscriptionJobView getJob(
            @PathVariable("jobId") UUID jobId) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return transcriptionService.getJob(principal, jobId);
    }

    @PostMapping("/transcription-jobs/{jobId}/retry")
    @Operation(summary = "Retry a FAILED transcription job within bounded retry limits (AI-008)")
    public TranscriptionService.TranscriptionJobView retryJob(
            @PathVariable("jobId") UUID jobId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return transcriptionService.retryJob(
                principal, jobId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/transcription-jobs/{jobId}/cancel")
    @Operation(summary = "Cancel a PENDING or QUEUED transcription job")
    public TranscriptionService.TranscriptionJobView cancelJob(
            @PathVariable("jobId") UUID jobId, HttpServletRequest httpRequest) {
        AuthenticatedPrincipal principal = authorizationService.requireActiveOrganization();
        return transcriptionService.cancelJob(
                principal, jobId, ClientRequestMetadata.extractIp(httpRequest));
    }

    @PostMapping("/transcription-jobs/process-pending")
    @Operation(summary = "Trigger processing of queued transcription jobs for worker/integration sweeps")
    public ResponseEntity<Void> processPendingJobs() {
        authorizationService.requireCapability(Capability.TRANSCRIPTS_CREATE);
        workerProcessor.processPendingJobs();
        return ResponseEntity.noContent().build();
    }

    public record StartTranscriptionRequest(
            @Size(max = 16) String languageCode,
            Boolean reprocess) {}
}
