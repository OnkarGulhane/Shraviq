package com.callos.platform.integrations;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IntegrationRepository extends JpaRepository<IntegrationEntity, UUID> {

    Optional<IntegrationEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<IntegrationEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<IntegrationEntity> findByOrganizationIdAndStatus(UUID organizationId, IntegrationStatus status);

    long countByOrganizationIdAndStatus(UUID organizationId, IntegrationStatus status);
}
