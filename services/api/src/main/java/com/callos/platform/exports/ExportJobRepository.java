package com.callos.platform.exports;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExportJobRepository extends JpaRepository<ExportJobEntity, UUID> {

    Optional<ExportJobEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<ExportJobEntity> findTop30ByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<ExportJobEntity> findTop30ByOrganizationIdAndRequestedByUserIdOrderByCreatedAtDesc(
            UUID organizationId, UUID requestedByUserId);

    List<ExportJobEntity> findTop10ByStatusOrderByCreatedAtAsc(ExportJobStatus status);

    List<ExportJobEntity> findByStatusAndExpiresAtBefore(
            ExportJobStatus status, Instant cutoff);
}
