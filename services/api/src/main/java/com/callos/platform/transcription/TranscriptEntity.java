package com.callos.platform.transcription;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "transcripts")
public class TranscriptEntity {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "recording_id", nullable = false)
    private UUID recordingId;

    @Column(name = "transcription_job_id", nullable = false, unique = true)
    private UUID transcriptionJobId;

    @Column(name = "transcript_text", nullable = false, columnDefinition = "TEXT")
    private String transcriptText;

    @Column(name = "segments_json", nullable = false, columnDefinition = "TEXT")
    private String segmentsJson;

    @Column(name = "detected_language", nullable = false, length = 16)
    private String detectedLanguage;

    @Column(name = "provider", nullable = false, length = 40)
    private String provider;

    @Column(name = "model_version", nullable = false, length = 64)
    private String modelVersion;

    @Column(name = "confidence_score")
    private Double confidenceScore;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TranscriptEntity() {}

    public TranscriptEntity(
            UUID id,
            UUID organizationId,
            UUID recordingId,
            UUID transcriptionJobId,
            String transcriptText,
            String segmentsJson,
            String detectedLanguage,
            String provider,
            String modelVersion,
            Double confidenceScore,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.recordingId = recordingId;
        this.transcriptionJobId = transcriptionJobId;
        this.transcriptText = transcriptText;
        this.segmentsJson = segmentsJson;
        this.detectedLanguage = detectedLanguage;
        this.provider = provider;
        this.modelVersion = modelVersion;
        this.confidenceScore = confidenceScore;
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

    public String getTranscriptText() {
        return transcriptText;
    }

    public String getSegmentsJson() {
        return segmentsJson;
    }

    public String getDetectedLanguage() {
        return detectedLanguage;
    }

    public String getProvider() {
        return provider;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public Double getConfidenceScore() {
        return confidenceScore;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
