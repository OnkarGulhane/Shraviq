package com.callos.platform.recordings;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecordingRepository
        extends JpaRepository<RecordingEntity, UUID>, JpaSpecificationExecutor<RecordingEntity> {

    Optional<RecordingEntity> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @Query("""
            SELECT COALESCE(SUM(r.sizeBytes), 0)
            FROM RecordingEntity r
            WHERE r.organizationId = :orgId
              AND r.status IN ('PENDING_UPLOAD', 'AVAILABLE')
            """)
    long sumAllocatedBytesByOrganization(@Param("orgId") UUID organizationId);

    long countByOrganizationIdAndStatus(UUID organizationId, RecordingStatus status);

    long countByOrganizationIdAndCallEventIdAndStatus(
            UUID organizationId, UUID callEventId, RecordingStatus status);

    List<RecordingEntity> findByOrganizationIdAndCallEventIdOrderByCreatedAtDesc(
            UUID organizationId, UUID callEventId);

    long countByOrganizationIdAndRetentionStateAndStatusNot(
            UUID organizationId, RetentionState retentionState, RecordingStatus status);

    @Query("""
            SELECT r FROM RecordingEntity r
            WHERE r.organizationId = :orgId
              AND r.status IN ('AVAILABLE', 'PENDING_UPLOAD')
              AND r.retentionState <> 'LEGAL_HOLD'
              AND ((r.retainUntil IS NOT NULL AND r.retainUntil < :now)
                   OR r.createdAt < :recordingCutoff)
            """)
    List<RecordingEntity> findExpiredEligibleForPurge(
            @Param("orgId") UUID organizationId,
            @Param("now") Instant now,
            @Param("recordingCutoff") Instant recordingCutoff);

    @Query("""
            SELECT COUNT(r) FROM RecordingEntity r
            WHERE r.organizationId = :orgId
              AND r.status IN ('AVAILABLE', 'PENDING_UPLOAD')
              AND r.retentionState = 'LEGAL_HOLD'
              AND ((r.retainUntil IS NOT NULL AND r.retainUntil < :now)
                   OR r.createdAt < :recordingCutoff)
            """)
    long countExpiredUnderLegalHold(
            @Param("orgId") UUID organizationId,
            @Param("now") Instant now,
            @Param("recordingCutoff") Instant recordingCutoff);
}
