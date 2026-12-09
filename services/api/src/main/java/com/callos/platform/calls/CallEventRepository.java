package com.callos.platform.calls;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface CallEventRepository
        extends JpaRepository<CallEventEntity, UUID>, JpaSpecificationExecutor<CallEventEntity> {

    Optional<CallEventEntity> findByOrganizationIdAndDeviceIdAndClientEventUuid(
            UUID organizationId, UUID deviceId, UUID clientEventUuid);

    Optional<CallEventEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<CallEventEntity> findByOrganizationIdAndPhoneNormalizedAndContactIdIsNull(
            UUID organizationId, String phoneNormalized);

    List<CallEventEntity> findByOrganizationIdAndContactId(UUID organizationId, UUID contactId);

    List<CallEventEntity> findByOrganizationIdAndContactIdOrderByEventTimestampDesc(
            UUID organizationId, UUID contactId);
}
