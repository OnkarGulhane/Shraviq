package com.callos.platform.organization;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {

    boolean existsByOrganizationCode(String organizationCode);
}
