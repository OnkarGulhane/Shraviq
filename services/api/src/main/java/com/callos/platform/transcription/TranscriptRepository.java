package com.callos.platform.transcription;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TranscriptRepository extends JpaRepository<TranscriptEntity, UUID> {

    Optional<TranscriptEntity> findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
            UUID organizationId, UUID recordingId);

    Optional<TranscriptEntity> findByOrganizationIdAndTranscriptionJobId(
            UUID organizationId, UUID transcriptionJobId);

    List<TranscriptEntity> findByOrganizationIdAndRecordingIdIn(
            UUID organizationId, Collection<UUID> recordingIds);

    void deleteByOrganizationIdAndRecordingId(UUID organizationId, UUID recordingId);

    long countByOrganizationIdAndRecordingIdIn(UUID organizationId, Collection<UUID> recordingIds);
}
