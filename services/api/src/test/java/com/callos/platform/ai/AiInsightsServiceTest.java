package com.callos.platform.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.callos.platform.ai.CallInsightsPort.ExtractedInsights;
import com.callos.platform.ai.CallInsightsPort.InsightsOutcome;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.crm.FollowUpService;
import com.callos.platform.organization.MembershipRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingSourceType;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.OrganizationRole;
import com.callos.platform.security.RolePermissionPolicy;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.transcription.TranscriptEntity;
import com.callos.platform.transcription.TranscriptRepository;
import com.callos.platform.transcription.TranscriptionJobEntity;
import com.callos.platform.transcription.TranscriptionJobStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AiInsightsServiceTest {

    private final CallAiInsightRepository insightRepo = mock(CallAiInsightRepository.class);
    private final RecordingRepository recordingRepo = mock(RecordingRepository.class);
    private final TranscriptRepository transcriptRepo = mock(TranscriptRepository.class);
    private final FollowUpService followUpService = mock(FollowUpService.class);
    private final MembershipRepository membershipRepo = mock(MembershipRepository.class);
    private final OrganizationRepository orgRepo = mock(OrganizationRepository.class);
    private final TenantAccessService accessService = new TenantAccessService(membershipRepo, orgRepo);
    private final CallInsightsPort insightsPort = mock(CallInsightsPort.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AiInsightsService service = new AiInsightsService(
            insightRepo,
            recordingRepo,
            transcriptRepo,
            followUpService,
            accessService,
            insightsPort,
            auditService,
            new ObjectMapper());

    private AuthenticatedPrincipal principal(UUID userId, UUID orgId, OrganizationRole role) {
        return new AuthenticatedPrincipal(
                userId, "rep@example.com", "Sales Rep", orgId, UUID.randomUUID(),
                role, RolePermissionPolicy.capabilitiesFor(role), null, Set.of());
    }

    private OrganizationEntity org(UUID orgId) {
        return new OrganizationEntity(
                orgId, "ORG-AI1", "Shraviq AI Org", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE",
                Instant.now(), Instant.now());
    }

    private RecordingEntity recording(UUID recId, UUID orgId, UUID ownerId, UUID callId) {
        return new RecordingEntity(
                recId, orgId, callId, ownerId, ownerId,
                RecordingSourceType.USER_UPLOAD, null, true, "Consent",
                RecordingStatus.AVAILABLE, "demo.wav", "audio/wav", 256, 45,
                "a".repeat(64), "recordings/" + orgId + "/" + recId + ".wav",
                null, null, RetentionState.ACTIVE, Instant.now(), Instant.now());
    }

    @Test
    void handlesProviderExceptionsSafelyWithoutAutonomousCrmMutations() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        UUID transcriptId = UUID.randomUUID();

        RecordingEntity rec = recording(recId, orgId, ownerId, UUID.randomUUID());
        TranscriptionJobEntity job = new TranscriptionJobEntity(
                jobId, orgId, recId, ownerId, TranscriptionJobStatus.COMPLETED,
                "en", "mock", 1, null, Instant.now(), Instant.now());
        TranscriptEntity transcript = new TranscriptEntity(
                transcriptId, orgId, recId, jobId, "Rep discussed pricing.", "[]",
                "en", "mock", "mock-stt-v1", 0.94, Instant.now(), Instant.now());

        when(insightsPort.providerName()).thenReturn("openai");
        when(insightsPort.extract(any())).thenThrow(new RuntimeException("Simulated upstream crash"));
        when(insightRepo.findByOrganizationIdAndTranscriptId(orgId, transcriptId)).thenReturn(Optional.empty());

        AiInsightsService.AiInsightView failedView =
                service.generateForTranscript(rec, job, transcript, List.of());

        assertThat(failedView.status()).isEqualTo(AiInsightStatus.FAILED);
        assertThat(failedView.validationPassed()).isFalse();
        assertThat(failedView.failureCategory()).isEqualTo("AI_EXTRACTION_ERROR");
        verify(insightRepo).save(any(CallAiInsightEntity.class));
        verifyNoInteractions(followUpService);
    }

    @Test
    void gatesCrmFollowUpCreationBehindHumanApprovalAndSupportsInaccuracyFlagging() {
        UUID orgId = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();
        UUID callId = UUID.randomUUID();
        UUID insightId = UUID.randomUUID();

        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org(orgId)));
        RecordingEntity rec = recording(recId, orgId, ownerId, callId);
        when(recordingRepo.findByIdAndOrganizationId(recId, orgId)).thenReturn(Optional.of(rec));

        CallAiInsightEntity entity = new CallAiInsightEntity(
                insightId, orgId, recId, UUID.randomUUID(), UUID.randomUUID(),
                AiInsightStatus.FAILED, "mock", "mock-insights-v1", "callos-insights-v1", "1.0",
                false, Instant.now(), Instant.now());
        when(insightRepo.findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(orgId, recId))
                .thenReturn(Optional.of(entity));

        AuthenticatedPrincipal caller = principal(ownerId, orgId, OrganizationRole.EMPLOYEE);
        Instant dueAt = Instant.now().plusSeconds(3600);

        // Unvalidated insights cannot produce CRM follow-ups
        assertThatThrownBy(() -> service.applyFollowUpSuggestion(caller, recId, 0, dueAt, null, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("AI_INSIGHTS_NOT_VALIDATED");
                });
        verifyNoInteractions(followUpService);

        // Complete validation & mark flagged inaccuracy -> verify flag state
        entity.setStatus(AiInsightStatus.COMPLETED);
        entity.setValidationPassed(true);
        entity.setSuggestedNextStepsJson("[\"Send enterprise pricing breakdown\"]");

        AiInsightsService.AiInsightView flagged =
                service.flagInaccuracy(caller, recId, true, "Wrong discount tier quoted", "127.0.0.1");
        assertThat(flagged.flaggedInaccurate()).isTrue();
        assertThat(flagged.flagReason()).isEqualTo("Wrong discount tier quoted");
        assertThat(flagged.aiGenerated()).isTrue();
        assertThat(flagged.contentLabel()).isEqualTo("AI_GENERATED_INTERPRETATION");

        // Missing TRANSCRIPTS_READ capability blocked even with FOLLOWUPS_MANAGE
        AuthenticatedPrincipal withoutTranscriptPerm = new AuthenticatedPrincipal(
                ownerId, "rep@example.com", "Sales Rep", orgId, UUID.randomUUID(),
                OrganizationRole.EMPLOYEE, Set.of(Capability.FOLLOWUPS_MANAGE), null, Set.of());
        assertThatThrownBy(() -> service.applyFollowUpSuggestion(
                withoutTranscriptPerm, recId, 0, dueAt, null, "127.0.0.1"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));

        // Explicit human approval invokes FollowUpService.createFollowUp + audits decision
        FollowUpService.FollowUpView stubCreated = new FollowUpService.FollowUpView(
                UUID.randomUUID(), null, null, callId, ownerId, "Sales Rep",
                "Send enterprise pricing breakdown", "notes", dueAt,
                com.callos.platform.crm.FollowUpStatus.PENDING, false, null, Instant.now());
        when(followUpService.createFollowUp(eq(caller), any(), eq("127.0.0.1"))).thenReturn(stubCreated);

        FollowUpService.FollowUpView created =
                service.applyFollowUpSuggestion(caller, recId, 0, dueAt, null, "127.0.0.1");
        assertThat(created.title()).isEqualTo("Send enterprise pricing breakdown");
        verify(auditService).record(
                eq(orgId),
                eq(ownerId),
                eq("rep@example.com"),
                eq("AI_SUGGESTION_HUMAN_APPROVED"),
                eq("FollowUp"),
                eq(stubCreated.id().toString()),
                any(),
                eq("127.0.0.1"));
    }
}
