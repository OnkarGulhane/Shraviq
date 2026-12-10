package com.callos.platform.organization;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "organizations")
public class OrganizationEntity {

    @Id
    private UUID id;

    @Column(name = "organization_code", nullable = false, unique = true, length = 32)
    private String organizationCode;

    @Column(name = "name", nullable = false, length = 160)
    private String name;

    @Column(name = "industry", length = 100)
    private String industry;

    @Column(name = "team_size", length = 50)
    private String teamSize;

    @Column(name = "website", length = 255)
    private String website;

    @Column(name = "tax_id", length = 32)
    private String taxId;

    @Column(name = "address_line", length = 255)
    private String addressLine;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "country", length = 100)
    private String country;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "locale", nullable = false, length = 20)
    private String locale;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "working_start_time", nullable = false)
    private LocalTime workingStartTime;

    @Column(name = "working_end_time", nullable = false)
    private LocalTime workingEndTime;

    @Column(name = "break_duration_minutes", nullable = false)
    private int breakDurationMinutes;

    @Column(name = "phone_masking_enabled", nullable = false)
    private boolean phoneMaskingEnabled;

    @Column(name = "recording_enabled", nullable = false)
    private boolean recordingEnabled;

    @Column(name = "recording_consent_notice", nullable = false, length = 500)
    private String recordingConsentNotice;

    @Column(name = "recording_storage_quota_bytes", nullable = false)
    private long recordingStorageQuotaBytes;

    @Column(name = "recording_retention_days", nullable = false)
    private int recordingRetentionDays;

    @Column(name = "call_retention_days", nullable = false)
    private int callRetentionDays;

    @Column(name = "export_retention_days", nullable = false)
    private int exportRetentionDays;

    @Column(name = "webhook_retention_days", nullable = false)
    private int webhookRetentionDays;

    @Column(name = "audit_retention_days", nullable = false)
    private int auditRetentionDays;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected OrganizationEntity() {}

    public OrganizationEntity(
            UUID id,
            String organizationCode,
            String name,
            String timezone,
            String locale,
            String currency,
            LocalTime workingStartTime,
            LocalTime workingEndTime,
            int breakDurationMinutes,
            boolean phoneMaskingEnabled,
            String status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationCode = organizationCode;
        this.name = name;
        this.timezone = timezone;
        this.locale = locale;
        this.currency = currency;
        this.workingStartTime = workingStartTime;
        this.workingEndTime = workingEndTime;
        this.breakDurationMinutes = breakDurationMinutes;
        this.phoneMaskingEnabled = phoneMaskingEnabled;
        this.recordingEnabled = true;
        this.recordingConsentNotice =
                "By uploading or attaching call audio, you confirm required participant notice and consent under organization policy.";
        this.recordingStorageQuotaBytes = 1073741824L;
        this.recordingRetentionDays = 180;
        this.callRetentionDays = 1095;
        this.exportRetentionDays = 7;
        this.webhookRetentionDays = 90;
        this.auditRetentionDays = 365;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getOrganizationCode() {
        return organizationCode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIndustry() {
        return industry;
    }

    public void setIndustry(String industry) {
        this.industry = industry;
    }

    public String getTeamSize() {
        return teamSize;
    }

    public void setTeamSize(String teamSize) {
        this.teamSize = teamSize;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getTaxId() {
        return taxId;
    }

    public void setTaxId(String taxId) {
        this.taxId = taxId;
    }

    public String getAddressLine() {
        return addressLine;
    }

    public void setAddressLine(String addressLine) {
        this.addressLine = addressLine;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public String getLocale() {
        return locale;
    }

    public void setLocale(String locale) {
        this.locale = locale;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public LocalTime getWorkingStartTime() {
        return workingStartTime;
    }

    public void setWorkingStartTime(LocalTime workingStartTime) {
        this.workingStartTime = workingStartTime;
    }

    public LocalTime getWorkingEndTime() {
        return workingEndTime;
    }

    public void setWorkingEndTime(LocalTime workingEndTime) {
        this.workingEndTime = workingEndTime;
    }

    public int getBreakDurationMinutes() {
        return breakDurationMinutes;
    }

    public void setBreakDurationMinutes(int breakDurationMinutes) {
        this.breakDurationMinutes = breakDurationMinutes;
    }

    public boolean isPhoneMaskingEnabled() {
        return phoneMaskingEnabled;
    }

    public void setPhoneMaskingEnabled(boolean phoneMaskingEnabled) {
        this.phoneMaskingEnabled = phoneMaskingEnabled;
    }

    public boolean isRecordingEnabled() {
        return recordingEnabled;
    }

    public void setRecordingEnabled(boolean recordingEnabled) {
        this.recordingEnabled = recordingEnabled;
    }

    public String getRecordingConsentNotice() {
        return recordingConsentNotice;
    }

    public void setRecordingConsentNotice(String recordingConsentNotice) {
        this.recordingConsentNotice = recordingConsentNotice;
    }

    public long getRecordingStorageQuotaBytes() {
        return recordingStorageQuotaBytes;
    }

    public void setRecordingStorageQuotaBytes(long recordingStorageQuotaBytes) {
        this.recordingStorageQuotaBytes = recordingStorageQuotaBytes;
    }

    public int getRecordingRetentionDays() {
        return recordingRetentionDays;
    }

    public void setRecordingRetentionDays(int recordingRetentionDays) {
        this.recordingRetentionDays = recordingRetentionDays;
    }

    public int getCallRetentionDays() {
        return callRetentionDays;
    }

    public void setCallRetentionDays(int callRetentionDays) {
        this.callRetentionDays = callRetentionDays;
    }

    public int getExportRetentionDays() {
        return exportRetentionDays;
    }

    public void setExportRetentionDays(int exportRetentionDays) {
        this.exportRetentionDays = exportRetentionDays;
    }

    public int getWebhookRetentionDays() {
        return webhookRetentionDays;
    }

    public void setWebhookRetentionDays(int webhookRetentionDays) {
        this.webhookRetentionDays = webhookRetentionDays;
    }

    public int getAuditRetentionDays() {
        return auditRetentionDays;
    }

    public void setAuditRetentionDays(int auditRetentionDays) {
        this.auditRetentionDays = auditRetentionDays;
    }

    public String getStatus() {
        return status;
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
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
