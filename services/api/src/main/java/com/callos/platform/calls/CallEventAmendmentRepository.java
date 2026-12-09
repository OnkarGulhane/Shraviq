package com.callos.platform.calls;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CallEventAmendmentRepository
        extends JpaRepository<CallEventAmendmentEntity, UUID> {

    List<CallEventAmendmentEntity> findByOrganizationIdAndCallEventIdOrderByCreatedAtDesc(
            UUID organizationId, UUID callEventId);
}
