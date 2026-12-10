package com.callos.platform.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.callos.platform.ai.CallAiInsightRepository;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.CallType;
import com.callos.platform.exports.ExportFormat;
import com.callos.platform.exports.ExportJobEntity;
import com.callos.platform.exports.ExportJobRepository;
import com.callos.platform.exports.ExportJobStatus;
import com.callos.platform.exports.ExportType;
import com.callos.platform.integrations.WebhookDeliveryAttemptRepository;
import com.callos.platform.integrations.WebhookDeliveryRepository;
import com.callos.platform.integrations.WebhookEventRepository;
import com.callos.platform.ops.RetentionSweepService.RetentionSweepResult;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingSourceType;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class RetentionServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void purgesExpiredObjectsAndChildRowsWhilePreservingLegalHoldsAndInvoices() {
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        RecordingRepository recRepo = mock(RecordingRepository.class);
        TranscriptRepository transcriptRepo = mock(TranscriptRepository.class);
        CallAiInsightRepository insightRepo = mock(CallAiInsightRepository.class);
        CallEventRepository callRepo = mock(CallEventRepository.class);
        ExportJobRepository exportRepo = mock(ExportJobRepository.class);
        WebhookDeliveryRepository deliveryRepo = mock(WebhookDeliveryRepository.class);
        WebhookDeliveryAttemptRepository attemptRepo = mock(WebhookDeliveryAttemptRepository.class);
        WebhookEventRepository eventRepo = mock(WebhookEventRepository.class);
        RetentionPurgeRunRepository runRepo = mock(RetentionPurgeRunRepository.class);
        StoragePort storagePort = mock(StoragePort.class);
        AuditService auditService = mock(AuditService.class);
        ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterProvider = mock(ObjectProvider.class);
        when(meterProvider.getIfAvailable()).thenReturn(new SimpleMeterRegistry());

        RetentionSweepService service = new RetentionSweepService(
                orgRepo,
                recRepo,
                transcriptRepo,
                insightRepo,
                callRepo,
                exportRepo,
                deliveryRepo,
                attemptRepo,
                eventRepo,
                runRepo,
                storagePort,
                auditService,
                meterProvider);

        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID callId = UUID.randomUUID();
        UUID recId = UUID.randomUUID();
        Instant old = Instant.now().minus(240, ChronoUnit.DAYS);

        OrganizationEntity org = new OrganizationEntity(
                orgId,
                "ORG101",
                "Retention Test Org",
                "Asia/Kolkata",
                "en-IN",
                "INR",
                LocalTime.of(9, 30),
                LocalTime.of(18, 30),
                60,
                false,
                "ACTIVE",
                old,
                old);
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        RecordingEntity expiredRec = new RecordingEntity(
                recId,
                orgId,
                callId,
                userId,
                userId,
                RecordingSourceType.USER_UPLOAD,
                null,
                true,
                "Consent snapshot",
                RecordingStatus.AVAILABLE,
                "old.mp3",
                "audio/mpeg",
                4096L,
                45,
                "0".repeat(64),
                orgId + "/recordings/old.mp3",
                null,
                null,
                RetentionState.ACTIVE,
                old,
                old);

        CallEventEntity callEvent = new CallEventEntity(
                callId,
                orgId,
                UUID.randomUUID(),
                userId,
                UUID.randomUUID(),
                CallType.OUTGOING,
                "+919876543210",
                "+919876543210",
                old,
                "+05:30",
                45,
                "SIM1",
                "ANDROID_WORKMANAGER",
                "1.0",
                old,
                old,
                old);
        callEvent.setRecordingAvailable(true);

        ExportJobEntity expiredExport = new ExportJobEntity(
                UUID.randomUUID(),
                orgId,
                userId,
                "OWNER",
                "[]",
                ExportType.CALL_HISTORY_REPORT,
                ExportFormat.CSV,
                "{}",
                ExportJobStatus.EXPIRED,
                old,
                old);
        expiredExport.setStorageObjectKey(orgId + "/exports/old.csv");

        UUID deliveryId = UUID.randomUUID();

        when(recRepo.countExpiredUnderLegalHold(eq(orgId), any(), any())).thenReturn(2L);
        when(recRepo.findExpiredEligibleForPurge(eq(orgId), any(), any())).thenReturn(List.of(expiredRec));
        when(transcriptRepo.countByOrganizationIdAndRecordingIdIn(eq(orgId), eq(List.of(recId)))).thenReturn(1L);
        when(insightRepo.countByOrganizationIdAndRecordingIdIn(eq(orgId), eq(List.of(recId)))).thenReturn(1L);
        when(recRepo.countByOrganizationIdAndCallEventIdAndStatus(orgId, callId, RecordingStatus.AVAILABLE))
                .thenReturn(0L);
        when(callRepo.findByIdAndOrganizationId(callId, orgId)).thenReturn(Optional.of(callEvent));
        when(exportRepo.findPurgeCandidates(eq(orgId), any())).thenReturn(List.of(expiredExport));
        when(deliveryRepo.findTerminalDeliveryIdsBefore(eq(orgId), anyCollection(), any()))
                .thenReturn(List.of(deliveryId));
        when(deliveryRepo.deleteByOrganizationIdAndIdIn(orgId, List.of(deliveryId))).thenReturn(1);
        when(eventRepo.deleteOrphanedBefore(eq(orgId), any())).thenReturn(1);

        RetentionSweepResult result = service.sweepOrganization(
                orgId, userId, "owner@test.local", "MANUAL", false, "127.0.0.1");

        assertThat(result.purgedRecordings()).isEqualTo(1);
        assertThat(result.purgedTranscripts()).isEqualTo(1);
        assertThat(result.purgedInsights()).isEqualTo(1);
        assertThat(result.purgedExports()).isEqualTo(1);
        assertThat(result.purgedWebhookDeliveries()).isEqualTo(1);
        assertThat(result.purgedWebhookEvents()).isEqualTo(1);
        assertThat(result.skippedLegalHoldRecordings()).isEqualTo(2);
        assertThat(result.invoicesPreservedUnderStatutoryHold()).isTrue();
        assertThat(expiredRec.getStatus()).isEqualTo(RecordingStatus.DELETED);
        assertThat(expiredRec.getRetentionState()).isEqualTo(RetentionState.PURGED);
        assertThat(callEvent.isRecordingAvailable()).isFalse();

        verify(storagePort).deleteObject(orgId + "/recordings/old.mp3");
        verify(storagePort).deleteObject(orgId + "/exports/old.csv");
        verify(insightRepo).deleteByOrganizationIdAndRecordingId(orgId, recId);
        verify(transcriptRepo).deleteByOrganizationIdAndRecordingId(orgId, recId);
        verify(attemptRepo).deleteByOrganizationIdAndDeliveryIdIn(orgId, List.of(deliveryId));
        verify(exportRepo).deleteAll(List.of(expiredExport));
    }

    @Test
    @SuppressWarnings("unchecked")
    void dryRunCountsExpiredItemsWithoutDeletingStorageOrRows() {
        OrganizationRepository orgRepo = mock(OrganizationRepository.class);
        RecordingRepository recRepo = mock(RecordingRepository.class);
        TranscriptRepository transcriptRepo = mock(TranscriptRepository.class);
        CallAiInsightRepository insightRepo = mock(CallAiInsightRepository.class);
        CallEventRepository callRepo = mock(CallEventRepository.class);
        ExportJobRepository exportRepo = mock(ExportJobRepository.class);
        WebhookDeliveryRepository deliveryRepo = mock(WebhookDeliveryRepository.class);
        WebhookDeliveryAttemptRepository attemptRepo = mock(WebhookDeliveryAttemptRepository.class);
        WebhookEventRepository eventRepo = mock(WebhookEventRepository.class);
        RetentionPurgeRunRepository runRepo = mock(RetentionPurgeRunRepository.class);
        StoragePort storagePort = mock(StoragePort.class);
        AuditService auditService = mock(AuditService.class);
        ObjectProvider<io.micrometer.core.instrument.MeterRegistry> meterProvider = mock(ObjectProvider.class);

        RetentionSweepService service = new RetentionSweepService(
                orgRepo,
                recRepo,
                transcriptRepo,
                insightRepo,
                callRepo,
                exportRepo,
                deliveryRepo,
                attemptRepo,
                eventRepo,
                runRepo,
                storagePort,
                auditService,
                meterProvider);

        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant old = Instant.now().minus(200, ChronoUnit.DAYS);
        OrganizationEntity org = new OrganizationEntity(
                orgId,
                "ORG102",
                "Dry Run Org",
                "Asia/Kolkata",
                "en-IN",
                "INR",
                LocalTime.of(9, 30),
                LocalTime.of(18, 30),
                60,
                false,
                "ACTIVE",
                old,
                old);
        when(orgRepo.findById(orgId)).thenReturn(Optional.of(org));

        RecordingEntity rec = new RecordingEntity(
                UUID.randomUUID(),
                orgId,
                null,
                userId,
                userId,
                RecordingSourceType.USER_UPLOAD,
                null,
                true,
                "Consent",
                RecordingStatus.AVAILABLE,
                "dry.mp3",
                "audio/mpeg",
                2048L,
                20,
                "1".repeat(64),
                orgId + "/recordings/dry.mp3",
                null,
                null,
                RetentionState.ACTIVE,
                old,
                old);

        when(recRepo.countExpiredUnderLegalHold(eq(orgId), any(), any())).thenReturn(1L);
        when(recRepo.findExpiredEligibleForPurge(eq(orgId), any(), any())).thenReturn(List.of(rec));
        when(transcriptRepo.countByOrganizationIdAndRecordingIdIn(eq(orgId), anyCollection())).thenReturn(1L);
        when(insightRepo.countByOrganizationIdAndRecordingIdIn(eq(orgId), anyCollection())).thenReturn(0L);
        when(exportRepo.findPurgeCandidates(eq(orgId), any())).thenReturn(List.of());
        when(deliveryRepo.findTerminalDeliveryIdsBefore(eq(orgId), anyCollection(), any())).thenReturn(List.of());

        RetentionSweepResult result = service.sweepOrganization(
                orgId, userId, "owner@test.local", "DRY_RUN", true, "127.0.0.1");

        assertThat(result.dryRun()).isTrue();
        assertThat(result.triggerMode()).isEqualTo("DRY_RUN");
        assertThat(result.purgedRecordings()).isEqualTo(1);
        assertThat(result.purgedTranscripts()).isEqualTo(1);
        assertThat(result.skippedLegalHoldRecordings()).isEqualTo(1);
        verify(storagePort, never()).deleteObject(any());
        verify(recRepo, never()).save(any());
        verify(insightRepo, never()).deleteByOrganizationIdAndRecordingId(any(), any());
    }
}
