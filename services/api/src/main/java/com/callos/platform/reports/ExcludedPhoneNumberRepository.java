package com.callos.platform.reports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExcludedPhoneNumberRepository extends JpaRepository<ExcludedPhoneNumberEntity, UUID> {

    List<ExcludedPhoneNumberEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    Optional<ExcludedPhoneNumberEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndPhoneNormalized(UUID organizationId, String phoneNormalized);

    boolean existsByOrganizationIdAndPhoneOriginal(UUID organizationId, String phoneOriginal);
}
