package com.callos.platform.organization;

import com.callos.platform.security.OrganizationRole;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MembershipRepository extends JpaRepository<MembershipEntity, UUID> {

    Optional<MembershipEntity> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    Optional<MembershipEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<MembershipEntity> findByOrganizationIdOrderByCreatedAtAsc(UUID organizationId);

    List<MembershipEntity> findByOrganizationIdAndTeamIdInOrderByCreatedAtAsc(
            UUID organizationId, Collection<UUID> teamIds);

    List<MembershipEntity> findByUserIdAndStatusOrderByCreatedAtAsc(UUID userId, String status);

    long countByOrganizationIdAndRoleAndStatus(
            UUID organizationId, OrganizationRole role, String status);

    long countByOrganizationIdAndStatus(UUID organizationId, String status);
}
