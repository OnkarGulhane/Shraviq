package com.callos.platform.organization;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {

    boolean existsByOrganizationCode(String organizationCode);

    List<OrganizationEntity> findByStatus(String status);
}
