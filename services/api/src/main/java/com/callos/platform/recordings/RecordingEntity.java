package com.callos.platform.recordings;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "recordings")
public class RecordingEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "call_event_id")
    private UUID callEventId;

    @Column(name = "owner_user_id", nullable = false)
    private UUID ownerUserId;

    @Column(name = "uploaded_by_user_id", nullable = false)
    private UUID uploadedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    private RecordingSourceType sourceType;

    @Column(name = "source_device_id")
    private UUID sourceDeviceId;

    @Column(name = "consent_attested", nullable = false)
    private boolean consentAttested;

    @Column(name = "consent_notice_snapshot", nullable = false, length = 500)
    private String consentNoticeSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private RecordingStatus status;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, length = 120)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "checksum_sha256", nullable = false, length = 64)
    private String checksumSha256;

    @Column(name = "storage_object_key", nullable = false, length = 255)
    private String storageObjectKey;

    @Column(name = "upload_token_hash", length = 64)
    private String uploadTokenHash;

    @Column(name = "upload_token_expires_at")
    private Instant uploadTokenExpiresAt;

    @Column(name = "playback_token_hash", length = 64)
    private String playbackTokenHash;

    @Column(name = "playback_token_expires_at")
    private Instant playbackTokenExpiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "retention_state", nullable = false, length = 32)
    private RetentionState retentionState;

    @Column(name = "retain_until")
    private Instant retainUntil;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "deleted_by_user_id")
    private UUID deletedByUserId;

    @Column(name = "deletion_reason", length = 255)
    private String deletionReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected RecordingEntity() {}

    public RecordingEntity(
            UUID id,
            UUID organizationId,
            UUID callEventId,
            UUID ownerUserId,
            UUID uploadedByUserId,
            RecordingSourceType sourceType,
            UUID sourceDeviceId,
            boolean consentAttested,
            String consentNoticeSnapshot,
            RecordingStatus status,
            String originalFilename,
            String contentType,
            long sizeBytes,
            Integer durationSeconds,
            String checksumSha256,
            String storageObjectKey,
            String uploadTokenHash,
            Instant uploadTokenExpiresAt,
            RetentionState retentionState,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.callEventId = callEventId;
        this.ownerUserId = ownerUserId;
        this.uploadedByUserId = uploadedByUserId;
        this.sourceType = sourceType;
        this.sourceDeviceId = sourceDeviceId;
        this.consentAttested = consentAttested;
        this.consentNoticeSnapshot = consentNoticeSnapshot;
        this.status = status;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.durationSeconds = durationSeconds;
        this.checksumSha256 = checksumSha256;
        this.storageObjectKey = storageObjectKey;
        this.uploadTokenHash = uploadTokenHash;
        this.uploadTokenExpiresAt = uploadTokenExpiresAt;
        this.retentionState = retentionState;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getCallEventId() {
        return callEventId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public UUID getUploadedByUserId() {
        return uploadedByUserId;
    }

    public RecordingSourceType getSourceType() {
        return sourceType;
    }

    public UUID getSourceDeviceId() {
        return sourceDeviceId;
    }

    public boolean isConsentAttested() {
        return consentAttested;
    }

    public String getConsentNoticeSnapshot() {
        return consentNoticeSnapshot;
    }

    public RecordingStatus getStatus() {
        return status;
    }

    public void setStatus(RecordingStatus status) {
        this.status = status;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public String getChecksumSha256() {
        return checksumSha256;
    }

    public String getStorageObjectKey() {
        return storageObjectKey;
    }

    public String getUploadTokenHash() {
        return uploadTokenHash;
    }

    public void setUploadTokenHash(String uploadTokenHash) {
        this.uploadTokenHash = uploadTokenHash;
    }

    public Instant getUploadTokenExpiresAt() {
        return uploadTokenExpiresAt;
    }

    public void setUploadTokenExpiresAt(Instant uploadTokenExpiresAt) {
        this.uploadTokenExpiresAt = uploadTokenExpiresAt;
    }

    public String getPlaybackTokenHash() {
        return playbackTokenHash;
    }

    public void setPlaybackTokenHash(String playbackTokenHash) {
        this.playbackTokenHash = playbackTokenHash;
    }

    public Instant getPlaybackTokenExpiresAt() {
        return playbackTokenExpiresAt;
    }

    public void setPlaybackTokenExpiresAt(Instant playbackTokenExpiresAt) {
        this.playbackTokenExpiresAt = playbackTokenExpiresAt;
    }

    public RetentionState getRetentionState() {
        return retentionState;
    }

    public void setRetentionState(RetentionState retentionState) {
        this.retentionState = retentionState;
    }

    public Instant getRetainUntil() {
        return retainUntil;
    }

    public void setRetainUntil(Instant retainUntil) {
        this.retainUntil = retainUntil;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }

    public UUID getDeletedByUserId() {
        return deletedByUserId;
    }

    public void setDeletedByUserId(UUID deletedByUserId) {
        this.deletedByUserId = deletedByUserId;
    }

    public String getDeletionReason() {
        return deletionReason;
    }

    public void setDeletionReason(String deletionReason) {
        this.deletionReason = deletionReason;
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
