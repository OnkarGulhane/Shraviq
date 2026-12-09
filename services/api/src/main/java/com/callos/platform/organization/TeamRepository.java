package com.callos.platform.organization;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeamRepository extends JpaRepository<TeamEntity, UUID> {

    List<TeamEntity> findByOrganizationIdOrderByNameAsc(UUID organizationId);

    Optional<TeamEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndNameIgnoreCase(UUID organizationId, String name);

    List<TeamEntity> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);
}
