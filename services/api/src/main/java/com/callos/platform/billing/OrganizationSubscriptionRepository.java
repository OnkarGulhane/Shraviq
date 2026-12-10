package com.callos.platform.billing;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationSubscriptionRepository
        extends JpaRepository<OrganizationSubscriptionEntity, UUID> {

    Optional<OrganizationSubscriptionEntity> findByOrganizationId(UUID organizationId);
}
