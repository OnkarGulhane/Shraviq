package com.callos.platform.device;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeviceRepository extends JpaRepository<DeviceEntity, UUID> {

    Optional<DeviceEntity> findByOrganizationIdAndAppDeviceId(UUID organizationId, String appDeviceId);

    Optional<DeviceEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<DeviceEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    List<DeviceEntity> findByOrganizationIdAndUserIdOrderByCreatedAtDesc(UUID organizationId, UUID userId);

    boolean existsByOrganizationId(UUID organizationId);

    boolean existsByOrganizationIdAndUserId(UUID organizationId, UUID userId);
}
