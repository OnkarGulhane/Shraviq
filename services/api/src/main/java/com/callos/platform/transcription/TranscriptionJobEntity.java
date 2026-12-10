package com.callos.platform.transcription;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transcription_jobs")
public class TranscriptionJobEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "recording_id", nullable = false)
    private UUID recordingId;

    @Column(name = "requested_by_user_id", nullable = false)
    private UUID requestedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TranscriptionJobStatus status;

    @Column(name = "language_code", nullable = false, length = 16)
    private String languageCode;

    @Column(name = "provider", nullable = false, length = 40)
    private String provider;

    @Column(name = "model_version", length = 64)
    private String modelVersion;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    @Column(name = "reprocess_of_job_id")
    private UUID reprocessOfJobId;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    @Column(name = "failure_message", length = 255)
    private String failureMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TranscriptionJobEntity() {}

    public TranscriptionJobEntity(
            UUID id,
            UUID organizationId,
            UUID recordingId,
            UUID requestedByUserId,
            TranscriptionJobStatus status,
            String languageCode,
            String provider,
            int maxAttempts,
            UUID reprocessOfJobId,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.recordingId = recordingId;
        this.requestedByUserId = requestedByUserId;
        this.status = status;
        this.languageCode = languageCode;
        this.provider = provider;
        this.attemptCount = 0;
        this.maxAttempts = maxAttempts;
        this.reprocessOfJobId = reprocessOfJobId;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getRecordingId() {
        return recordingId;
    }

    public UUID getRequestedByUserId() {
        return requestedByUserId;
    }

    public TranscriptionJobStatus getStatus() {
        return status;
    }

    public void setStatus(TranscriptionJobStatus status) {
        this.status = status;
    }

    public String getLanguageCode() {
        return languageCode;
    }

    public String getProvider() {
        return provider;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public void setModelVersion(String modelVersion) {
        this.modelVersion = modelVersion;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public UUID getReprocessOfJobId() {
        return reprocessOfJobId;
    }

    public String getFailureCategory() {
        return failureCategory;
    }

    public void setFailureCategory(String failureCategory) {
        this.failureCategory = failureCategory;
    }

    public String getFailureMessage() {
        return failureMessage;
    }

    public void setFailureMessage(String failureMessage) {
        this.failureMessage = failureMessage;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
