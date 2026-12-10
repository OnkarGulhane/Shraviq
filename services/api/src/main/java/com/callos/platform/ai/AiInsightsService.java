package com.callos.platform.ai;

import com.callos.platform.ai.CallInsightsPort.ExtractCommand;
import com.callos.platform.ai.CallInsightsPort.ExtractedInsights;
import com.callos.platform.ai.CallInsightsPort.InsightsOutcome;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.crm.FollowUpService;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import com.callos.platform.transcription.TranscriptEntity;
import com.callos.platform.transcription.TranscriptRepository;
import com.callos.platform.transcription.TranscriptionJobEntity;
import com.callos.platform.transcription.TranscriptionPort.TranscriptSegment;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generates, validates, flags, and exposes strictly isolated AI conversation insights
 * while gating any CRM follow-up creation behind explicit human approval
 * (AI-009..017, ASEC-001..008).
 */
@Service
public class AiInsightsService {

    private static final Logger log = LoggerFactory.getLogger(AiInsightsService.class);

    private final CallAiInsightRepository insightRepository;
    private final RecordingRepository recordingRepository;
    private final TranscriptRepository transcriptRepository;
    private final FollowUpService followUpService;
    private final TenantAccessService tenantAccessService;
    private final CallInsightsPort insightsPort;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public AiInsightsService(
            CallAiInsightRepository insightRepository,
            RecordingRepository recordingRepository,
            TranscriptRepository transcriptRepository,
            FollowUpService followUpService,
            TenantAccessService tenantAccessService,
            CallInsightsPort insightsPort,
            AuditService auditService,
            ObjectMapper objectMapper) {
        this.insightRepository = insightRepository;
        this.recordingRepository = recordingRepository;
        this.transcriptRepository = transcriptRepository;
        this.followUpService = followUpService;
        this.tenantAccessService = tenantAccessService;
        this.insightsPort = insightsPort;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AiInsightView generateForTranscript(
            RecordingEntity recording,
            TranscriptionJobEntity job,
            TranscriptEntity transcript,
            List<TranscriptSegment> segments) {
        UUID orgId = recording.getOrganizationId();
        InsightsOutcome outcome;
        try {
            outcome = insightsPort.extract(new ExtractCommand(
                    job.getId(),
                    orgId,
                    recording.getId(),
                    transcript.getDetectedLanguage(),
                    transcript.getTranscriptText(),
                    segments));
        } catch (Exception ex) {
            log.warn("AI insights provider threw unexpectedly jobId={}", job.getId(), ex);
            outcome = new InsightsOutcome.Failed(
                    "AI_EXTRACTION_ERROR",
                    "AI insights generation failed safely without affecting the transcript",
                    true);
        }

        Instant now = Instant.now();
        CallAiInsightEntity entity = insightRepository
                .findByOrganizationIdAndTranscriptId(orgId, transcript.getId())
                .orElseGet(() -> new CallAiInsightEntity(
                        UUID.randomUUID(),
                        orgId,
                        recording.getId(),
                        job.getId(),
                        transcript.getId(),
                        AiInsightStatus.PENDING,
                        insightsPort.providerName(),
                        "unknown",
                        AiInsightSecurityGuard.PROMPT_TEMPLATE_VERSION,
                        AiInsightSecurityGuard.SCHEMA_VERSION,
                        false,
                        now,
                        now));

        if (outcome instanceof InsightsOutcome.Completed completed) {
            ExtractedInsights data = completed.insights();
            entity.setStatus(AiInsightStatus.COMPLETED);
            entity.setSummaryText(data.summary());
            entity.setConversationPurpose(data.conversationPurpose());
            entity.setCustomerIntent(data.customerIntent());
            entity.setKeyTopicsJson(writeJsonList(data.keyTopics()));
            entity.setObjectionsJson(writeJsonList(data.objections()));
            entity.setCommitmentsJson(writeJsonList(data.commitments()));
            entity.setSuggestedNextStepsJson(writeJsonList(data.suggestedNextSteps()));
            entity.setScore(data.score());
            entity.setProvider(completed.provider());
            entity.setModelVersion(completed.modelVersion());
            entity.setPromptTemplateVersion(completed.promptTemplateVersion());
            entity.setSchemaVersion(completed.schemaVersion());
            entity.setValidationPassed(true);
            entity.setFailureCategory(null);
            entity.setFailureMessage(null);
            entity.setFlaggedInaccurate(false);
            entity.setFlagReason(null);
            entity.setFlaggedByUserId(null);
            entity.setFlaggedAt(null);
            entity.setUpdatedAt(now);
            insightRepository.save(entity);

            log.info(
                    "AI insights validated jobId={} provider={} model={} template={} outcome=VALIDATED",
                    job.getId(),
                    completed.provider(),
                    completed.modelVersion(),
                    completed.promptTemplateVersion());

            auditService.record(
                    orgId,
                    job.getRequestedByUserId(),
                    null,
                    "AI_INSIGHTS_COMPLETED",
                    "CallAiInsight",
                    entity.getId().toString(),
                    Map.of(
                            "provider", completed.provider(),
                            "modelVersion", completed.modelVersion(),
                            "promptTemplateVersion", completed.promptTemplateVersion(),
                            "score", data.score()),
                    null);
        } else {
            InsightsOutcome.Failed failed = (InsightsOutcome.Failed) outcome;
            entity.setStatus(AiInsightStatus.FAILED);
            entity.setValidationPassed(false);
            entity.setFailureCategory(truncate(failed.category(), 64));
            entity.setFailureMessage(truncate(failed.safeMessage(), 255));
            entity.setUpdatedAt(now);
            insightRepository.save(entity);

            log.warn(
                    "AI insights validation/provider failed jobId={} category={} template={}",
                    job.getId(),
                    failed.category(),
                    AiInsightSecurityGuard.PROMPT_TEMPLATE_VERSION);

            auditService.record(
                    orgId,
                    job.getRequestedByUserId(),
                    null,
                    "AI_INSIGHTS_FAILED",
                    "CallAiInsight",
                    entity.getId().toString(),
                    Map.of("category", entity.getFailureCategory()),
                    null);
        }

        return toView(entity);
    }

    @Transactional
    public AiInsightView generateForRecording(
            AuthenticatedPrincipal principal, UUID recordingId, String ipAddress) {
        RecordingEntity recording =
                loadAuthorizedRecording(principal, recordingId, Capability.TRANSCRIPTS_CREATE);
        if (recording.getStatus() != RecordingStatus.AVAILABLE
                || recording.getRetentionState() == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RECORDING_NOT_AVAILABLE",
                    "Recording is not available for AI insight generation");
        }
        TranscriptEntity transcript = transcriptRepository
                .findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.CONFLICT,
                        "TRANSCRIPT_REQUIRED",
                        "A completed transcript is required before generating AI insights"));

        TranscriptionJobEntity pseudoJobRef = new TranscriptionJobEntity(
                transcript.getTranscriptionJobId(),
                recording.getOrganizationId(),
                recordingId,
                principal.userId(),
                com.callos.platform.transcription.TranscriptionJobStatus.COMPLETED,
                transcript.getDetectedLanguage(),
                transcript.getProvider(),
                3,
                null,
                transcript.getCreatedAt(),
                transcript.getUpdatedAt());

        List<TranscriptSegment> segments = deserializeSegments(transcript.getSegmentsJson());
        AiInsightView view = generateForTranscript(recording, pseudoJobRef, transcript, segments);

        auditService.record(
                recording.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "AI_INSIGHTS_MANUAL_TRIGGER",
                "Recording",
                recordingId.toString(),
                Map.of("status", view.status().name()),
                ipAddress);
        return view;
    }

    @Transactional(readOnly = true)
    public AiInsightView getInsightsForRecording(AuthenticatedPrincipal principal, UUID recordingId) {
        RecordingEntity recording =
                loadAuthorizedRecording(principal, recordingId, Capability.TRANSCRIPTS_READ);
        CallAiInsightEntity entity = insightRepository
                .findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "AI_INSIGHTS_NOT_FOUND",
                        "No AI insights generated for this recording yet"));
        return toView(entity);
    }

    @Transactional
    public AiInsightView flagInaccuracy(
            AuthenticatedPrincipal principal,
            UUID recordingId,
            boolean flagged,
            String reason,
            String ipAddress) {
        RecordingEntity recording =
                loadAuthorizedRecording(principal, recordingId, Capability.TRANSCRIPTS_READ);
        CallAiInsightEntity entity = insightRepository
                .findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "AI_INSIGHTS_NOT_FOUND",
                        "No AI insights found to flag"));

        Instant now = Instant.now();
        entity.setFlaggedInaccurate(flagged);
        entity.setFlagReason(flagged ? truncate(trimToNull(reason), 255) : null);
        entity.setFlaggedByUserId(flagged ? principal.userId() : null);
        entity.setFlaggedAt(flagged ? now : null);
        entity.setUpdatedAt(now);
        insightRepository.save(entity);

        auditService.record(
                recording.getOrganizationId(),
                principal.userId(),
                principal.email(),
                flagged ? "AI_INSIGHT_FLAGGED_INACCURATE" : "AI_INSIGHT_FLAG_CLEARED",
                "CallAiInsight",
                entity.getId().toString(),
                Map.of("flagged", flagged),
                ipAddress);
        return toView(entity);
    }

    /**
     * Explicit human-in-the-loop CRM Follow-up creation from an AI-suggested next step (ASEC-006).
     */
    @Transactional
    public FollowUpService.FollowUpView applyFollowUpSuggestion(
            AuthenticatedPrincipal principal,
            UUID recordingId,
            Integer suggestionIndex,
            Instant dueAt,
            String overrideTitle,
            String ipAddress) {
        RecordingEntity recording =
                loadAuthorizedRecording(principal, recordingId, Capability.FOLLOWUPS_MANAGE);
        if (!principal.hasCapability(Capability.TRANSCRIPTS_READ)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "FORBIDDEN", "Missing transcripts.read permission");
        }
        CallAiInsightEntity entity = insightRepository
                .findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
                        recording.getOrganizationId(), recordingId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "AI_INSIGHTS_NOT_FOUND",
                        "No AI insights available for this recording"));

        if (entity.getStatus() != AiInsightStatus.COMPLETED || !entity.isValidationPassed()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "AI_INSIGHTS_NOT_VALIDATED",
                    "Cannot apply suggestions from unvalidated or failed AI insights");
        }

        List<String> steps = deserializeList(entity.getSuggestedNextStepsJson());
        String selectedTitle = trimToNull(overrideTitle);
        if (selectedTitle == null) {
            int idx = suggestionIndex != null ? suggestionIndex : 0;
            if (idx < 0 || idx >= steps.size()) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_SUGGESTION_INDEX",
                        "Requested AI suggested next step index is out of range");
            }
            selectedTitle = steps.get(idx);
        }

        String safeNotes = "Human-approved from AI Call Insights ("
                + entity.getModelVersion()
                + " / "
                + entity.getPromptTemplateVersion()
                + ")";
        FollowUpService.FollowUpView created = followUpService.createFollowUp(
                principal,
                new FollowUpService.CreateFollowUpCommand(
                        null,
                        recording.getCallEventId(),
                        recording.getOwnerUserId(),
                        truncate(selectedTitle, 200),
                        safeNotes,
                        dueAt),
                ipAddress);

        auditService.record(
                recording.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "AI_SUGGESTION_HUMAN_APPROVED",
                "FollowUp",
                created.id().toString(),
                Map.of(
                        "recordingId", recordingId.toString(),
                        "insightId", entity.getId().toString()),
                ipAddress);

        return created;
    }

    private RecordingEntity loadAuthorizedRecording(
            AuthenticatedPrincipal principal, UUID recordingId, Capability requiredCapability) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, requiredCapability, null);
        RecordingEntity recording = recordingRepository
                .findByIdAndOrganizationId(recordingId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, recording.getOwnerUserId(), "recording");
        return recording;
    }

    private AiInsightView toView(CallAiInsightEntity entity) {
        return new AiInsightView(
                entity.getId(),
                entity.getRecordingId(),
                entity.getTranscriptionJobId(),
                entity.getTranscriptId(),
                entity.getStatus(),
                entity.getSummaryText(),
                entity.getConversationPurpose(),
                entity.getCustomerIntent(),
                deserializeList(entity.getKeyTopicsJson()),
                deserializeList(entity.getObjectionsJson()),
                deserializeList(entity.getCommitmentsJson()),
                deserializeList(entity.getSuggestedNextStepsJson()),
                entity.getScore(),
                entity.getProvider(),
                entity.getModelVersion(),
                entity.getPromptTemplateVersion(),
                entity.getSchemaVersion(),
                entity.isValidationPassed(),
                entity.getFailureCategory(),
                entity.getFailureMessage(),
                entity.isFlaggedInaccurate(),
                entity.getFlagReason(),
                entity.getFlaggedAt(),
                entity.isAiGenerated(),
                "AI_GENERATED_INTERPRETATION",
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private String writeJsonList(List<String> items) {
        try {
            return objectMapper.writeValueAsString(items == null ? List.of() : items);
        } catch (Exception ex) {
            return "[]";
        }
    }

    private List<String> deserializeList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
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

    private static String trimToNull(String val) {
        if (val == null) return null;
        String trimmed = val.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) return null;
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }

    public record AiInsightView(
            UUID id,
            UUID recordingId,
            UUID transcriptionJobId,
            UUID transcriptId,
            AiInsightStatus status,
            String summary,
            String conversationPurpose,
            String customerIntent,
            List<String> keyTopics,
            List<String> objections,
            List<String> commitments,
            List<String> suggestedNextSteps,
            Integer score,
            String provider,
            String modelVersion,
            String promptTemplateVersion,
            String schemaVersion,
            boolean validationPassed,
            String failureCategory,
            String failureMessage,
            boolean flaggedInaccurate,
            String flagReason,
            Instant flaggedAt,
            boolean aiGenerated,
            String contentLabel,
            Instant createdAt,
            Instant updatedAt) {}
}
