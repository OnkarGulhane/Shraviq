package com.callos.platform.calls;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "call_events")
public class CallEventEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "device_id", nullable = false)
    private UUID deviceId;

    @Column(name = "employee_user_id", nullable = false)
    private UUID employeeUserId;

    @Column(name = "client_event_uuid", nullable = false)
    private UUID clientEventUuid;

    @Enumerated(EnumType.STRING)
    @Column(name = "call_type", nullable = false, length = 32)
    private CallType callType;

    @Column(name = "phone_original", nullable = false, length = 64)
    private String phoneOriginal;

    @Column(name = "phone_normalized", length = 32)
    private String phoneNormalized;

    @Column(name = "event_timestamp", nullable = false)
    private Instant eventTimestamp;

    @Column(name = "device_timezone_offset", length = 16)
    private String deviceTimezoneOffset;

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "sim_source", length = 64)
    private String simSource;

    @Column(name = "sync_source", nullable = false, length = 32)
    private String syncSource;

    @Column(name = "schema_version", nullable = false, length = 16)
    private String schemaVersion;

    @Column(name = "contact_id")
    private UUID contactId;

    @Column(name = "contact_name_snapshot", length = 160)
    private String contactNameSnapshot;

    @Column(name = "lead_status", length = 64)
    private String leadStatus;

    @Column(name = "deal_status", length = 64)
    private String dealStatus;

    @Column(name = "notes_preview", length = 500)
    private String notesPreview;

    @Column(name = "next_follow_up_at")
    private Instant nextFollowUpAt;

    @Column(name = "recording_available", nullable = false)
    private boolean recordingAvailable;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CallEventEntity() {}

    public CallEventEntity(
            UUID id,
            UUID organizationId,
            UUID deviceId,
            UUID employeeUserId,
            UUID clientEventUuid,
            CallType callType,
            String phoneOriginal,
            String phoneNormalized,
            Instant eventTimestamp,
            String deviceTimezoneOffset,
            Integer durationSeconds,
            String simSource,
            String syncSource,
            String schemaVersion,
            Instant ingestedAt,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.deviceId = deviceId;
        this.employeeUserId = employeeUserId;
        this.clientEventUuid = clientEventUuid;
        this.callType = callType;
        this.phoneOriginal = phoneOriginal;
        this.phoneNormalized = phoneNormalized;
        this.eventTimestamp = eventTimestamp;
        this.deviceTimezoneOffset = deviceTimezoneOffset;
        this.durationSeconds = durationSeconds;
        this.simSource = simSource;
        this.syncSource = syncSource;
        this.schemaVersion = schemaVersion;
        this.recordingAvailable = false;
        this.ingestedAt = ingestedAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getDeviceId() {
        return deviceId;
    }

    public UUID getEmployeeUserId() {
        return employeeUserId;
    }

    public UUID getClientEventUuid() {
        return clientEventUuid;
    }

    public CallType getCallType() {
        return callType;
    }

    public String getPhoneOriginal() {
        return phoneOriginal;
    }

    public String getPhoneNormalized() {
        return phoneNormalized;
    }

    public Instant getEventTimestamp() {
        return eventTimestamp;
    }

    public String getDeviceTimezoneOffset() {
        return deviceTimezoneOffset;
    }

    public Integer getDurationSeconds() {
        return durationSeconds;
    }

    public String getSimSource() {
        return simSource;
    }

    public String getSyncSource() {
        return syncSource;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public UUID getContactId() {
        return contactId;
    }

    public String getContactNameSnapshot() {
        return contactNameSnapshot;
    }

    public String getLeadStatus() {
        return leadStatus;
    }

    public String getDealStatus() {
        return dealStatus;
    }

    public String getNotesPreview() {
        return notesPreview;
    }

    public Instant getNextFollowUpAt() {
        return nextFollowUpAt;
    }

    public void setContactId(UUID contactId) {
        this.contactId = contactId;
    }

    public void setContactNameSnapshot(String contactNameSnapshot) {
        this.contactNameSnapshot = contactNameSnapshot;
    }

    public void setLeadStatus(String leadStatus) {
        this.leadStatus = leadStatus;
    }

    public void setDealStatus(String dealStatus) {
        this.dealStatus = dealStatus;
    }

    public void setNotesPreview(String notesPreview) {
        this.notesPreview = notesPreview;
    }

    public void setNextFollowUpAt(Instant nextFollowUpAt) {
        this.nextFollowUpAt = nextFollowUpAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isRecordingAvailable() {
        return recordingAvailable;
    }

    public void setRecordingAvailable(boolean recordingAvailable) {
        this.recordingAvailable = recordingAvailable;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
