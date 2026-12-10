package com.callos.platform.transcription;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TranscriptionJobRepository extends JpaRepository<TranscriptionJobEntity, UUID> {

    Optional<TranscriptionJobEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<TranscriptionJobEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<TranscriptionJobEntity> findByOrganizationIdAndRecordingIdOrderByCreatedAtDesc(
            UUID organizationId, UUID recordingId);

    List<TranscriptionJobEntity> findByOrganizationIdAndRecordingIdInOrderByCreatedAtDesc(
            UUID organizationId, Collection<UUID> recordingIds);

    boolean existsByOrganizationIdAndRecordingIdAndStatusIn(
            UUID organizationId, UUID recordingId, Collection<TranscriptionJobStatus> statuses);

    @Query(
            value = "SELECT * FROM transcription_jobs WHERE status = 'QUEUED' ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<TranscriptionJobEntity> lockNextQueuedJobs(@Param("batchSize") int batchSize);

    long countByOrganizationIdAndStatusIn(
            UUID organizationId, Collection<TranscriptionJobStatus> statuses);

    long countByStatusIn(Collection<TranscriptionJobStatus> statuses);

    @Query(
            value = "SELECT COALESCE(SUM(COALESCE(r.duration_seconds, 60)), 0) "
                    + "FROM transcription_jobs j JOIN recordings r ON j.recording_id = r.id "
                    + "WHERE j.organization_id = :orgId "
                    + "AND j.status IN ('PENDING', 'QUEUED', 'PROCESSING', 'COMPLETED') "
                    + "AND j.created_at >= :since",
            nativeQuery = true)
    long sumConsumedSecondsSince(@Param("orgId") UUID organizationId, @Param("since") Instant since);
}
