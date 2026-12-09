package com.callos.platform.crm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface FollowUpRepository
        extends JpaRepository<FollowUpEntity, UUID>, JpaSpecificationExecutor<FollowUpEntity> {

    Optional<FollowUpEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<FollowUpEntity> findByOrganizationIdAndContactIdOrderByDueAtDesc(
            UUID organizationId, UUID contactId);

    List<FollowUpEntity> findByOrganizationIdAndCallEventIdOrderByDueAtDesc(
            UUID organizationId, UUID callEventId);

    Optional<FollowUpEntity> findFirstByOrganizationIdAndCallEventIdAndStatusOrderByDueAtAsc(
            UUID organizationId, UUID callEventId, FollowUpStatus status);

    Optional<FollowUpEntity> findFirstByOrganizationIdAndContactIdAndStatusOrderByDueAtAsc(
            UUID organizationId, UUID contactId, FollowUpStatus status);
}
