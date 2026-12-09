package com.callos.platform.exports;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "export_jobs")
public class ExportJobEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "requested_by_user_id", nullable = false)
    private UUID requestedByUserId;

    @Column(name = "requested_by_role", nullable = false, length = 32)
    private String requestedByRole;

    @Column(name = "managed_team_ids_json", nullable = false, columnDefinition = "TEXT")
    private String managedTeamIdsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "export_type", nullable = false, length = 40)
    private ExportType exportType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ExportFormat format;

    @Column(name = "filters_json", nullable = false, columnDefinition = "TEXT")
    private String filtersJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ExportJobStatus status;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "file_name", length = 200)
    private String fileName;

    @Column(name = "content_type", length = 120)
    private String contentType;

    @Column(name = "storage_object_key", length = 255)
    private String storageObjectKey;

    @Column(name = "download_token_hash", length = 64)
    private String downloadTokenHash;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExportJobEntity() {}

    public ExportJobEntity(
            UUID id,
            UUID organizationId,
            UUID requestedByUserId,
            String requestedByRole,
            String managedTeamIdsJson,
            ExportType exportType,
            ExportFormat format,
            String filtersJson,
            ExportJobStatus status,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.requestedByUserId = requestedByUserId;
        this.requestedByRole = requestedByRole;
        this.managedTeamIdsJson = managedTeamIdsJson;
        this.exportType = exportType;
        this.format = format;
        this.filtersJson = filtersJson;
        this.status = status;
        this.rowCount = 0;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public UUID getRequestedByUserId() {
        return requestedByUserId;
    }

    public String getRequestedByRole() {
        return requestedByRole;
    }

    public String getManagedTeamIdsJson() {
        return managedTeamIdsJson;
    }

    public ExportType getExportType() {
        return exportType;
    }

    public ExportFormat getFormat() {
        return format;
    }

    public String getFiltersJson() {
        return filtersJson;
    }

    public ExportJobStatus getStatus() {
        return status;
    }

    public void setStatus(ExportJobStatus status) {
        this.status = status;
    }

    public int getRowCount() {
        return rowCount;
    }

    public void setRowCount(int rowCount) {
        this.rowCount = rowCount;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public String getStorageObjectKey() {
        return storageObjectKey;
    }

    public void setStorageObjectKey(String storageObjectKey) {
        this.storageObjectKey = storageObjectKey;
    }

    public String getDownloadTokenHash() {
        return downloadTokenHash;
    }

    public void setDownloadTokenHash(String downloadTokenHash) {
        this.downloadTokenHash = downloadTokenHash;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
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
