package com.callos.platform.device;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceCredentialRepository extends JpaRepository<DeviceCredentialEntity, UUID> {

    Optional<DeviceCredentialEntity> findByCredentialHash(String credentialHash);

    @Modifying
    @Query("""
            UPDATE DeviceCredentialEntity dc
            SET dc.status = :newStatus, dc.revokedAt = :now
            WHERE dc.deviceId = :deviceId AND dc.status = 'ACTIVE'
            """)
    int updateActiveStatusForDevice(
            @Param("deviceId") UUID deviceId,
            @Param("newStatus") String newStatus,
            @Param("now") Instant now);
}
