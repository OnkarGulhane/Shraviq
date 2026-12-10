package com.callos.platform.organization;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InvitationRepository extends JpaRepository<InvitationEntity, UUID> {

    Optional<InvitationEntity> findByTokenHash(String tokenHash);

    Optional<InvitationEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<InvitationEntity> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId);

    boolean existsByOrganizationIdAndEmailNormalizedAndStatus(
            UUID organizationId, String emailNormalized, String status);

    long countByOrganizationIdAndStatus(UUID organizationId, String status);
}
