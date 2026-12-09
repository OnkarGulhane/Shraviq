package com.callos.platform.calls;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * Audited amendment record for device-originated call events (CALL-017).
 * Raw device facts in {@link CallEventEntity} are preserved and never silently overwritten.
 */
@Entity
@Table(name = "call_event_amendments")
public class CallEventAmendmentEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "call_event_id", nullable = false)
    private UUID callEventId;

    @Column(name = "field_name", nullable = false, length = 64)
    private String fieldName;

    @Column(name = "previous_value", length = 255)
    private String previousValue;

    @Column(name = "amended_value", nullable = false, length = 255)
    private String amendedValue;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "amended_by_user_id", nullable = false)
    private UUID amendedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CallEventAmendmentEntity() {}

    public CallEventAmendmentEntity(
            UUID id,
            UUID organizationId,
            UUID callEventId,
            String fieldName,
            String previousValue,
            String amendedValue,
            String reason,
            UUID amendedByUserId,
            Instant createdAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.callEventId = callEventId;
        this.fieldName = fieldName;
        this.previousValue = previousValue;
        this.amendedValue = amendedValue;
        this.reason = reason;
        this.amendedByUserId = amendedByUserId;
        this.createdAt = createdAt;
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

    public String getFieldName() {
        return fieldName;
    }

    public String getPreviousValue() {
        return previousValue;
    }

    public String getAmendedValue() {
        return amendedValue;
    }

    public String getReason() {
        return reason;
    }

    public UUID getAmendedByUserId() {
        return amendedByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
