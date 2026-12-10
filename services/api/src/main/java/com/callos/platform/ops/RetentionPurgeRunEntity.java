package com.callos.platform.ops;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "retention_purge_runs")
public class RetentionPurgeRunEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "trigger_mode", nullable = false, length = 24)
    private String triggerMode;

    @Column(name = "actor_user_id")
    private UUID actorUserId;

    @Column(name = "purged_recordings", nullable = false)
    private int purgedRecordings;

    @Column(name = "purged_transcripts", nullable = false)
    private int purgedTranscripts;

    @Column(name = "purged_insights", nullable = false)
    private int purgedInsights;

    @Column(name = "purged_exports", nullable = false)
    private int purgedExports;

    @Column(name = "purged_webhook_deliveries", nullable = false)
    private int purgedWebhookDeliveries;

    @Column(name = "purged_webhook_events", nullable = false)
    private int purgedWebhookEvents;

    @Column(name = "skipped_legal_hold_recordings", nullable = false)
    private int skippedLegalHoldRecordings;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;

    protected RetentionPurgeRunEntity() {}

    public RetentionPurgeRunEntity(
            UUID id,
            UUID organizationId,
            String triggerMode,
            UUID actorUserId,
            int purgedRecordings,
            int purgedTranscripts,
            int purgedInsights,
            int purgedExports,
            int purgedWebhookDeliveries,
            int purgedWebhookEvents,
            int skippedLegalHoldRecordings,
            long durationMs,
            Instant executedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.triggerMode = triggerMode;
        this.actorUserId = actorUserId;
        this.purgedRecordings = purgedRecordings;
        this.purgedTranscripts = purgedTranscripts;
        this.purgedInsights = purgedInsights;
        this.purgedExports = purgedExports;
        this.purgedWebhookDeliveries = purgedWebhookDeliveries;
        this.purgedWebhookEvents = purgedWebhookEvents;
        this.skippedLegalHoldRecordings = skippedLegalHoldRecordings;
        this.durationMs = durationMs;
        this.executedAt = executedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getTriggerMode() {
        return triggerMode;
    }

    public UUID getActorUserId() {
        return actorUserId;
    }

    public int getPurgedRecordings() {
        return purgedRecordings;
    }

    public int getPurgedTranscripts() {
        return purgedTranscripts;
    }

    public int getPurgedInsights() {
        return purgedInsights;
    }

    public int getPurgedExports() {
        return purgedExports;
    }

    public int getPurgedWebhookDeliveries() {
        return purgedWebhookDeliveries;
    }

    public int getPurgedWebhookEvents() {
        return purgedWebhookEvents;
    }

    public int getSkippedLegalHoldRecordings() {
        return skippedLegalHoldRecordings;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public Instant getExecutedAt() {
        return executedAt;
    }
}
