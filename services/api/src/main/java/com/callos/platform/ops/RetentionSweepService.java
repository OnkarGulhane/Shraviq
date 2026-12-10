package com.callos.platform.ops;

import com.callos.platform.ai.CallAiInsightRepository;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.exports.ExportJobEntity;
import com.callos.platform.exports.ExportJobRepository;
import com.callos.platform.exports.ExportJobStatus;
import com.callos.platform.integrations.WebhookDeliveryAttemptRepository;
import com.callos.platform.integrations.WebhookDeliveryRepository;
import com.callos.platform.integrations.WebhookDeliveryStatus;
import com.callos.platform.integrations.WebhookEventRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingEntity;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Executes organization-scoped retention & purge workflows across private storage,
 * recordings/transcripts/AI insights, async exports, and old webhook deliveries
 * while strictly preserving {@code LEGAL_HOLD} recordings and statutory GST invoices
 * ({@code TBD-017}, {@code DATA-009}).
 */
@Service
public class RetentionSweepService {

    private static final Logger log = LoggerFactory.getLogger(RetentionSweepService.class);

    private static final List<WebhookDeliveryStatus> TERMINAL_WEBHOOK_STATUSES = List.of(
            WebhookDeliveryStatus.DELIVERED,
            WebhookDeliveryStatus.FAILED,
            WebhookDeliveryStatus.DEAD_LETTER);

    private final OrganizationRepository organizationRepository;
    private final RecordingRepository recordingRepository;
    private final TranscriptRepository transcriptRepository;
    private final CallAiInsightRepository callAiInsightRepository;
    private final CallEventRepository callEventRepository;
    private final ExportJobRepository exportJobRepository;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final WebhookDeliveryAttemptRepository webhookDeliveryAttemptRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final RetentionPurgeRunRepository retentionPurgeRunRepository;
    private final StoragePort storagePort;
    private final AuditService auditService;
    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    public RetentionSweepService(
            OrganizationRepository organizationRepository,
            RecordingRepository recordingRepository,
            TranscriptRepository transcriptRepository,
            CallAiInsightRepository callAiInsightRepository,
            CallEventRepository callEventRepository,
            ExportJobRepository exportJobRepository,
            WebhookDeliveryRepository webhookDeliveryRepository,
            WebhookDeliveryAttemptRepository webhookDeliveryAttemptRepository,
            WebhookEventRepository webhookEventRepository,
            RetentionPurgeRunRepository retentionPurgeRunRepository,
            StoragePort storagePort,
            AuditService auditService,
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.organizationRepository = organizationRepository;
        this.recordingRepository = recordingRepository;
        this.transcriptRepository = transcriptRepository;
        this.callAiInsightRepository = callAiInsightRepository;
        this.callEventRepository = callEventRepository;
        this.exportJobRepository = exportJobRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.webhookDeliveryAttemptRepository = webhookDeliveryAttemptRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.retentionPurgeRunRepository = retentionPurgeRunRepository;
        this.storagePort = storagePort;
        this.auditService = auditService;
        this.meterRegistryProvider = meterRegistryProvider;
    }

    @Transactional
    public RetentionSweepResult sweepOrganization(
            UUID organizationId,
            UUID actorUserId,
            String actorEmail,
            String triggerMode,
            boolean dryRun,
            String ipAddress) {
        long startNanos = System.nanoTime();
        Instant now = Instant.now();
        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));

        Instant recordingCutoff = now.minus(Duration.ofDays(Math.max(1, org.getRecordingRetentionDays())));
        Instant exportCutoff = now.minus(Duration.ofDays(Math.max(1, org.getExportRetentionDays())));
        Instant webhookCutoff = now.minus(Duration.ofDays(Math.max(1, org.getWebhookRetentionDays())));

        RecordingPurgeStats recStats = processExpiredRecordings(org.getId(), now, recordingCutoff, dryRun);
        int purgedExports = processExpiredExports(org.getId(), exportCutoff, dryRun);
        WebhookPurgeStats webhookStats = processExpiredWebhooks(org.getId(), webhookCutoff, dryRun);

        long durationMs = Math.max(0L, Duration.ofNanos(System.nanoTime() - startNanos).toMillis());
        String mode = dryRun ? "DRY_RUN" : ((triggerMode == null || triggerMode.isBlank()) ? "MANUAL" : triggerMode);

        RetentionPurgeRunEntity run = new RetentionPurgeRunEntity(
                UUID.randomUUID(),
                org.getId(),
                mode,
                actorUserId,
                recStats.purgedRecordings(),
                recStats.purgedTranscripts(),
                recStats.purgedInsights(),
                purgedExports,
                webhookStats.purgedDeliveries(),
                webhookStats.purgedEvents(),
                recStats.skippedLegalHold(),
                durationMs,
                now);
        retentionPurgeRunRepository.save(run);

        if (!dryRun) {
            recordPurgeMetric("recordings", recStats.purgedRecordings());
            recordPurgeMetric("exports", purgedExports);
            recordPurgeMetric("webhooks", webhookStats.purgedDeliveries());
        }

        if (actorUserId != null) {
            auditService.record(
                    org.getId(),
                    actorUserId,
                    actorEmail == null ? "system@callos.local" : actorEmail,
                    dryRun ? "RETENTION_SWEEP_DRY_RUN" : "RETENTION_SWEEP_EXECUTED",
                    "Organization",
                    org.getId().toString(),
                    Map.of(
                            "triggerMode", mode,
                            "purgedRecordings", recStats.purgedRecordings(),
                            "purgedExports", purgedExports,
                            "purgedWebhookDeliveries", webhookStats.purgedDeliveries(),
                            "skippedLegalHoldRecordings", recStats.skippedLegalHold()),
                    ipAddress);
        }

        log.info(
                "Retention sweep finished orgId={} mode={} purgedRec={} purgedExports={} purgedWebhooks={} skippedHold={} durationMs={}",
                org.getId(),
                mode,
                recStats.purgedRecordings(),
                purgedExports,
                webhookStats.purgedDeliveries(),
                recStats.skippedLegalHold(),
                durationMs);

        return new RetentionSweepResult(
                run.getId(),
                org.getId(),
                mode,
                dryRun,
                recStats.purgedRecordings(),
                recStats.purgedTranscripts(),
                recStats.purgedInsights(),
                purgedExports,
                webhookStats.purgedDeliveries(),
                webhookStats.purgedEvents(),
                recStats.skippedLegalHold(),
                true,
                durationMs,
                now);
    }

    private RecordingPurgeStats processExpiredRecordings(
            UUID orgId, Instant now, Instant recordingCutoff, boolean dryRun) {
        int skippedLegalHold = (int) recordingRepository.countExpiredUnderLegalHold(orgId, now, recordingCutoff);
        List<RecordingEntity> expired = recordingRepository.findExpiredEligibleForPurge(orgId, now, recordingCutoff);
        if (expired.isEmpty()) {
            return new RecordingPurgeStats(0, 0, 0, skippedLegalHold);
        }

        List<UUID> recIds = expired.stream().map(RecordingEntity::getId).toList();
        int transcriptCount = (int) transcriptRepository.countByOrganizationIdAndRecordingIdIn(orgId, recIds);
        int insightCount = (int) callAiInsightRepository.countByOrganizationIdAndRecordingIdIn(orgId, recIds);

        if (dryRun) {
            return new RecordingPurgeStats(expired.size(), transcriptCount, insightCount, skippedLegalHold);
        }

        int purgedRecordings = 0;
        for (RecordingEntity rec : expired) {
            try {
                storagePort.deleteObject(rec.getStorageObjectKey());
            } catch (RuntimeException ex) {
                log.warn(
                        "Retention purge skipped recording due to storage error orgId={} recordingId={} error={}",
                        orgId,
                        rec.getId(),
                        ex.getClass().getSimpleName());
                continue;
            }
            callAiInsightRepository.deleteByOrganizationIdAndRecordingId(orgId, rec.getId());
            transcriptRepository.deleteByOrganizationIdAndRecordingId(orgId, rec.getId());

            rec.setStatus(RecordingStatus.DELETED);
            rec.setRetentionState(RetentionState.PURGED);
            rec.setUploadTokenHash(null);
            rec.setPlaybackTokenHash(null);
            rec.setDeletedAt(now);
            rec.setDeletionReason("Automated retention policy sweep");
            rec.setUpdatedAt(now);
            recordingRepository.save(rec);

            if (rec.getCallEventId() != null) {
                long remaining = recordingRepository.countByOrganizationIdAndCallEventIdAndStatus(
                        orgId, rec.getCallEventId(), RecordingStatus.AVAILABLE);
                if (remaining == 0) {
                    callEventRepository.findByIdAndOrganizationId(rec.getCallEventId(), orgId)
                            .ifPresent(call -> {
                                call.setRecordingAvailable(false);
                                call.setUpdatedAt(now);
                                callEventRepository.save(call);
                            });
                }
            }
            purgedRecordings++;
        }

        return new RecordingPurgeStats(purgedRecordings, transcriptCount, insightCount, skippedLegalHold);
    }

    private int processExpiredExports(UUID orgId, Instant exportCutoff, boolean dryRun) {
        List<ExportJobEntity> candidates = exportJobRepository.findPurgeCandidates(orgId, exportCutoff);
        if (candidates.isEmpty() || dryRun) {
            return candidates.size();
        }
        for (ExportJobEntity job : candidates) {
            if (job.getStorageObjectKey() != null && !job.getStorageObjectKey().isBlank()) {
                try {
                    storagePort.deleteObject(job.getStorageObjectKey());
                } catch (RuntimeException ex) {
                    log.warn(
                            "Best-effort export artifact deletion failed during retention sweep jobId={} error={}",
                            job.getId(),
                            ex.getClass().getSimpleName());
                }
            }
            job.setStatus(ExportJobStatus.EXPIRED);
            job.setDownloadTokenHash(null);
        }
        exportJobRepository.deleteAll(candidates);
        return candidates.size();
    }

    private WebhookPurgeStats processExpiredWebhooks(UUID orgId, Instant webhookCutoff, boolean dryRun) {
        List<UUID> deliveryIds = webhookDeliveryRepository.findTerminalDeliveryIdsBefore(
                orgId, TERMINAL_WEBHOOK_STATUSES, webhookCutoff);
        if (deliveryIds.isEmpty()) {
            return new WebhookPurgeStats(0, 0);
        }
        if (dryRun) {
            return new WebhookPurgeStats(deliveryIds.size(), 0);
        }
        webhookDeliveryRepository.clearReplayReferences(orgId, deliveryIds);
        webhookDeliveryAttemptRepository.deleteByOrganizationIdAndDeliveryIdIn(orgId, deliveryIds);
        int deletedDeliveries = webhookDeliveryRepository.deleteByOrganizationIdAndIdIn(orgId, deliveryIds);
        int deletedEvents = webhookEventRepository.deleteOrphanedBefore(orgId, webhookCutoff);
        return new WebhookPurgeStats(deletedDeliveries, deletedEvents);
    }

    private void recordPurgeMetric(String category, int count) {
        if (count <= 0) {
            return;
        }
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry != null) {
            registry.counter("callos.retention.purged.total", "category", category).increment(count);
        }
    }

    private record RecordingPurgeStats(
            int purgedRecordings, int purgedTranscripts, int purgedInsights, int skippedLegalHold) {}

    private record WebhookPurgeStats(int purgedDeliveries, int purgedEvents) {}

    public record RetentionSweepResult(
            UUID runId,
            UUID organizationId,
            String triggerMode,
            boolean dryRun,
            int purgedRecordings,
            int purgedTranscripts,
            int purgedInsights,
            int purgedExports,
            int purgedWebhookDeliveries,
            int purgedWebhookEvents,
            int skippedLegalHoldRecordings,
            boolean invoicesPreservedUnderStatutoryHold,
            long durationMs,
            Instant executedAt) {}
}
