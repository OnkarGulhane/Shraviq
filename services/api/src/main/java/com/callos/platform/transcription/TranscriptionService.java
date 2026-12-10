package com.callos.platform.transcription;

import com.callos.platform.ai.AiInsightsService;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.TranscriptionProperties;
import com.callos.platform.events.EntitlementChecker;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.events.PlatformEventPublisher;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptionPort.TranscriptSegment;
import com.callos.platform.transcription.TranscriptionPort.TranscriptionCommand;
import com.callos.platform.transcription.TranscriptionPort.TranscriptionOutcome;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates idempotent asynchronous transcription jobs, SRS §10.1 state transitions,
 * atomic {@code SKIP LOCKED} worker claiming, bounded retry, and verbatim transcript reads
 * (AI-001..009, UC-07).
 */
@Service
public class TranscriptionService {

    private static final Logger log = LoggerFactory.getLogger(TranscriptionService.class);
    private static final Set<TranscriptionJobStatus> ACTIVE_STATUSES = Set.of(
            TranscriptionJobStatus.PENDING,
            TranscriptionJobStatus.QUEUED,
            TranscriptionJobStatus.PROCESSING);

    private final TranscriptionJobRepository jobRepository;
    private final TranscriptRepository transcriptRepository;
    private final RecordingRepository recordingRepository;
    private final UserRepository userRepository;
    private final TenantAccessService tenantAccessService;
    private final StoragePort storagePort;
    private final TranscriptionPort transcriptionPort;
    private final TranscriptionProperties transcriptionProperties;
    private final AiInsightsService aiInsightsService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final PlatformEventPublisher eventPublisher;
    private final EntitlementChecker entitlementChecker;

    public TranscriptionService(
            TranscriptionJobRepository jobRepository,
            TranscriptRepository transcriptRepository,
            RecordingRepository recordingRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            StoragePort storagePort,
            TranscriptionPort transcriptionPort,
            TranscriptionProperties transcriptionProperties,
            AiInsightsService aiInsightsService,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this(
                jobRepository,
                transcriptRepository,
                recordingRepository,
                userRepository,
                tenantAccessService,
                storagePort,
                transcriptionPort,
                transcriptionProperties,
                aiInsightsService,
                auditService,
                objectMapper,
                PlatformEventPublisher.noop(),
                EntitlementChecker.noop());
    }

    public TranscriptionService(
            TranscriptionJobRepository jobRepository,
            TranscriptRepository transcriptRepository,
            RecordingRepository recordingRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            StoragePort storagePort,
            TranscriptionPort transcriptionPort,
            TranscriptionProperties transcriptionProperties,
            AiInsightsService aiInsightsService,
            AuditService auditService,
            ObjectMapper objectMapper,
            PlatformEventPublisher eventPublisher) {
        this(
                jobRepository,
                transcriptRepository,
                recordingRepository,
                userRepository,
                tenantAccessService,
                storagePort,
                transcriptionPort,
                transcriptionProperties,
                aiInsightsService,
                auditService,
                objectMapper,
                eventPublisher,
                EntitlementChecker.noop());
    }

    @Autowired
    public TranscriptionService(
            TranscriptionJobRepository jobRepository,
            TranscriptRepository transcriptRepository,
            RecordingRepository recordingRepository,
            UserRepository userRepository,
            TenantAccessService tenantAccessService,
            StoragePort storagePort,
            TranscriptionPort transcriptionPort,
            TranscriptionProperties transcriptionProperties,
            AiInsightsService aiInsightsService,
            AuditService auditService,
            ObjectMapper objectMapper,
            PlatformEventPublisher eventPublisher,
            EntitlementChecker entitlementChecker) {
        this.jobRepository = jobRepository;
        this.transcriptRepository = transcriptRepository;
        this.recordingRepository = recordingRepository;
        this.userRepository = userRepository;
        this.tenantAccessService = tenantAccessService;
        this.storagePort = storagePort;
        this.transcriptionPort = transcriptionPort;
        this.transcriptionProperties = transcriptionProperties;
        this.aiInsightsService = aiInsightsService;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
        this.entitlementChecker = entitlementChecker != null ? entitlementChecker : EntitlementChecker.noop();
    }

    @Transactional
    public TranscriptionJobView startTranscription(
            AuthenticatedPrincipal principal,
            UUID recordingId,
            String languageCode,
            Boolean reprocess,
            String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.TRANSCRIPTS_CREATE, null);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(recordingId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, recording.getOwnerUserId(), "recording");

        if (recording.getStatus() != RecordingStatus.AVAILABLE
                || recording.getRetentionState() == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RECORDING_NOT_AVAILABLE",
                    "Recording must be AVAILABLE before starting transcription");
        }

        entitlementChecker.assertTranscriptionMinutesAvailable(
                recording.getOrganizationId(), recording.getDurationSeconds());

        if (jobRepository.existsByOrganizationIdAndRecordingIdAndStatusIn(
                recording.getOrganizationId(), recordingId, ACTIVE_STATUSES)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TRANSCRIPTION_ALREADY_IN_PROGRESS",
                    "An active transcription job already exists for this recording");
        }

        List<TranscriptionJobEntity> history =
                jobRepository.findByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId);
        TranscriptionJobEntity latest = history.isEmpty() ? null : history.getFirst();
        if (latest != null
                && (latest.getStatus() == TranscriptionJobStatus.COMPLETED
                        || latest.getStatus() == TranscriptionJobStatus.NO_VOICE)
                && !Boolean.TRUE.equals(reprocess)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TRANSCRIPTION_ALREADY_EXISTS",
                    "Transcript already exists for this recording; pass reprocess=true to rerun");
        }

        String normalizedLang = (languageCode == null || languageCode.isBlank())
                ? transcriptionProperties.defaultLanguage()
                : languageCode.trim().toLowerCase(Locale.ROOT);
        UUID reprocessOfId = (Boolean.TRUE.equals(reprocess) && latest != null) ? latest.getId() : null;

        Instant now = Instant.now();
        TranscriptionJobEntity job = new TranscriptionJobEntity(
                UUID.randomUUID(),
                recording.getOrganizationId(),
                recordingId,
                principal.userId(),
                TranscriptionJobStatus.PENDING,
                normalizedLang,
                transcriptionPort.providerName(),
                transcriptionProperties.maxRetryAttempts(),
                reprocessOfId,
                now,
                now);
        jobRepository.saveAndFlush(job);

        // Transition explicitly PENDING -> QUEUED per SRS §10.1
        job.setStatus(TranscriptionJobStatus.QUEUED);
        job.setUpdatedAt(Instant.now());
        jobRepository.save(job);

        auditService.record(
                recording.getOrganizationId(),
                principal.userId(),
                principal.email(),
                reprocessOfId != null ? "TRANSCRIPTION_JOB_REPROCESSED" : "TRANSCRIPTION_JOB_QUEUED",
                "TranscriptionJob",
                job.getId().toString(),
                Map.of(
                        "recordingId", recordingId.toString(),
                        "provider", job.getProvider(),
                        "languageCode", normalizedLang),
                ipAddress);

        return toView(job, recording, principal.fullName());
    }

    @Transactional
    public List<UUID> claimQueuedJobIds(int batchSize) {
        if (batchSize <= 0) {
            return List.of();
        }
        List<TranscriptionJobEntity> locked = jobRepository.lockNextQueuedJobs(batchSize);
        if (locked.isEmpty()) {
            return List.of();
        }
        Instant now = Instant.now();
        List<UUID> claimedIds = new ArrayList<>(locked.size());
        for (TranscriptionJobEntity job : locked) {
            job.setStatus(TranscriptionJobStatus.PROCESSING);
            job.setAttemptCount(job.getAttemptCount() + 1);
            job.setStartedAt(now);
            job.setUpdatedAt(now);
            claimedIds.add(job.getId());
        }
        jobRepository.saveAllAndFlush(locked);
        return claimedIds;
    }

    @Transactional
    public void processClaimedJob(UUID jobId) {
        TranscriptionJobEntity job = jobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != TranscriptionJobStatus.PROCESSING) {
            return;
        }
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(job.getRecordingId(), job.getOrganizationId())
                .orElse(null);
        if (recording == null
                || recording.getStatus() != RecordingStatus.AVAILABLE
                || recording.getRetentionState() == RetentionState.PURGED) {
            Instant now = Instant.now();
            job.setStatus(TranscriptionJobStatus.CANCELLED);
            job.setFailureCategory("RECORDING_UNAVAILABLE");
            job.setFailureMessage("Recording was deleted or purged before transcription ran");
            job.setCompletedAt(now);
            job.setUpdatedAt(now);
            jobRepository.save(job);
            return;
        }

        try {
            byte[] audioBytes = storagePort.getObject(recording.getStorageObjectKey());
            TranscriptionOutcome outcome = transcriptionPort.transcribe(new TranscriptionCommand(
                    job.getId(),
                    recording.getId(),
                    audioBytes,
                    recording.getContentType(),
                    recording.getOriginalFilename(),
                    job.getLanguageCode()));

            Instant doneAt = Instant.now();
            if (outcome instanceof TranscriptionOutcome.Completed completed) {
                TranscriptEntity transcript = new TranscriptEntity(
                        UUID.randomUUID(),
                        job.getOrganizationId(),
                        recording.getId(),
                        job.getId(),
                        completed.transcriptText(),
                        objectMapper.writeValueAsString(completed.segments()),
                        completed.detectedLanguage(),
                        transcriptionPort.providerName(),
                        completed.modelVersion(),
                        completed.confidenceScore(),
                        doneAt,
                        doneAt);
                transcriptRepository.save(transcript);

                job.setStatus(TranscriptionJobStatus.COMPLETED);
                job.setModelVersion(completed.modelVersion());
                job.setFailureCategory(null);
                job.setFailureMessage(null);
                job.setCompletedAt(doneAt);
                job.setUpdatedAt(doneAt);
                jobRepository.save(job);

                auditService.record(
                        job.getOrganizationId(),
                        job.getRequestedByUserId(),
                        null,
                        "TRANSCRIPTION_COMPLETED",
                        "TranscriptionJob",
                        job.getId().toString(),
                        Map.of("modelVersion", completed.modelVersion(), "language", completed.detectedLanguage()),
                        null);

                eventPublisher.publish(new PlatformBusinessEvent(
                        job.getOrganizationId(),
                        "transcript.completed",
                        "Transcript",
                        transcript.getId(),
                        job.getRequestedByUserId(),
                        Map.of(
                                "transcriptId", transcript.getId().toString(),
                                "recordingId", recording.getId().toString(),
                                "transcriptionJobId", job.getId().toString(),
                                "provider", transcriptionPort.providerName(),
                                "modelVersion", completed.modelVersion(),
                                "detectedLanguage", completed.detectedLanguage()),
                        doneAt));

                try {
                    aiInsightsService.generateForTranscript(
                            recording, job, transcript, completed.segments());
                } catch (Exception ex) {
                    log.warn(
                            "Post-transcription AI insights step failed safely without failing transcript jobId={}",
                            job.getId(),
                            ex);
                }
            } else if (outcome instanceof TranscriptionOutcome.NoVoice noVoice) {
                job.setStatus(TranscriptionJobStatus.NO_VOICE);
                job.setModelVersion(noVoice.modelVersion());
                job.setFailureCategory("NO_VOICE");
                job.setFailureMessage("No intelligible speech detected in recording");
                job.setCompletedAt(doneAt);
                job.setUpdatedAt(doneAt);
                jobRepository.save(job);

                auditService.record(
                        job.getOrganizationId(),
                        job.getRequestedByUserId(),
                        null,
                        "TRANSCRIPTION_NO_VOICE",
                        "TranscriptionJob",
                        job.getId().toString(),
                        Map.of("recordingId", recording.getId().toString()),
                        null);
            } else {
                TranscriptionOutcome.Failed failed = (TranscriptionOutcome.Failed) outcome;
                markFailed(job, failed.category(), failed.safeMessage(), doneAt);
            }
        } catch (Exception ex) {
            log.error("Transcription job failed unexpectedly jobId={}", jobId, ex);
            markFailed(
                    job,
                    "TRANSCRIPTION_PROCESSING_ERROR",
                    "Transcription failed safely during processing",
                    Instant.now());
        }
    }

    @Transactional
    public TranscriptionJobView retryJob(
            AuthenticatedPrincipal principal, UUID jobId, String ipAddress) {
        TranscriptionJobEntity job = loadAuthorizedJob(principal, jobId, Capability.TRANSCRIPTS_CREATE);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(job.getRecordingId(), job.getOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));

        if (job.getStatus() != TranscriptionJobStatus.FAILED) {
            auditInvalidTransition(principal, job, "RETRY", ipAddress);
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_TRANSCRIPTION_TRANSITION",
                    "Only FAILED transcription jobs can be retried");
        }
        if (job.getAttemptCount() >= job.getMaxAttempts()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TRANSCRIPTION_RETRY_LIMIT_EXCEEDED",
                    "Maximum bounded retry attempts reached (" + job.getMaxAttempts() + ")");
        }
        if (jobRepository.existsByOrganizationIdAndRecordingIdAndStatusIn(
                job.getOrganizationId(), job.getRecordingId(), ACTIVE_STATUSES)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "TRANSCRIPTION_ALREADY_IN_PROGRESS",
                    "Another active transcription job is already queued for this recording");
        }

        job.setStatus(TranscriptionJobStatus.QUEUED);
        job.setFailureCategory(null);
        job.setFailureMessage(null);
        job.setCompletedAt(null);
        job.setUpdatedAt(Instant.now());
        jobRepository.save(job);

        auditService.record(
                job.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "TRANSCRIPTION_JOB_RETRIED",
                "TranscriptionJob",
                job.getId().toString(),
                Map.of("attemptCount", job.getAttemptCount()),
                ipAddress);

        return toView(job, recording, principal.fullName());
    }

    @Transactional
    public TranscriptionJobView cancelJob(
            AuthenticatedPrincipal principal, UUID jobId, String ipAddress) {
        TranscriptionJobEntity job = loadAuthorizedJob(principal, jobId, Capability.TRANSCRIPTS_CREATE);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(job.getRecordingId(), job.getOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));

        if (job.getStatus() != TranscriptionJobStatus.PENDING
                && job.getStatus() != TranscriptionJobStatus.QUEUED) {
            auditInvalidTransition(principal, job, "CANCEL", ipAddress);
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_TRANSCRIPTION_TRANSITION",
                    "Only PENDING or QUEUED jobs can be cancelled");
        }

        Instant now = Instant.now();
        job.setStatus(TranscriptionJobStatus.CANCELLED);
        job.setFailureCategory("CANCELLED_BY_USER");
        job.setFailureMessage("Transcription job cancelled before processing");
        job.setCompletedAt(now);
        job.setUpdatedAt(now);
        jobRepository.save(job);

        auditService.record(
                job.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "TRANSCRIPTION_JOB_CANCELLED",
                "TranscriptionJob",
                job.getId().toString(),
                Map.of("recordingId", recording.getId().toString()),
                ipAddress);

        return toView(job, recording, principal.fullName());
    }

    @Transactional(readOnly = true)
    public List<TranscriptionJobView> listJobs(AuthenticatedPrincipal principal, UUID recordingId) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.TRANSCRIPTS_READ, null);
        UUID orgId = principal.activeOrganizationId();
        List<TranscriptionJobEntity> jobs = recordingId != null
                ? jobRepository.findByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(orgId, recordingId)
                : jobRepository.findByOrganizationIdOrderByCreatedAtDesc(orgId);

        if (jobs.isEmpty()) {
            return List.of();
        }
        Set<UUID> recIds = jobs.stream().map(TranscriptionJobEntity::getRecordingId).collect(Collectors.toSet());
        Map<UUID, RecordingEntity> recordings = recordingRepository.findAllById(recIds).stream()
                .collect(Collectors.toMap(RecordingEntity::getId, r -> r));
        Set<UUID> requesterIds = jobs.stream()
                .map(TranscriptionJobEntity::getRequestedByUserId)
                .collect(Collectors.toSet());
        Map<UUID, UserEntity> users = userRepository.findAllById(requesterIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        return jobs.stream()
                .filter(j -> {
                    RecordingEntity rec = recordings.get(j.getRecordingId());
                    if (rec == null) {
                        return false;
                    }
                    return scope.organizationWide()
                            || scope.allowedUserIds().contains(rec.getOwnerUserId());
                })
                .map(j -> {
                    RecordingEntity rec = recordings.get(j.getRecordingId());
                    UserEntity req = users.get(j.getRequestedByUserId());
                    return toView(j, rec, req != null ? req.getFullName() : "");
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public TranscriptionJobView getJob(AuthenticatedPrincipal principal, UUID jobId) {
        TranscriptionJobEntity job = loadAuthorizedJob(principal, jobId, Capability.TRANSCRIPTS_READ);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(job.getRecordingId(), job.getOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        UserEntity req = userRepository.findById(job.getRequestedByUserId()).orElse(null);
        return toView(job, recording, req != null ? req.getFullName() : "");
    }

    @Transactional(readOnly = true)
    public TranscriptView getTranscriptForRecording(AuthenticatedPrincipal principal, UUID recordingId) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.TRANSCRIPTS_READ, null);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(recordingId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, recording.getOwnerUserId(), "recording");

        TranscriptEntity entity = transcriptRepository
                .findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "TRANSCRIPT_NOT_FOUND",
                        "No completed transcript exists for this recording"));

        return new TranscriptView(
                entity.getId(),
                entity.getRecordingId(),
                entity.getTranscriptionJobId(),
                entity.getTranscriptText(),
                deserializeSegments(entity.getSegmentsJson()),
                entity.getDetectedLanguage(),
                entity.getProvider(),
                entity.getModelVersion(),
                entity.getConfidenceScore(),
                false,
                "VERBATIM_TRANSCRIPT",
                entity.getCreatedAt());
    }

    private TranscriptionJobEntity loadAuthorizedJob(
            AuthenticatedPrincipal principal, UUID jobId, Capability capability) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(principal, capability, null);
        TranscriptionJobEntity job = jobRepository
                .findByIdAndOrganizationId(jobId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "TRANSCRIPTION_JOB_NOT_FOUND",
                        "Transcription job not found"));
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(job.getRecordingId(), job.getOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, recording.getOwnerUserId(), "recording");
        return job;
    }

    private void markFailed(
            TranscriptionJobEntity job, String category, String safeMessage, Instant doneAt) {
        job.setStatus(TranscriptionJobStatus.FAILED);
        job.setFailureCategory(truncate(category, 64));
        job.setFailureMessage(truncate(safeMessage, 255));
        job.setCompletedAt(doneAt);
        job.setUpdatedAt(doneAt);
        jobRepository.save(job);

        auditService.record(
                job.getOrganizationId(),
                job.getRequestedByUserId(),
                null,
                "TRANSCRIPTION_FAILED",
                "TranscriptionJob",
                job.getId().toString(),
                Map.of("category", job.getFailureCategory()),
                null);
    }

    private void auditInvalidTransition(
            AuthenticatedPrincipal principal,
            TranscriptionJobEntity job,
            String attemptedAction,
            String ipAddress) {
        auditService.record(
                job.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "INVALID_TRANSCRIPTION_TRANSITION",
                "TranscriptionJob",
                job.getId().toString(),
                Map.of("currentStatus", job.getStatus().name(), "attemptedAction", attemptedAction),
                ipAddress);
    }

    private List<TranscriptSegment> deserializeSegments(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static TranscriptionJobView toView(
            TranscriptionJobEntity job, RecordingEntity recording, String requestedByName) {
        return new TranscriptionJobView(
                job.getId(),
                job.getRecordingId(),
                recording != null ? recording.getOriginalFilename() : "",
                job.getStatus(),
                job.getLanguageCode(),
                job.getProvider(),
                job.getModelVersion(),
                job.getAttemptCount(),
                job.getMaxAttempts(),
                job.getReprocessOfJobId(),
                job.getFailureCategory(),
                job.getFailureMessage(),
                job.getRequestedByUserId(),
                requestedByName,
                job.getStartedAt(),
                job.getCompletedAt(),
                job.getCreatedAt(),
                job.getUpdatedAt());
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    public record TranscriptionJobView(
            UUID id,
            UUID recordingId,
            String originalFilename,
            TranscriptionJobStatus status,
            String languageCode,
            String provider,
            String modelVersion,
            int attemptCount,
            int maxAttempts,
            UUID reprocessOfJobId,
            String failureCategory,
            String failureMessage,
            UUID requestedByUserId,
            String requestedByName,
            Instant startedAt,
            Instant completedAt,
            Instant createdAt,
            Instant updatedAt) {}

    public record TranscriptView(
            UUID id,
            UUID recordingId,
            UUID transcriptionJobId,
            String transcriptText,
            List<TranscriptSegment> segments,
            String detectedLanguage,
            String provider,
            String modelVersion,
            Double confidenceScore,
            boolean aiGenerated,
            String contentLabel,
            Instant createdAt) {}
}
