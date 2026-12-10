package com.callos.platform.ai;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "call_ai_insights")
public class CallAiInsightEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "recording_id", nullable = false)
    private UUID recordingId;

    @Column(name = "transcription_job_id", nullable = false)
    private UUID transcriptionJobId;

    @Column(name = "transcript_id", nullable = false, unique = true)
    private UUID transcriptId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private AiInsightStatus status;

    @Column(name = "summary_text", columnDefinition = "TEXT")
    private String summaryText;

    @Column(name = "conversation_purpose", length = 200)
    private String conversationPurpose;

    @Column(name = "customer_intent", length = 120)
    private String customerIntent;

    @Column(name = "key_topics_json", nullable = false, columnDefinition = "TEXT")
    private String keyTopicsJson;

    @Column(name = "objections_json", nullable = false, columnDefinition = "TEXT")
    private String objectionsJson;

    @Column(name = "commitments_json", nullable = false, columnDefinition = "TEXT")
    private String commitmentsJson;

    @Column(name = "suggested_next_steps_json", nullable = false, columnDefinition = "TEXT")
    private String suggestedNextStepsJson;

    @Column(name = "score")
    private Integer score;

    @Column(name = "provider", nullable = false, length = 40)
    private String provider;

    @Column(name = "model_version", nullable = false, length = 64)
    private String modelVersion;

    @Column(name = "prompt_template_version", nullable = false, length = 64)
    private String promptTemplateVersion;

    @Column(name = "schema_version", nullable = false, length = 32)
    private String schemaVersion;

    @Column(name = "validation_passed", nullable = false)
    private boolean validationPassed;

    @Column(name = "failure_category", length = 64)
    private String failureCategory;

    @Column(name = "failure_message", length = 255)
    private String failureMessage;

    @Column(name = "flagged_inaccurate", nullable = false)
    private boolean flaggedInaccurate;

    @Column(name = "flag_reason", length = 255)
    private String flagReason;

    @Column(name = "flagged_by_user_id")
    private UUID flaggedByUserId;

    @Column(name = "flagged_at")
    private Instant flaggedAt;

    @Column(name = "ai_generated", nullable = false)
    private boolean aiGenerated;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CallAiInsightEntity() {}

    public CallAiInsightEntity(
            UUID id,
            UUID organizationId,
            UUID recordingId,
            UUID transcriptionJobId,
            UUID transcriptId,
            AiInsightStatus status,
            String provider,
            String modelVersion,
            String promptTemplateVersion,
            String schemaVersion,
            boolean validationPassed,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.recordingId = recordingId;
        this.transcriptionJobId = transcriptionJobId;
        this.transcriptId = transcriptId;
        this.status = status;
        this.keyTopicsJson = "[]";
        this.objectionsJson = "[]";
        this.commitmentsJson = "[]";
        this.suggestedNextStepsJson = "[]";
        this.provider = provider;
        this.modelVersion = modelVersion;
        this.promptTemplateVersion = promptTemplateVersion;
        this.schemaVersion = schemaVersion;
        this.validationPassed = validationPassed;
        this.flaggedInaccurate = false;
        this.aiGenerated = true;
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

    public UUID getTranscriptionJobId() {
        return transcriptionJobId;
    }

    public UUID getTranscriptId() {
        return transcriptId;
    }

    public AiInsightStatus getStatus() {
        return status;
    }

    public void setStatus(AiInsightStatus status) {
        this.status = status;
    }

    public String getSummaryText() {
        return summaryText;
    }

    public void setSummaryText(String summaryText) {
        this.summaryText = summaryText;
    }

    public String getConversationPurpose() {
        return conversationPurpose;
    }

    public void setConversationPurpose(String conversationPurpose) {
        this.conversationPurpose = conversationPurpose;
    }

    public String getCustomerIntent() {
        return customerIntent;
    }

    public void setCustomerIntent(String customerIntent) {
        this.customerIntent = customerIntent;
    }

    public String getKeyTopicsJson() {
        return keyTopicsJson;
    }

    public void setKeyTopicsJson(String keyTopicsJson) {
        this.keyTopicsJson = keyTopicsJson;
    }

    public String getObjectionsJson() {
        return objectionsJson;
    }

    public void setObjectionsJson(String objectionsJson) {
        this.objectionsJson = objectionsJson;
    }

    public String getCommitmentsJson() {
        return commitmentsJson;
    }

    public void setCommitmentsJson(String commitmentsJson) {
        this.commitmentsJson = commitmentsJson;
    }

    public String getSuggestedNextStepsJson() {
        return suggestedNextStepsJson;
    }

    public void setSuggestedNextStepsJson(String suggestedNextStepsJson) {
        this.suggestedNextStepsJson = suggestedNextStepsJson;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public void setModelVersion(String modelVersion) {
        this.modelVersion = modelVersion;
    }

    public String getPromptTemplateVersion() {
        return promptTemplateVersion;
    }

    public void setPromptTemplateVersion(String promptTemplateVersion) {
        this.promptTemplateVersion = promptTemplateVersion;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public boolean isValidationPassed() {
        return validationPassed;
    }

    public void setValidationPassed(boolean validationPassed) {
        this.validationPassed = validationPassed;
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

    public boolean isFlaggedInaccurate() {
        return flaggedInaccurate;
    }

    public void setFlaggedInaccurate(boolean flaggedInaccurate) {
        this.flaggedInaccurate = flaggedInaccurate;
    }

    public String getFlagReason() {
        return flagReason;
    }

    public void setFlagReason(String flagReason) {
        this.flagReason = flagReason;
    }

    public UUID getFlaggedByUserId() {
        return flaggedByUserId;
    }

    public void setFlaggedByUserId(UUID flaggedByUserId) {
        this.flaggedByUserId = flaggedByUserId;
    }

    public Instant getFlaggedAt() {
        return flaggedAt;
    }

    public void setFlaggedAt(Instant flaggedAt) {
        this.flaggedAt = flaggedAt;
    }

    public boolean isAiGenerated() {
        return aiGenerated;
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
