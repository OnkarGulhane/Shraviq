package com.callos.platform.device;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "devices")
public class DeviceEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "app_device_id", nullable = false, length = 128)
    private String appDeviceId;

    @Column(name = "model", nullable = false, length = 120)
    private String model;

    @Column(name = "os_version", nullable = false, length = 64)
    private String osVersion;

    @Column(name = "app_version", nullable = false, length = 64)
    private String appVersion;

    @Column(name = "recording_capable", nullable = false)
    private boolean recordingCapable;

    @Column(name = "capability_notes")
    private String capabilityNotes;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "last_sync_error_category", length = 64)
    private String lastSyncErrorCategory;

    @Column(name = "last_sync_error_message")
    private String lastSyncErrorMessage;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by_user_id")
    private UUID revokedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected DeviceEntity() {}

    public DeviceEntity(
            UUID id,
            UUID organizationId,
            UUID userId,
            String appDeviceId,
            String model,
            String osVersion,
            String appVersion,
            boolean recordingCapable,
            String capabilityNotes,
            String status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.userId = userId;
        this.appDeviceId = appDeviceId;
        this.model = model;
        this.osVersion = osVersion;
        this.appVersion = appVersion;
        this.recordingCapable = recordingCapable;
        this.capabilityNotes = capabilityNotes;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getAppDeviceId() {
        return appDeviceId;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getOsVersion() {
        return osVersion;
    }

    public void setOsVersion(String osVersion) {
        this.osVersion = osVersion;
    }

    public String getAppVersion() {
        return appVersion;
    }

    public void setAppVersion(String appVersion) {
        this.appVersion = appVersion;
    }

    public boolean isRecordingCapable() {
        return recordingCapable;
    }

    public void setRecordingCapable(boolean recordingCapable) {
        this.recordingCapable = recordingCapable;
    }

    public String getCapabilityNotes() {
        return capabilityNotes;
    }

    public void setCapabilityNotes(String capabilityNotes) {
        this.capabilityNotes = capabilityNotes;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public boolean isRevoked() {
        return "REVOKED".equals(status);
    }

    public Instant getLastSeenAt() {
        return lastSeenAt;
    }

    public void setLastSeenAt(Instant lastSeenAt) {
        this.lastSeenAt = lastSeenAt;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public void setLastSyncAt(Instant lastSyncAt) {
        this.lastSyncAt = lastSyncAt;
    }

    public String getLastSyncErrorCategory() {
        return lastSyncErrorCategory;
    }

    public void setLastSyncErrorCategory(String lastSyncErrorCategory) {
        this.lastSyncErrorCategory = lastSyncErrorCategory;
    }

    public String getLastSyncErrorMessage() {
        return lastSyncErrorMessage;
    }

    public void setLastSyncErrorMessage(String lastSyncErrorMessage) {
        this.lastSyncErrorMessage = lastSyncErrorMessage;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public UUID getRevokedByUserId() {
        return revokedByUserId;
    }

    public void setRevokedByUserId(UUID revokedByUserId) {
        this.revokedByUserId = revokedByUserId;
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
