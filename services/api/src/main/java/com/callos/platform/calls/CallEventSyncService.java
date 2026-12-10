package com.callos.platform.calls;

import com.callos.platform.audit.AuditService;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.events.PlatformBusinessEvent;
import com.callos.platform.events.PlatformEventPublisher;
import com.callos.platform.security.DevicePrincipal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Processes idempotent batch call-event synchronization from enrolled Android devices
 * (DEV-009, DEV-010, UC-04, DATA-007).
 */
@Service
public class CallEventSyncService {

    private static final Duration MAX_FUTURE_SKEW = Duration.ofHours(24);

    private final CallEventRepository callEventRepository;
    private final DeviceRepository deviceRepository;
    private final AuditService auditService;
    private final TransactionTemplate requiresNewTx;
    private final CallContactMatcher contactMatcher;
    private final PlatformEventPublisher eventPublisher;

    public CallEventSyncService(
            CallEventRepository callEventRepository,
            DeviceRepository deviceRepository,
            AuditService auditService,
            PlatformTransactionManager transactionManager) {
        this(callEventRepository, deviceRepository, auditService, transactionManager, null, PlatformEventPublisher.noop());
    }

    public CallEventSyncService(
            CallEventRepository callEventRepository,
            DeviceRepository deviceRepository,
            AuditService auditService,
            PlatformTransactionManager transactionManager,
            CallContactMatcher contactMatcher) {
        this(
                callEventRepository,
                deviceRepository,
                auditService,
                transactionManager,
                contactMatcher,
                PlatformEventPublisher.noop());
    }

    @Autowired
    public CallEventSyncService(
            CallEventRepository callEventRepository,
            DeviceRepository deviceRepository,
            AuditService auditService,
            PlatformTransactionManager transactionManager,
            CallContactMatcher contactMatcher,
            PlatformEventPublisher eventPublisher) {
        this.callEventRepository = callEventRepository;
        this.deviceRepository = deviceRepository;
        this.auditService = auditService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.contactMatcher = contactMatcher;
        this.eventPublisher = eventPublisher != null ? eventPublisher : PlatformEventPublisher.noop();
    }

    public SyncBatchResult syncBatch(
            DevicePrincipal devicePrincipal, List<SyncCallEventItem> items, String ipAddress) {
        Instant now = Instant.now();
        List<SyncItemResult> results = new ArrayList<>(items.size());
        int accepted = 0;
        int duplicates = 0;
        int rejected = 0;

        for (SyncCallEventItem item : items) {
            SyncItemResult itemResult = syncSingleItem(devicePrincipal, item, now);
            results.add(itemResult);
            switch (itemResult.status()) {
                case ACCEPTED -> accepted++;
                case DUPLICATE_ACKNOWLEDGED -> duplicates++;
                case REJECTED -> rejected++;
            }
        }

        updateDeviceSyncTimestamps(devicePrincipal, accepted, duplicates, rejected, now);

        if (accepted > 0) {
            auditService.record(
                    devicePrincipal.organizationId(),
                    devicePrincipal.userId(),
                    null,
                    "CALL_EVENTS_SYNCED",
                    "Device",
                    devicePrincipal.deviceId().toString(),
                    Map.of(
                            "accepted", accepted,
                            "duplicates", duplicates,
                            "rejected", rejected),
                    ipAddress);
        }

        return new SyncBatchResult(accepted, duplicates, rejected, results);
    }

    private SyncItemResult syncSingleItem(
            DevicePrincipal device, SyncCallEventItem item, Instant now) {
        if (item == null || item.clientEventUuid() == null) {
            return new SyncItemResult(
                    null, SyncItemStatus.REJECTED, null, "MISSING_EVENT_UUID", "clientEventUuid is required");
        }
        if (item.callType() == null) {
            return new SyncItemResult(
                    item.clientEventUuid(),
                    SyncItemStatus.REJECTED,
                    null,
                    "MISSING_CALL_TYPE",
                    "callType is required");
        }
        if (item.phoneOriginal() == null || item.phoneOriginal().isBlank()) {
            return new SyncItemResult(
                    item.clientEventUuid(),
                    SyncItemStatus.REJECTED,
                    null,
                    "MISSING_PHONE_NUMBER",
                    "phoneOriginal is required");
        }
        if (item.eventTimestamp() == null
                || item.eventTimestamp().isAfter(now.plus(MAX_FUTURE_SKEW))) {
            return new SyncItemResult(
                    item.clientEventUuid(),
                    SyncItemStatus.REJECTED,
                    null,
                    "INVALID_TIMESTAMP",
                    "eventTimestamp is missing or too far in the future");
        }
        if (item.durationSeconds() != null && item.durationSeconds() < 0) {
            return new SyncItemResult(
                    item.clientEventUuid(),
                    SyncItemStatus.REJECTED,
                    null,
                    "INVALID_DURATION",
                    "durationSeconds cannot be negative");
        }

        try {
            return requiresNewTx.execute(status -> {
                Optional<CallEventEntity> existing =
                        callEventRepository.findByOrganizationIdAndDeviceIdAndClientEventUuid(
                                device.organizationId(), device.deviceId(), item.clientEventUuid());
                if (existing.isPresent()) {
                    return new SyncItemResult(
                            item.clientEventUuid(),
                            SyncItemStatus.DUPLICATE_ACKNOWLEDGED,
                            existing.get().getId(),
                            null,
                            null);
                }

                String rawPhone = truncate(item.phoneOriginal().trim(), 64);
                String normalizedPhone = PhoneNumberUtils.normalizeToE164(rawPhone);
                String syncSource = (item.syncSource() == null || item.syncSource().isBlank())
                        ? "ANDROID_WORKMANAGER"
                        : truncate(item.syncSource().trim(), 32);
                String schemaVersion = (item.schemaVersion() == null || item.schemaVersion().isBlank())
                        ? "1.0"
                        : truncate(item.schemaVersion().trim(), 16);

                CallEventEntity entity = new CallEventEntity(
                        UUID.randomUUID(),
                        device.organizationId(),
                        device.deviceId(),
                        device.userId(),
                        item.clientEventUuid(),
                        item.callType(),
                        rawPhone,
                        normalizedPhone,
                        item.eventTimestamp(),
                        trimToNull(item.deviceTimezoneOffset(), 16),
                        item.durationSeconds(),
                        trimToNull(item.simSource(), 64),
                        syncSource,
                        schemaVersion,
                        now,
                        now,
                        now);
                if (contactMatcher != null && normalizedPhone != null) {
                    contactMatcher.findMatchForPhone(device.organizationId(), normalizedPhone)
                            .ifPresent(match -> {
                                entity.setContactId(match.contactId());
                                entity.setContactNameSnapshot(truncate(match.fullName(), 160));
                                entity.setLeadStatus(truncate(match.leadStatus(), 64));
                            });
                }
                callEventRepository.saveAndFlush(entity);

                eventPublisher.publish(new PlatformBusinessEvent(
                        device.organizationId(),
                        "call.created",
                        "CallEvent",
                        entity.getId(),
                        device.userId(),
                        Map.of(
                                "callEventId", entity.getId().toString(),
                                "callType", entity.getCallType().name(),
                                "durationSeconds", entity.getDurationSeconds() != null ? entity.getDurationSeconds() : 0,
                                "deviceId", device.deviceId().toString(),
                                "employeeUserId", device.userId().toString(),
                                "eventTimestamp", entity.getEventTimestamp().toString()),
                        now));

                return new SyncItemResult(
                        item.clientEventUuid(),
                        SyncItemStatus.ACCEPTED,
                        entity.getId(),
                        null,
                        null);
            });
        } catch (DataIntegrityViolationException ex) {
            Optional<CallEventEntity> existing =
                    callEventRepository.findByOrganizationIdAndDeviceIdAndClientEventUuid(
                            device.organizationId(), device.deviceId(), item.clientEventUuid());
            return new SyncItemResult(
                    item.clientEventUuid(),
                    SyncItemStatus.DUPLICATE_ACKNOWLEDGED,
                    existing.map(CallEventEntity::getId).orElse(null),
                    null,
                    null);
        }
    }

    private void updateDeviceSyncTimestamps(
            DevicePrincipal devicePrincipal, int accepted, int duplicates, int rejected, Instant now) {
        requiresNewTx.executeWithoutResult(status -> {
            Optional<DeviceEntity> maybeDevice = deviceRepository.findByIdAndOrganizationId(
                    devicePrincipal.deviceId(), devicePrincipal.organizationId());
            if (maybeDevice.isEmpty()) {
                return;
            }
            DeviceEntity device = maybeDevice.get();
            device.setLastSeenAt(now);
            if (accepted > 0 || duplicates > 0) {
                device.setLastSyncAt(now);
                device.setLastSyncErrorCategory(null);
                device.setLastSyncErrorMessage(null);
            } else if (rejected > 0) {
                device.setLastSyncErrorCategory("VALIDATION_REJECTED");
                device.setLastSyncErrorMessage("All submitted events failed item validation");
            }
            device.setUpdatedAt(now);
            deviceRepository.save(device);
        });
    }

    private static String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private static String trimToNull(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : truncate(trimmed, maxLen);
    }

    public enum SyncItemStatus {
        ACCEPTED,
        DUPLICATE_ACKNOWLEDGED,
        REJECTED
    }

    public record SyncCallEventItem(
            UUID clientEventUuid,
            CallType callType,
            String phoneOriginal,
            Instant eventTimestamp,
            String deviceTimezoneOffset,
            Integer durationSeconds,
            String simSource,
            String syncSource,
            String schemaVersion) {}

    public record SyncItemResult(
            UUID clientEventUuid,
            SyncItemStatus status,
            UUID callEventId,
            String errorCode,
            String errorMessage) {}

    public record SyncBatchResult(
            int acceptedCount,
            int duplicateCount,
            int rejectedCount,
            List<SyncItemResult> results) {}
}
