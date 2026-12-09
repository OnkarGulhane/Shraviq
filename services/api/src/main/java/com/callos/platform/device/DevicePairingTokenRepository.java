package com.callos.platform.device;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DevicePairingTokenRepository extends JpaRepository<DevicePairingTokenEntity, UUID> {

    Optional<DevicePairingTokenEntity> findByTokenHash(String tokenHash);
}
