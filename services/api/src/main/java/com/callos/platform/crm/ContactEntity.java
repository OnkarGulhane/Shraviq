package com.callos.platform.crm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "contacts")
public class ContactEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "full_name", nullable = false, length = 160)
    private String fullName;

    @Column(name = "primary_phone_original", length = 64)
    private String primaryPhoneOriginal;

    @Column(name = "primary_phone_normalized", length = 32)
    private String primaryPhoneNormalized;

    @Column(length = 255)
    private String email;

    @Column(length = 160)
    private String company;

    @Column(length = 80)
    private String source;

    @Column(name = "lead_status", nullable = false, length = 64)
    private String leadStatus;

    @Column(name = "tags_json", nullable = false, columnDefinition = "TEXT")
    private String tagsJson;

    @Column(name = "custom_fields_json", nullable = false, columnDefinition = "TEXT")
    private String customFieldsJson;

    @Column(name = "merged_into_contact_id")
    private UUID mergedIntoContactId;

    @Column(name = "merged_at")
    private Instant mergedAt;

    @Column(name = "merged_by_user_id")
    private UUID mergedByUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ContactEntity() {}

    public ContactEntity(
            UUID id,
            UUID organizationId,
            UUID ownerUserId,
            String fullName,
            String primaryPhoneOriginal,
            String primaryPhoneNormalized,
            String email,
            String company,
            String source,
            String leadStatus,
            String tagsJson,
            String customFieldsJson,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.ownerUserId = ownerUserId;
        this.fullName = fullName;
        this.primaryPhoneOriginal = primaryPhoneOriginal;
        this.primaryPhoneNormalized = primaryPhoneNormalized;
        this.email = email;
        this.company = company;
        this.source = source;
        this.leadStatus = leadStatus;
        this.tagsJson = tagsJson;
        this.customFieldsJson = customFieldsJson;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public void setOwnerUserId(UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getPrimaryPhoneOriginal() {
        return primaryPhoneOriginal;
    }

    public void setPrimaryPhoneOriginal(String primaryPhoneOriginal) {
        this.primaryPhoneOriginal = primaryPhoneOriginal;
    }

    public String getPrimaryPhoneNormalized() {
        return primaryPhoneNormalized;
    }

    public void setPrimaryPhoneNormalized(String primaryPhoneNormalized) {
        this.primaryPhoneNormalized = primaryPhoneNormalized;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getCompany() {
        return company;
    }

    public void setCompany(String company) {
        this.company = company;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getLeadStatus() {
        return leadStatus;
    }

    public void setLeadStatus(String leadStatus) {
        this.leadStatus = leadStatus;
    }

    public String getTagsJson() {
        return tagsJson;
    }

    public void setTagsJson(String tagsJson) {
        this.tagsJson = tagsJson;
    }

    public String getCustomFieldsJson() {
        return customFieldsJson;
    }

    public void setCustomFieldsJson(String customFieldsJson) {
        this.customFieldsJson = customFieldsJson;
    }

    public UUID getMergedIntoContactId() {
        return mergedIntoContactId;
    }

    public void setMergedIntoContactId(UUID mergedIntoContactId) {
        this.mergedIntoContactId = mergedIntoContactId;
    }

    public Instant getMergedAt() {
        return mergedAt;
    }

    public void setMergedAt(Instant mergedAt) {
        this.mergedAt = mergedAt;
    }

    public UUID getMergedByUserId() {
        return mergedByUserId;
    }

    public void setMergedByUserId(UUID mergedByUserId) {
        this.mergedByUserId = mergedByUserId;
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

    public boolean isMerged() {
        return mergedIntoContactId != null;
    }
}
