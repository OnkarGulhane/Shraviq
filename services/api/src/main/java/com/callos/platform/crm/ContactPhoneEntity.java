package com.callos.platform.crm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contact_phones")
public class ContactPhoneEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "contact_id", nullable = false)
    private UUID contactId;

    @Column(nullable = false, length = 40)
    private String label;

    @Column(name = "phone_original", nullable = false, length = 64)
    private String phoneOriginal;

    @Column(name = "phone_normalized", length = 32)
    private String phoneNormalized;

    @Column(name = "is_primary", nullable = false)
    private boolean isPrimary;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ContactPhoneEntity() {}

    public ContactPhoneEntity(
            UUID id,
            UUID organizationId,
            UUID contactId,
            String label,
            String phoneOriginal,
            String phoneNormalized,
            boolean isPrimary,
            Instant createdAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.contactId = contactId;
        this.label = label;
        this.phoneOriginal = phoneOriginal;
        this.phoneNormalized = phoneNormalized;
        this.isPrimary = isPrimary;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getContactId() {
        return contactId;
    }

    public void setContactId(UUID contactId) {
        this.contactId = contactId;
    }

    public String getLabel() {
        return label;
    }

    public String getPhoneOriginal() {
        return phoneOriginal;
    }

    public String getPhoneNormalized() {
        return phoneNormalized;
    }

    public boolean isPrimary() {
        return isPrimary;
    }

    public void setPrimary(boolean primary) {
        isPrimary = primary;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
