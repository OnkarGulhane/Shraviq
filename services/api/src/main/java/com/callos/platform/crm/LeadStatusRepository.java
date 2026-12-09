package com.callos.platform.crm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadStatusRepository extends JpaRepository<LeadStatusEntity, UUID> {

    List<LeadStatusEntity> findByOrganizationIdOrderBySortOrderAscCreatedAtAsc(UUID organizationId);

    List<LeadStatusEntity> findByOrganizationIdAndActiveTrueOrderBySortOrderAscCreatedAtAsc(
            UUID organizationId);

    Optional<LeadStatusEntity> findByOrganizationIdAndCodeIgnoreCase(UUID organizationId, String code);

    Optional<LeadStatusEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationId(UUID organizationId);
}
