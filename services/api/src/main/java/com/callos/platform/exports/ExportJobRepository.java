package com.callos.platform.exports;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExportJobRepository extends JpaRepository<ExportJobEntity, UUID> {

    Optional<ExportJobEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<ExportJobEntity> findTop30ByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<ExportJobEntity> findTop30ByOrganizationIdAndRequestedByUserIdOrderByCreatedAtDesc(
            UUID organizationId, UUID requestedByUserId);

    @Query(
            value = "SELECT * FROM export_jobs WHERE status = 'QUEUED' ORDER BY created_at ASC LIMIT :batchSize FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<ExportJobEntity> lockNextQueuedJobs(@Param("batchSize") int batchSize);

    List<ExportJobEntity> findByStatusAndExpiresAtBefore(
            ExportJobStatus status, Instant cutoff);
}
