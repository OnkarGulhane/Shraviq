package com.callos.platform.ai;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CallAiInsightRepository extends JpaRepository<CallAiInsightEntity, UUID> {

    Optional<CallAiInsightEntity> findTopByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
            UUID organizationId, UUID recordingId);

    Optional<CallAiInsightEntity> findByOrganizationIdAndTranscriptId(
            UUID organizationId, UUID transcriptId);

    List<CallAiInsightEntity> findByOrganizationIdAndRecordingIdInOrderByCreatedAtDesc(
            UUID organizationId, Collection<UUID> recordingIds);

    void deleteByOrganizationIdAndRecordingId(UUID organizationId, UUID recordingId);

    long countByOrganizationIdAndRecordingIdIn(UUID organizationId, Collection<UUID> recordingIds);
}
