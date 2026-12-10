package com.callos.platform.ops;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RetentionPurgeRunRepository extends JpaRepository<RetentionPurgeRunEntity, UUID> {

    List<RetentionPurgeRunEntity> findTop10ByOrganizationIdOrderByExecutedAtDesc(UUID organizationId);
}
