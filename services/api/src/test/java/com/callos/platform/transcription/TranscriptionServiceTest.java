package com.callos.platform.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.ai.AiInsightsService;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.TranscriptionProperties;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingSourceType;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.storage.StoragePort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TranscriptionServiceTest {

    private final TranscriptionJobRepository jobRepo = mock(TranscriptionJobRepository.class);
    private final TranscriptRepository transcriptRepo = mock(TranscriptRepository.class);
    private final RecordingRepository recordingRepo = mock(RecordingRepository.class);
    private final UserRepository userRepo = mock(UserRepository.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService accessService = new TenantAccessService(membershipRepo, orgRepo);
    private final StoragePort storagePort = mock(StoragePort.class);
    private final TranscriptionPort sttPort = new MockTranscriptionAdapter();
    private final AiInsightsService aiInsightsService = mock(AiInsightsService.class);
    private final AuditService auditService = mock(AuditService.class);

    private final TranscriptionService service = new TranscriptionService(
            jobRepo, transcriptRepo, recordingRepo, userRepo,
            accessService, storagePort, sttPort, TranscriptionProperties.defaults(),
            aiInsightsService, auditService, new ObjectMapper());

    private AuthenticatedPrincipal emp(UUID userId, UUID orgId) {
        return new AuthenticatedPrincipal(
                userId, "emp@example.com", "Rep", orgId, UUID.randomUUID(),
                OrganizationRole.EMPLOYEE, RolePermissionPolicy.capabilitiesFor(OrganizationRole.EMPLOYEE),
                null, Set.of());
    }

    private RecordingEntity availableRecording(UUID recId, UUID orgId, UUID ownerId) {
        return new RecordingEntity(
                recId, orgId, null, ownerId, ownerId,
                RecordingSourceType.USER_UPLOAD, null, true, "Consent",
                RecordingStatus.AVAILABLE, "demo.wav", "audio/wav", 128, 15,
                "b".repeat(64), "recordings/" + orgId + "/" + recId + ".wav",
                null, null, RetentionState.ACTIVE, Instant.now(), Instant.now());
    }

    @Test
    void enforcesDuplicateJobGuardsAndAllowsExplicitReprocess() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();
        AuthenticatedPrincipal caller = emp(ownerId, orgId);
        RecordingEntity rec = availableRecording(recId, orgId, ownerId);

        when(recordingRepo.findByIdAndOrganizationId(recId, orgId)).thenReturn(Optional.of(rec));
        when(jobRepo.existsByOrganizationIdAndRecordingIdAndStatusIn(any(), any(), any()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.startTranscription(caller, recId, "en", false, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("TRANSCRIPTION_ALREADY_IN_PROGRESS"));

        when(jobRepo.existsByOrganizationIdAndRecordingIdAndStatusIn(any(), any(), any()))
                .thenReturn(false);
        TranscriptionJobEntity completed = new TranscriptionJobEntity(
                UUID.randomUUID(), orgId, recId, ownerId,
                TranscriptionJobStatus.COMPLETED, "en", "mock", 3, null, Instant.now(), Instant.now());
        when(jobRepo.findByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(orgId, recId))
                .thenReturn(List.of(completed));

        assertThatThrownBy(() -> service.startTranscription(caller, recId, "en", false, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("TRANSCRIPTION_ALREADY_EXISTS"));

        TranscriptionService.TranscriptionJobView reprocessed =
                service.startTranscription(caller, recId, "en", true, "127.0.0.1");
        assertThat(reprocessed.reprocessOfJobId()).isEqualTo(completed.getId());
        assertThat(reprocessed.status()).isEqualTo(TranscriptionJobStatus.QUEUED);
    }

    @Test
    void enforcesBoundedRetryAndAuditsInvalidTransitionsAndClaimsAtomically() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        AuthenticatedPrincipal caller = emp(ownerId, orgId);
        RecordingEntity rec = availableRecording(recId, orgId, ownerId);

        TranscriptionJobEntity job = new TranscriptionJobEntity(
                jobId, orgId, recId, ownerId,
                TranscriptionJobStatus.COMPLETED, "en", "mock", 3, null, Instant.now(), Instant.now());

        when(jobRepo.findByIdAndOrganizationId(jobId, orgId)).thenReturn(Optional.of(job));
        when(recordingRepo.findByIdAndOrganizationId(recId, orgId)).thenReturn(Optional.of(rec));

        // Cannot cancel or retry a COMPLETED job
        assertThatThrownBy(() -> service.cancelJob(caller, jobId, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("INVALID_TRANSCRIPTION_TRANSITION");
                });
        verify(auditService).record(
                orgId, ownerId, "emp@example.com",
                "INVALID_TRANSCRIPTION_TRANSITION", "TranscriptionJob", jobId.toString(),
                java.util.Map.of("currentStatus", "COMPLETED", "attemptedAction", "CANCEL"), "127.0.0.1");

        // Retry allowed when FAILED below maxAttempts, rejected when maxAttempts exhausted
        job.setStatus(TranscriptionJobStatus.FAILED);
        job.setAttemptCount(1);
        TranscriptionService.TranscriptionJobView retried = service.retryJob(caller, jobId, "127.0.0.1");
        assertThat(retried.status()).isEqualTo(TranscriptionJobStatus.QUEUED);

        job.setStatus(TranscriptionJobStatus.FAILED);
        job.setAttemptCount(3);
        assertThatThrownBy(() -> service.retryJob(caller, jobId, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("TRANSCRIPTION_RETRY_LIMIT_EXCEEDED"));

        // Atomic claiming increments attempt count and sets PROCESSING
        job.setStatus(TranscriptionJobStatus.QUEUED);
        when(jobRepo.lockNextQueuedJobs(10)).thenReturn(List.of(job));
        List<UUID> claimed = service.claimQueuedJobIds(10);
        assertThat(claimed).containsExactly(jobId);
        assertThat(job.getStatus()).isEqualTo(TranscriptionJobStatus.PROCESSING);
        assertThat(job.getAttemptCount()).isEqualTo(4);
    }
}
