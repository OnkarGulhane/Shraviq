package com.callos.platform.reports;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "excluded_phone_numbers")
public class ExcludedPhoneNumberEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "phone_original", nullable = false, length = 64)
    private String phoneOriginal;

    @Column(name = "phone_normalized", length = 32)
    private String phoneNormalized;

    @Column(length = 255)
    private String reason;

    @Column(name = "created_by_user_id", nullable = false)
    private UUID createdByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ExcludedPhoneNumberEntity() {}

    public ExcludedPhoneNumberEntity(
            UUID id,
            UUID organizationId,
            String phoneOriginal,
            String phoneNormalized,
            String reason,
            UUID createdByUserId,
            Instant createdAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.phoneOriginal = phoneOriginal;
        this.phoneNormalized = phoneNormalized;
        this.reason = reason;
        this.createdByUserId = createdByUserId;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getPhoneOriginal() {
        return phoneOriginal;
    }

    public String getPhoneNormalized() {
        return phoneNormalized;
    }

    public String getReason() {
        return reason;
    }

    public UUID getCreatedByUserId() {
        return createdByUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
