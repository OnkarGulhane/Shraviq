package com.callos.platform.deals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface OpportunityRepository
        extends JpaRepository<OpportunityEntity, UUID>, JpaSpecificationExecutor<OpportunityEntity> {

    Optional<OpportunityEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<OpportunityEntity> findByOrganizationIdAndContactIdOrderByLastActivityAtDesc(
            UUID organizationId, UUID contactId);
}
