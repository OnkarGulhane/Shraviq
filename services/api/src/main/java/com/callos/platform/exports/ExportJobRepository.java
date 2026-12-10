package com.callos.platform.exports;

import java.time.Instant;
import java.util.Collection;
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

    long countByOrganizationIdAndStatusIn(UUID organizationId, Collection<ExportJobStatus> statuses);

    long countByStatusIn(Collection<ExportJobStatus> statuses);

    @Query("""
            SELECT j FROM ExportJobEntity j
            WHERE j.organizationId = :orgId
              AND j.status IN ('COMPLETED', 'FAILED', 'EXPIRED')
              AND j.createdAt < :cutoff
            """)
    List<ExportJobEntity> findPurgeCandidates(
            @Param("orgId") UUID organizationId, @Param("cutoff") Instant cutoff);
}
