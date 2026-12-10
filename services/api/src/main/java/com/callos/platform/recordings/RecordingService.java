package com.callos.platform.recordings;

import com.callos.platform.ai.CallAiInsightEntity;
import com.callos.platform.ai.CallAiInsightRepository;
import com.callos.platform.api.v1.error.ApiException;
import com.callos.platform.audit.AuditService;
import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.PhoneNumberUtils;
import com.callos.platform.config.RecordingProperties;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.events.EntitlementChecker;
import com.callos.platform.identity.UserEntity;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.security.AuthenticatedPrincipal;
import com.callos.platform.security.Capability;
import com.callos.platform.security.TenantAccessService;
import com.callos.platform.security.TenantAccessService.ScopeContext;
import com.callos.platform.security.TokenCryptoService;
import com.callos.platform.storage.StoragePort;
import com.callos.platform.transcription.TranscriptEntity;
import com.callos.platform.transcription.TranscriptRepository;
import com.callos.platform.transcription.TranscriptionJobEntity;
import com.callos.platform.transcription.TranscriptionJobRepository;
import jakarta.persistence.criteria.Predicate;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages call recording upload sessions, consent verification, binary signature/checksum validation,
 * private object storage, short-lived playback URLs, and retention/deletion controls (REC-001..012, TBD-004).
 */
@Service
public class RecordingService {

    private final RecordingRepository recordingRepository;
    private final CallEventRepository callEventRepository;
    private final DeviceRepository deviceRepository;
    private final UserRepository userRepository;
    private final TranscriptionJobRepository transcriptionJobRepository;
    private final TranscriptRepository transcriptRepository;
    private final CallAiInsightRepository callAiInsightRepository;
    private final TenantAccessService tenantAccessService;
    private final AudioValidationService audioValidationService;
    private final StoragePort storagePort;
    private final TokenCryptoService tokenCryptoService;
    private final AuditService auditService;
    private final RecordingProperties recordingProperties;
    private final EntitlementChecker entitlementChecker;

    public RecordingService(
            RecordingRepository recordingRepository,
            CallEventRepository callEventRepository,
            DeviceRepository deviceRepository,
            UserRepository userRepository,
            TranscriptionJobRepository transcriptionJobRepository,
            TranscriptRepository transcriptRepository,
            CallAiInsightRepository callAiInsightRepository,
            TenantAccessService tenantAccessService,
            AudioValidationService audioValidationService,
            StoragePort storagePort,
            TokenCryptoService tokenCryptoService,
            AuditService auditService,
            RecordingProperties recordingProperties) {
        this(
                recordingRepository,
                callEventRepository,
                deviceRepository,
                userRepository,
                transcriptionJobRepository,
                transcriptRepository,
                callAiInsightRepository,
                tenantAccessService,
                audioValidationService,
                storagePort,
                tokenCryptoService,
                auditService,
                recordingProperties,
                EntitlementChecker.noop());
    }

    @Autowired
    public RecordingService(
            RecordingRepository recordingRepository,
            CallEventRepository callEventRepository,
            DeviceRepository deviceRepository,
            UserRepository userRepository,
            TranscriptionJobRepository transcriptionJobRepository,
            TranscriptRepository transcriptRepository,
            CallAiInsightRepository callAiInsightRepository,
            TenantAccessService tenantAccessService,
            AudioValidationService audioValidationService,
            StoragePort storagePort,
            TokenCryptoService tokenCryptoService,
            AuditService auditService,
            RecordingProperties recordingProperties,
            EntitlementChecker entitlementChecker) {
        this.recordingRepository = recordingRepository;
        this.callEventRepository = callEventRepository;
        this.deviceRepository = deviceRepository;
        this.userRepository = userRepository;
        this.transcriptionJobRepository = transcriptionJobRepository;
        this.transcriptRepository = transcriptRepository;
        this.callAiInsightRepository = callAiInsightRepository;
        this.tenantAccessService = tenantAccessService;
        this.audioValidationService = audioValidationService;
        this.storagePort = storagePort;
        this.tokenCryptoService = tokenCryptoService;
        this.auditService = auditService;
        this.recordingProperties = recordingProperties;
        this.entitlementChecker = entitlementChecker != null ? entitlementChecker : EntitlementChecker.noop();
    }

    @Transactional
    public UploadSessionView createUploadSession(
            AuthenticatedPrincipal principal, CreateUploadSessionCommand cmd, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.RECORDINGS_READ, cmd.ownerUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());

        if (!org.isRecordingEnabled()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "RECORDING_DISABLED",
                    "Call recording storage is currently disabled in organization settings");
        }
        if (!Boolean.TRUE.equals(cmd.consentAttested())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "RECORDING_CONSENT_REQUIRED",
                    "Recording consent attestation is required: " + org.getRecordingConsentNotice());
        }

        RecordingSourceType sourceType = cmd.sourceType() != null
                ? cmd.sourceType()
                : RecordingSourceType.USER_UPLOAD;

        UUID ownerUserId;
        if (cmd.callEventId() != null) {
            CallEventEntity call = callEventRepository
                    .findByIdAndOrganizationId(cmd.callEventId(), org.getId())
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "CALL_EVENT_NOT_FOUND", "Linked call event not found"));
            tenantAccessService.enforceOwnerAccess(scope, call.getEmployeeUserId(), "call event");
            ownerUserId = call.getEmployeeUserId();
        } else {
            ownerUserId = cmd.ownerUserId() != null ? cmd.ownerUserId() : principal.userId();
        }
        tenantAccessService.enforceOwnerAccess(scope, ownerUserId, "recording owner");

        validateSourceAuthorization(principal, org.getId(), ownerUserId, sourceType, cmd.sourceDeviceId());

        String sanitizedFilename = audioValidationService.sanitizeFilename(cmd.filename());
        String canonicalContentType =
                audioValidationService.normalizeAndValidateContentType(cmd.contentType(), sanitizedFilename);
        String normalizedSha256 = audioValidationService.normalizeAndValidateSha256(cmd.checksumSha256());
        audioValidationService.validateDuration(cmd.durationSeconds());

        if (cmd.sizeBytes() <= 0 || cmd.sizeBytes() > recordingProperties.maxFileSizeBytes()) {
            throw new ApiException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "AUDIO_SIZE_LIMIT_EXCEEDED",
                    "Recording file size must be between 1 byte and "
                            + recordingProperties.maxFileSizeBytes() + " bytes");
        }

        long allocatedBytes = recordingRepository.sumAllocatedBytesByOrganization(org.getId());
        if (allocatedBytes + cmd.sizeBytes() > org.getRecordingStorageQuotaBytes()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RECORDING_QUOTA_EXCEEDED",
                    "Organization recording storage quota exceeded");
        }
        entitlementChecker.assertStorageAvailable(org.getId(), cmd.sizeBytes());

        Instant now = Instant.now();
        UUID recordingId = UUID.randomUUID();
        String ext = extractExtension(sanitizedFilename);
        String storageObjectKey = "recordings/" + org.getId() + "/" + recordingId + "." + ext;
        String rawUploadToken = tokenCryptoService.generateOpaqueToken();
        Instant expiresAt = now.plusSeconds(recordingProperties.uploadSessionTtlSeconds());

        RecordingEntity entity = new RecordingEntity(
                recordingId,
                org.getId(),
                cmd.callEventId(),
                ownerUserId,
                principal.userId(),
                sourceType,
                cmd.sourceDeviceId(),
                true,
                org.getRecordingConsentNotice(),
                RecordingStatus.PENDING_UPLOAD,
                sanitizedFilename,
                canonicalContentType,
                cmd.sizeBytes(),
                cmd.durationSeconds(),
                normalizedSha256,
                storageObjectKey,
                tokenCryptoService.sha256Hex(rawUploadToken),
                expiresAt,
                RetentionState.ACTIVE,
                now,
                now);
        recordingRepository.save(entity);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "RECORDING_UPLOAD_SESSION_CREATED",
                "Recording",
                recordingId.toString(),
                Map.of(
                        "sourceType", sourceType.name(),
                        "contentType", canonicalContentType,
                        "sizeBytes", cmd.sizeBytes()),
                ipAddress);

        return new UploadSessionView(
                toSingleView(org, principal, entity),
                "/api/v1/recordings/" + recordingId + "/upload?token=" + rawUploadToken,
                rawUploadToken,
                expiresAt);
    }

    @Transactional
    public void uploadAudioBytes(
            AuthenticatedPrincipal principal,
            UUID recordingId,
            String token,
            byte[] content,
            String ipAddress) {
        RecordingEntity entity = loadAuthorizedForMutation(principal, recordingId, false);
        verifyUploadTokenAndState(entity, token);
        audioValidationService.validateUploadedPayload(
                content, entity.getContentType(), entity.getSizeBytes(), entity.getChecksumSha256());

        storagePort.putObject(entity.getStorageObjectKey(), content, entity.getContentType());
        entity.setUpdatedAt(Instant.now());
        recordingRepository.save(entity);

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "RECORDING_PAYLOAD_UPLOADED",
                "Recording",
                recordingId.toString(),
                Map.of("sizeBytes", content.length),
                ipAddress);
    }

    @Transactional
    public RecordingView completeUpload(
            AuthenticatedPrincipal principal, UUID recordingId, String token, String ipAddress) {
        RecordingEntity entity = loadAuthorizedForMutation(principal, recordingId, false);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(entity.getOrganizationId());

        if (entity.getStatus() == RecordingStatus.AVAILABLE) {
            return toSingleView(org, principal, entity);
        }
        verifyUploadTokenAndState(entity, token);

        byte[] storedBytes = storagePort.getObject(entity.getStorageObjectKey());
        audioValidationService.validateUploadedPayload(
                storedBytes, entity.getContentType(), entity.getSizeBytes(), entity.getChecksumSha256());

        Instant now = Instant.now();
        entity.setStatus(RecordingStatus.AVAILABLE);
        entity.setUploadTokenHash(null);
        entity.setUploadTokenExpiresAt(null);
        entity.setRetainUntil(now.plus(Duration.ofDays(org.getRecordingRetentionDays())));
        entity.setUpdatedAt(now);
        recordingRepository.save(entity);

        if (entity.getCallEventId() != null) {
            callEventRepository
                    .findByIdAndOrganizationId(entity.getCallEventId(), org.getId())
                    .ifPresent(call -> {
                        call.setRecordingAvailable(true);
                        call.setUpdatedAt(now);
                        callEventRepository.save(call);
                    });
        }

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "RECORDING_AVAILABLE",
                "Recording",
                recordingId.toString(),
                Map.of(
                        "callEventId", String.valueOf(entity.getCallEventId()),
                        "sizeBytes", entity.getSizeBytes()),
                ipAddress);

        return toSingleView(org, principal, entity);
    }

    @Transactional(readOnly = true)
    public RecordingPageResponse listRecordings(
            AuthenticatedPrincipal principal, RecordingFilter filter, int page, int size) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.RECORDINGS_READ, filter.ownerUserId());
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());

        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        Specification<RecordingEntity> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), org.getId()));
            if (!scope.organizationWide()) {
                predicates.add(root.get("ownerUserId").in(scope.allowedUserIds()));
            }
            if (filter.ownerUserId() != null) {
                predicates.add(cb.equal(root.get("ownerUserId"), filter.ownerUserId()));
            }
            if (filter.callEventId() != null) {
                predicates.add(cb.equal(root.get("callEventId"), filter.callEventId()));
            }
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            } else {
                predicates.add(cb.notEqual(root.get("status"), RecordingStatus.DELETED));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<RecordingEntity> result = recordingRepository.findAll(
                spec, PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));

        List<RecordingEntity> entities = result.getContent();
        boolean maskPhones = tenantAccessService.shouldMaskPhone(org, principal);
        List<RecordingView> items = mapViews(org, entities, maskPhones);
        QuotaSummaryView quota = buildQuotaSummary(org);

        return new RecordingPageResponse(
                items,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                maskPhones,
                quota);
    }

    @Transactional(readOnly = true)
    public RecordingView getRecording(AuthenticatedPrincipal principal, UUID recordingId) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.RECORDINGS_READ, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        RecordingEntity entity = recordingRepository
                .findByIdAndOrganizationId(recordingId, org.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "recording");
        return toSingleView(org, principal, entity);
    }

    @Transactional
    public PlaybackUrlView issuePlaybackUrl(
            AuthenticatedPrincipal principal, UUID recordingId, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.RECORDINGS_PLAY, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        RecordingEntity entity = recordingRepository
                .findByIdAndOrganizationId(recordingId, org.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "recording");

        if (entity.getStatus() != RecordingStatus.AVAILABLE
                || entity.getRetentionState() == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RECORDING_NOT_AVAILABLE",
                    "Recording is not available for playback");
        }

        Instant now = Instant.now();
        String rawToken = tokenCryptoService.generateOpaqueToken();
        Instant expiresAt = now.plusSeconds(recordingProperties.playbackUrlTtlSeconds());
        entity.setPlaybackTokenHash(tokenCryptoService.sha256Hex(rawToken));
        entity.setPlaybackTokenExpiresAt(expiresAt);
        entity.setUpdatedAt(now);
        recordingRepository.save(entity);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "RECORDING_PLAYBACK_URL_ISSUED",
                "Recording",
                recordingId.toString(),
                Map.of("expiresAt", expiresAt.toString()),
                ipAddress);

        return new PlaybackUrlView(
                "/api/v1/recordings/" + recordingId + "/stream?token=" + rawToken,
                entity.getOriginalFilename(),
                entity.getContentType(),
                expiresAt);
    }

    @Transactional(readOnly = true)
    public StreamedRecordingPayload streamRecording(
            AuthenticatedPrincipal principal, UUID recordingId, String token, String ipAddress) {
        ScopeContext scope = tenantAccessService.resolveCrmScope(
                principal, Capability.RECORDINGS_PLAY, null);
        RecordingEntity entity = recordingRepository
                .findByIdAndOrganizationId(recordingId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "recording");

        if (entity.getStatus() != RecordingStatus.AVAILABLE
                || entity.getRetentionState() == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.GONE, "RECORDING_UNAVAILABLE", "Recording artifact is unavailable");
        }
        verifyTokenMatches(
                token,
                entity.getPlaybackTokenHash(),
                entity.getPlaybackTokenExpiresAt(),
                "INVALID_PLAYBACK_TOKEN",
                "Playback link has expired or is invalid");

        byte[] audioBytes = storagePort.getObject(entity.getStorageObjectKey());
        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "RECORDING_ACCESSED",
                "Recording",
                recordingId.toString(),
                Map.of("contentType", entity.getContentType(), "sizeBytes", audioBytes.length),
                ipAddress);

        return new StreamedRecordingPayload(
                audioBytes, entity.getOriginalFilename(), entity.getContentType());
    }

    @Transactional
    public RecordingView updateRetention(
            AuthenticatedPrincipal principal,
            UUID recordingId,
            RetentionState retentionState,
            Instant retainUntil,
            String ipAddress) {
        RecordingEntity entity = loadAuthorizedForMutation(principal, recordingId, true);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(entity.getOrganizationId());

        if (entity.getStatus() == RecordingStatus.DELETED || entity.getRetentionState() == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "RECORDING_ALREADY_PURGED", "Purged recordings cannot change retention");
        }
        if (retentionState == null || retentionState == RetentionState.PURGED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_RETENTION_STATE", "Use DELETE endpoint to purge a recording");
        }

        entity.setRetentionState(retentionState);
        if (retainUntil != null) {
            entity.setRetainUntil(retainUntil);
        }
        entity.setUpdatedAt(Instant.now());
        recordingRepository.save(entity);

        auditService.record(
                org.getId(),
                principal.userId(),
                principal.email(),
                "RECORDING_RETENTION_UPDATED",
                "Recording",
                recordingId.toString(),
                Map.of("retentionState", retentionState.name()),
                ipAddress);

        return toSingleView(org, principal, entity);
    }

    @Transactional
    public void deleteRecording(
            AuthenticatedPrincipal principal, UUID recordingId, String reason, String ipAddress) {
        RecordingEntity entity = loadAuthorizedForMutation(principal, recordingId, true);
        if (entity.getRetentionState() == RetentionState.LEGAL_HOLD) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RECORDING_ON_LEGAL_HOLD",
                    "Recording is under LEGAL_HOLD and cannot be deleted");
        }
        if (entity.getStatus() == RecordingStatus.DELETED) {
            return;
        }

        storagePort.deleteObject(entity.getStorageObjectKey());
        callAiInsightRepository.deleteByOrganizationIdAndRecordingId(entity.getOrganizationId(), recordingId);
        transcriptRepository.deleteByOrganizationIdAndRecordingId(entity.getOrganizationId(), recordingId);

        Instant now = Instant.now();
        entity.setStatus(RecordingStatus.DELETED);
        entity.setRetentionState(RetentionState.PURGED);
        entity.setUploadTokenHash(null);
        entity.setPlaybackTokenHash(null);
        entity.setDeletedAt(now);
        entity.setDeletedByUserId(principal.userId());
        entity.setDeletionReason((reason == null || reason.isBlank()) ? "Deleted by administrator" : reason.trim());
        entity.setUpdatedAt(now);
        recordingRepository.save(entity);

        if (entity.getCallEventId() != null) {
            long remaining = recordingRepository.countByOrganizationIdAndCallEventIdAndStatus(
                    entity.getOrganizationId(), entity.getCallEventId(), RecordingStatus.AVAILABLE);
            if (remaining == 0) {
                callEventRepository
                        .findByIdAndOrganizationId(entity.getCallEventId(), entity.getOrganizationId())
                        .ifPresent(call -> {
                            call.setRecordingAvailable(false);
                            call.setUpdatedAt(now);
                            callEventRepository.save(call);
                        });
            }
        }

        auditService.record(
                entity.getOrganizationId(),
                principal.userId(),
                principal.email(),
                "RECORDING_DELETED",
                "Recording",
                recordingId.toString(),
                Map.of("reason", entity.getDeletionReason()),
                ipAddress);
    }

    @Transactional(readOnly = true)
    public QuotaSummaryView getQuotaSummary(AuthenticatedPrincipal principal) {
        tenantAccessService.resolveCrmScope(principal, Capability.RECORDINGS_READ, null);
        OrganizationEntity org = tenantAccessService.loadActiveOrg(principal.activeOrganizationId());
        return buildQuotaSummary(org);
    }

    private QuotaSummaryView buildQuotaSummary(OrganizationEntity org) {
        long usedBytes = recordingRepository.sumAllocatedBytesByOrganization(org.getId());
        long availableCount = recordingRepository.countByOrganizationIdAndStatus(
                org.getId(), RecordingStatus.AVAILABLE);
        return new QuotaSummaryView(
                usedBytes,
                org.getRecordingStorageQuotaBytes(),
                availableCount,
                org.isRecordingEnabled(),
                org.getRecordingConsentNotice(),
                org.getRecordingRetentionDays());
    }

    private RecordingEntity loadAuthorizedForMutation(
            AuthenticatedPrincipal principal, UUID recordingId, boolean requireDeleteCapability) {
        Capability cap = requireDeleteCapability ? Capability.RECORDINGS_DELETE : Capability.RECORDINGS_READ;
        ScopeContext scope = tenantAccessService.resolveCrmScope(principal, cap, null);
        RecordingEntity entity = recordingRepository
                .findByIdAndOrganizationId(recordingId, principal.activeOrganizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "RECORDING_NOT_FOUND", "Recording not found"));
        if (!requireDeleteCapability) {
            tenantAccessService.enforceOwnerAccess(scope, entity.getOwnerUserId(), "recording");
        }
        return entity;
    }

    private void validateSourceAuthorization(
            AuthenticatedPrincipal principal,
            UUID organizationId,
            UUID ownerUserId,
            RecordingSourceType sourceType,
            UUID sourceDeviceId) {
        if (sourceType == RecordingSourceType.ADMIN_IMPORT
                && !principal.hasCapability(Capability.SETTINGS_MANAGE)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Only Owner or Admin can import recordings via ADMIN_IMPORT");
        }
        if (sourceType == RecordingSourceType.AUTHORIZED_DEVICE_SYNC) {
            if (sourceDeviceId == null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "SOURCE_DEVICE_REQUIRED",
                        "sourceDeviceId is required for AUTHORIZED_DEVICE_SYNC");
            }
            DeviceEntity device = deviceRepository
                    .findByIdAndOrganizationId(sourceDeviceId, organizationId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND, "DEVICE_NOT_FOUND", "Source device not found"));
            if (device.isRevoked()
                    || !device.isRecordingCapable()
                    || !device.getUserId().equals(ownerUserId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "DEVICE_RECORDING_NOT_AUTHORIZED",
                        "Source device is revoked, belongs to another user, or is not recording-capable");
            }
        }
    }

    private static void verifyUploadTokenAndState(RecordingEntity entity, String rawToken) {
        if (entity.getStatus() != RecordingStatus.PENDING_UPLOAD) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_RECORDING_STATE",
                    "Recording upload session is not in PENDING_UPLOAD state");
        }
        verifyTokenMatches(
                rawToken,
                entity.getUploadTokenHash(),
                entity.getUploadTokenExpiresAt(),
                "INVALID_UPLOAD_TOKEN",
                "Upload session token is invalid or expired");
    }

    private static void verifyTokenMatches(
            String rawToken,
            String expectedHash,
            Instant expiresAt,
            String errorCode,
            String message) {
        if (rawToken == null
                || rawToken.isBlank()
                || expectedHash == null
                || expiresAt == null
                || expiresAt.isBefore(Instant.now())) {
            throw new ApiException(HttpStatus.FORBIDDEN, errorCode, message);
        }
        String candidateHash = sha256Hex(rawToken.trim());
        boolean matches = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            throw new ApiException(HttpStatus.FORBIDDEN, errorCode, message);
        }
    }

    private static String sha256Hex(String input) {
        return AudioValidationService.computeSha256Hex(input.getBytes(StandardCharsets.UTF_8));
    }

    private RecordingView toSingleView(
            OrganizationEntity org, AuthenticatedPrincipal principal, RecordingEntity entity) {
        boolean maskPhones = tenantAccessService.shouldMaskPhone(org, principal);
        return mapViews(org, List.of(entity), maskPhones).getFirst();
    }

    private List<RecordingView> mapViews(
            OrganizationEntity org, List<RecordingEntity> entities, boolean maskPhones) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Set<UUID> ownerIds = entities.stream()
                .map(RecordingEntity::getOwnerUserId)
                .collect(Collectors.toSet());
        Map<UUID, UserEntity> users = userRepository.findAllById(ownerIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, u -> u));

        Set<UUID> callIds = entities.stream()
                .map(RecordingEntity::getCallEventId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, CallEventEntity> calls = callIds.isEmpty()
                ? Map.of()
                : callEventRepository.findAllById(callIds).stream()
                        .collect(Collectors.toMap(CallEventEntity::getId, c -> c));

        List<UUID> recIds = entities.stream().map(RecordingEntity::getId).toList();
        Map<UUID, TranscriptionJobEntity> latestJobs = new HashMap<>();
        for (TranscriptionJobEntity job :
                transcriptionJobRepository.findByOrganizationIdAndRecordingIdInOrderByCreatedAtDesc(
                        org.getId(), recIds)) {
            latestJobs.putIfAbsent(job.getRecordingId(), job);
        }
        Set<UUID> transcriptRecordingIds =
                transcriptRepository.findByOrganizationIdAndRecordingIdIn(org.getId(), recIds).stream()
                        .map(TranscriptEntity::getRecordingId)
                        .collect(Collectors.toSet());
        Map<UUID, CallAiInsightEntity> latestInsights = new HashMap<>();
        for (CallAiInsightEntity insight :
                callAiInsightRepository.findByOrganizationIdAndRecordingIdInOrderByCreatedAtDesc(
                        org.getId(), recIds)) {
            latestInsights.putIfAbsent(insight.getRecordingId(), insight);
        }

        return entities.stream()
                .map(rec -> {
                    UserEntity owner = users.get(rec.getOwnerUserId());
                    CallEventEntity call = rec.getCallEventId() != null ? calls.get(rec.getCallEventId()) : null;
                    String phone = call == null
                            ? null
                            : (maskPhones
                                    ? PhoneNumberUtils.maskPhoneNumber(call.getPhoneOriginal())
                                    : call.getPhoneOriginal());
                    TranscriptionJobEntity latestJob = latestJobs.get(rec.getId());
                    CallAiInsightEntity latestInsight = latestInsights.get(rec.getId());
                    return new RecordingView(
                            rec.getId(),
                            rec.getCallEventId(),
                            rec.getOwnerUserId(),
                            owner != null ? owner.getFullName() : "",
                            rec.getSourceType(),
                            rec.getSourceDeviceId(),
                            rec.isConsentAttested(),
                            rec.getConsentNoticeSnapshot(),
                            rec.getStatus(),
                            rec.getOriginalFilename(),
                            rec.getContentType(),
                            rec.getSizeBytes(),
                            rec.getDurationSeconds(),
                            rec.getChecksumSha256(),
                            rec.getRetentionState(),
                            rec.getRetainUntil(),
                            call != null ? call.getCallType().name() : null,
                            phone,
                            call != null ? call.getContactNameSnapshot() : null,
                            call != null ? call.getEventTimestamp() : null,
                            latestJob != null ? latestJob.getId() : null,
                            latestJob != null ? latestJob.getStatus().name() : null,
                            transcriptRecordingIds.contains(rec.getId()),
                            latestInsight != null ? latestInsight.getScore() : null,
                            latestInsight != null ? latestInsight.getStatus().name() : null,
                            rec.getCreatedAt(),
                            rec.getUpdatedAt());
                })
                .toList();
    }

    private static String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot >= 0 && dot < filename.length() - 1
                ? filename.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "bin";
    }

    public record CreateUploadSessionCommand(
            UUID callEventId,
            UUID ownerUserId,
            RecordingSourceType sourceType,
            UUID sourceDeviceId,
            Boolean consentAttested,
            String filename,
            String contentType,
            long sizeBytes,
            Integer durationSeconds,
            String checksumSha256) {}

    public record RecordingFilter(
            UUID ownerUserId,
            UUID callEventId,
            RecordingStatus status) {}

    public record UploadSessionView(
            RecordingView recording,
            String uploadUrl,
            String uploadToken,
            Instant expiresAt) {}

    public record PlaybackUrlView(
            String playbackUrl,
            String filename,
            String contentType,
            Instant expiresAt) {}

    public record StreamedRecordingPayload(
            byte[] bytes,
            String filename,
            String contentType) {}

    public record QuotaSummaryView(
            long usedBytes,
            long quotaBytes,
            long availableCount,
            boolean recordingEnabled,
            String recordingConsentNotice,
            int retentionDays) {}

    public record RecordingView(
            UUID id,
            UUID callEventId,
            UUID ownerUserId,
            String ownerName,
            RecordingSourceType sourceType,
            UUID sourceDeviceId,
            boolean consentAttested,
            String consentNoticeSnapshot,
            RecordingStatus status,
            String originalFilename,
            String contentType,
            long sizeBytes,
            Integer durationSeconds,
            String checksumSha256,
            RetentionState retentionState,
            Instant retainUntil,
            String callType,
            String phoneNumber,
            String contactName,
            Instant callTimestamp,
            UUID latestTranscriptionJobId,
            String latestTranscriptionStatus,
            boolean transcriptAvailable,
            Integer aiScore,
            String aiInsightStatus,
            Instant createdAt,
            Instant updatedAt) {}

    public record RecordingPageResponse(
            List<RecordingView> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean phoneMaskingApplied,
            QuotaSummaryView quota) {}
}
