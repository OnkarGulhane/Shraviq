package com.callos.platform.ops;

import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.config.OpsProperties;
import com.callos.platform.config.RateLimitProperties;
import com.callos.platform.config.StorageProperties;
import com.callos.platform.exports.ExportJobRepository;
import com.callos.platform.exports.ExportJobStatus;
import com.callos.platform.integrations.WebhookDeliveryRepository;
import com.callos.platform.integrations.WebhookDeliveryStatus;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.organization.OrganizationRepository;
import com.callos.platform.recordings.RecordingRepository;
import com.callos.platform.recordings.RecordingStatus;
import com.callos.platform.recordings.RetentionState;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.AuthorizationService;
import com.callos.platform.transcription.TranscriptionJobRepository;
import com.callos.platform.transcription.TranscriptionJobStatus;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides Owner/Admin operational diagnostics, SLA/RPO/RTO posture, queue backlogs,
 * and configurable organization retention controls (TBD-017..019, NFR-OBS-*).
 */
@Service
public class OpsDiagnosticsService {

    public static final int STATUTORY_INVOICE_RETENTION_DAYS = 2920; // 8 years under Indian GST rules

    private final AuthorizationService authorizationService;
    private final OrganizationRepository organizationRepository;
    private final ExportJobRepository exportJobRepository;
    private final TranscriptionJobRepository transcriptionJobRepository;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final RecordingRepository recordingRepository;
    private final RetentionPurgeRunRepository retentionPurgeRunRepository;
    private final AuditService auditService;
    private final DataSource dataSource;
    private final OpsProperties opsProperties;
    private final StorageProperties storageProperties;
    private final RateLimitProperties rateLimitProperties;

    public OpsDiagnosticsService(
            AuthorizationService authorizationService,
            OrganizationRepository organizationRepository,
            ExportJobRepository exportJobRepository,
            TranscriptionJobRepository transcriptionJobRepository,
            WebhookDeliveryRepository webhookDeliveryRepository,
            RecordingRepository recordingRepository,
            RetentionPurgeRunRepository retentionPurgeRunRepository,
            AuditService auditService,
            DataSource dataSource,
            OpsProperties opsProperties,
            StorageProperties storageProperties,
            RateLimitProperties rateLimitProperties) {
        this.authorizationService = authorizationService;
        this.organizationRepository = organizationRepository;
        this.exportJobRepository = exportJobRepository;
        this.transcriptionJobRepository = transcriptionJobRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.recordingRepository = recordingRepository;
        this.retentionPurgeRunRepository = retentionPurgeRunRepository;
        this.auditService = auditService;
        this.dataSource = dataSource;
        this.opsProperties = opsProperties;
        this.storageProperties = storageProperties;
        this.rateLimitProperties = rateLimitProperties;
    }

    @Transactional(readOnly = true)
    public OpsDiagnosticsView getDiagnostics() {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.SETTINGS_MANAGE);
        OrganizationEntity org = loadOrg(principal.activeOrganizationId());

        DbCheckResult dbCheck = probeDatabase();
        PoolStats pool = inspectPool();

        long queuedExports = exportJobRepository.countByOrganizationIdAndStatusIn(
                org.getId(), List.of(ExportJobStatus.QUEUED, ExportJobStatus.PROCESSING));
        long queuedTranscriptions = transcriptionJobRepository.countByOrganizationIdAndStatusIn(
                org.getId(),
                List.of(
                        TranscriptionJobStatus.PENDING,
                        TranscriptionJobStatus.QUEUED,
                        TranscriptionJobStatus.PROCESSING));
        long pendingWebhooks = webhookDeliveryRepository.countByOrganizationIdAndStatusIn(
                org.getId(),
                List.of(
                        WebhookDeliveryStatus.QUEUED,
                        WebhookDeliveryStatus.RETRY_SCHEDULED,
                        WebhookDeliveryStatus.SENDING));
        long deadLetterWebhooks = webhookDeliveryRepository.countByOrganizationIdAndStatusIn(
                org.getId(), List.of(WebhookDeliveryStatus.DEAD_LETTER));
        long legalHoldRecordings = recordingRepository.countByOrganizationIdAndRetentionStateAndStatusNot(
                org.getId(), RetentionState.LEGAL_HOLD, RecordingStatus.DELETED);

        List<RetentionRunView> recentRuns = retentionPurgeRunRepository
                .findTop10ByOrganizationIdOrderByExecutedAtDesc(org.getId())
                .stream()
                .map(run -> new RetentionRunView(
                        run.getId(),
                        run.getTriggerMode(),
                        run.getPurgedRecordings(),
                        run.getPurgedTranscripts(),
                        run.getPurgedInsights(),
                        run.getPurgedExports(),
                        run.getPurgedWebhookDeliveries(),
                        run.getPurgedWebhookEvents(),
                        run.getSkippedLegalHoldRecordings(),
                        run.getDurationMs(),
                        run.getExecutedAt()))
                .toList();

        return new OpsDiagnosticsView(
                dbCheck.healthy() ? "UP" : "DEGRADED",
                dbCheck.healthy(),
                dbCheck.latencyMs(),
                storageProperties.provider(),
                rateLimitProperties.provider(),
                pool,
                new SlaTargetsView(
                        opsProperties.availabilityTargetPercent(),
                        opsProperties.rpoHours(),
                        opsProperties.rtoHours(),
                        opsProperties.targetApiP95Ms(),
                        opsProperties.targetReportP95Ms()),
                new QueueStatsView(
                        queuedExports,
                        queuedTranscriptions,
                        pendingWebhooks,
                        deadLetterWebhooks,
                        legalHoldRecordings),
                toRetentionPolicyView(org),
                recentRuns,
                Instant.now());
    }

    @Transactional
    public RetentionPolicyView updateRetentionPolicy(UpdateRetentionPolicyCommand cmd, String ipAddress) {
        AuthenticatedPrincipal principal = authorizationService.requireCapability(Capability.SETTINGS_MANAGE);
        OrganizationEntity org = loadOrg(principal.activeOrganizationId());

        int calls = requireRange("callRetentionDays", cmd.callRetentionDays(), 90, 3650);
        int recordings = requireRange("recordingRetentionDays", cmd.recordingRetentionDays(), 30, 3650);
        int exports = requireRange("exportRetentionDays", cmd.exportRetentionDays(), 1, 90);
        int webhooks = requireRange("webhookRetentionDays", cmd.webhookRetentionDays(), 7, 365);
        int audits = requireRange("auditRetentionDays", cmd.auditRetentionDays(), 90, 2555);

        org.setCallRetentionDays(calls);
        org.setRecordingRetentionDays(recordings);
        org.setExportRetentionDays(exports);
        org.setWebhookRetentionDays(webhooks);
        org.setAuditRetentionDays(audits);
        org.setUpdatedAt(Instant.now());
        organizationRepository.save(org);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "RETENTION_POLICY_UPDATED",
                "Organization",
                org.getId().toString(),
                Map.of(
                        "callRetentionDays", calls,
                        "recordingRetentionDays", recordings,
                        "exportRetentionDays", exports,
                        "webhookRetentionDays", webhooks,
                        "auditRetentionDays", audits),
                ipAddress);

        return toRetentionPolicyView(org);
    }

    private OrganizationEntity loadOrg(UUID orgId) {
        return organizationRepository.findById(orgId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "ORGANIZATION_NOT_FOUND", "Organization not found"));
    }

    private static int requireRange(String field, int value, int min, int max) {
        if (value < min || value > max) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_RETENTION_WINDOW",
                    field + " must be between " + min + " and " + max + " days");
        }
        return value;
    }

    private static RetentionPolicyView toRetentionPolicyView(OrganizationEntity org) {
        return new RetentionPolicyView(
                org.getCallRetentionDays(),
                org.getRecordingRetentionDays(),
                org.getExportRetentionDays(),
                org.getWebhookRetentionDays(),
                org.getAuditRetentionDays(),
                STATUTORY_INVOICE_RETENTION_DAYS,
                true);
    }

    private DbCheckResult probeDatabase() {
        long startNanos = System.nanoTime();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT 1")) {
            statement.execute();
            long elapsedMs = Math.max(0L, Duration.ofNanos(System.nanoTime() - startNanos).toMillis());
            return new DbCheckResult(true, elapsedMs);
        } catch (SQLException ex) {
            long elapsedMs = Math.max(0L, Duration.ofNanos(System.nanoTime() - startNanos).toMillis());
            return new DbCheckResult(false, elapsedMs);
        }
    }

    private PoolStats inspectPool() {
        if (dataSource instanceof HikariDataSource hikari) {
            HikariPoolMXBean bean = hikari.getHikariPoolMXBean();
            int max = hikari.getMaximumPoolSize();
            if (bean != null) {
                return new PoolStats(
                        "HikariCP",
                        bean.getActiveConnections(),
                        bean.getIdleConnections(),
                        bean.getTotalConnections(),
                        max);
            }
            return new PoolStats("HikariCP", 0, 0, 0, max);
        }
        return new PoolStats("JDBC", 0, 0, 0, 0);
    }

    private record DbCheckResult(boolean healthy, long latencyMs) {}

    public record PoolStats(
            String provider,
            int activeConnections,
            int idleConnections,
            int totalConnections,
            int maxPoolSize) {}

    public record SlaTargetsView(
            String availabilityTargetPercent,
            int rpoHours,
            int rtoHours,
            int targetApiP95Ms,
            int targetReportP95Ms) {}

    public record QueueStatsView(
            long queuedExports,
            long queuedTranscriptions,
            long pendingWebhookDeliveries,
            long deadLetterWebhookDeliveries,
            long legalHoldRecordings) {}

    public record RetentionPolicyView(
            int callRetentionDays,
            int recordingRetentionDays,
            int exportRetentionDays,
            int webhookRetentionDays,
            int auditRetentionDays,
            int invoiceRetentionDays,
            boolean invoicesStatutoryLocked) {}

    public record RetentionRunView(
            UUID id,
            String triggerMode,
            int purgedRecordings,
            int purgedTranscripts,
            int purgedInsights,
            int purgedExports,
            int purgedWebhookDeliveries,
            int purgedWebhookEvents,
            int skippedLegalHoldRecordings,
            long durationMs,
            Instant executedAt) {}

    public record OpsDiagnosticsView(
            String serviceStatus,
            boolean databaseHealthy,
            long databaseLatencyMs,
            String storageProvider,
            String rateLimitProvider,
            PoolStats poolStats,
            SlaTargetsView slaTargets,
            QueueStatsView queueStats,
            RetentionPolicyView retentionPolicy,
            List<RetentionRunView> recentPurgeRuns,
            Instant capturedAtUtc) {}

    public record UpdateRetentionPolicyCommand(
            int callRetentionDays,
            int recordingRetentionDays,
            int exportRetentionDays,
            int webhookRetentionDays,
            int auditRetentionDays) {}
}
