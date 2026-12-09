package com.callos.platform.deals;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OpportunityStatusHistoryRepository
        extends JpaRepository<OpportunityStatusHistoryEntity, UUID> {

    List<OpportunityStatusHistoryEntity> findByOrganizationIdAndOpportunityIdOrderByChangedAtDesc(
            UUID organizationId, UUID opportunityId);
}
