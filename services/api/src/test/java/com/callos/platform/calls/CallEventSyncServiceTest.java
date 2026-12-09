package com.callos.platform.calls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.callos.platform.audit.AuditService;
import com.callos.platform.device.DeviceEntity;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.security.DevicePrincipal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class CallEventSyncServiceTest {

    private final CallEventRepository callEventRepository = mock(CallEventRepository.class);
    private final DeviceRepository deviceRepository = mock(DeviceRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);

    @Test
    void validatesPerItemFieldsAndHandlesIdempotentDuplicates() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        UUID orgId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        DevicePrincipal device = new DevicePrincipal(deviceId, orgId, userId, "app-dev-1");

        UUID dupUuid = UUID.randomUUID();
        UUID newUuid = UUID.randomUUID();
        UUID existingCallId = UUID.randomUUID();

        CallEventEntity existing = new CallEventEntity(
                existingCallId, orgId, deviceId, userId, dupUuid, CallType.INCOMING,
                "9876543210", "+919876543210", Instant.now().minusSeconds(120),
                "+05:30", 30, "SIM 1", "ANDROID_WORKMANAGER", "1.0", Instant.now(), Instant.now(), Instant.now());

        when(callEventRepository.findByOrganizationIdAndDeviceIdAndClientEventUuid(orgId, deviceId, dupUuid))
                .thenReturn(Optional.of(existing));
        when(callEventRepository.findByOrganizationIdAndDeviceIdAndClientEventUuid(orgId, deviceId, newUuid))
                .thenReturn(Optional.empty());
        when(deviceRepository.findByIdAndOrganizationId(deviceId, orgId))
                .thenReturn(Optional.of(new DeviceEntity(
                        deviceId, orgId, userId, "app-dev-1", "Pixel", "14", "1.0.0", false, null, "ACTIVE", Instant.now(), Instant.now())));

        CallEventSyncService service =
                new CallEventSyncService(callEventRepository, deviceRepository, auditService, txManager);

        CallEventSyncService.SyncBatchResult result = service.syncBatch(
                device,
                List.of(
                        new CallEventSyncService.SyncCallEventItem(
                                newUuid, CallType.OUTGOING, "9876543210", Instant.now().minusSeconds(60),
                                "+05:30", 42, "SIM 1", "ANDROID_WORKMANAGER", "1.0"),
                        new CallEventSyncService.SyncCallEventItem(
                                dupUuid, CallType.INCOMING, "9876543210", Instant.now().minusSeconds(120),
                                "+05:30", 30, "SIM 1", "ANDROID_WORKMANAGER", "1.0"),
                        new CallEventSyncService.SyncCallEventItem(
                                UUID.randomUUID(), CallType.MISSED, "9876543210", Instant.now().minusSeconds(30),
                                "+05:30", -5, "SIM 1", "ANDROID_WORKMANAGER", "1.0")),
                "1.1.1.1");

        assertThat(result.acceptedCount()).isEqualTo(1);
        assertThat(result.duplicateCount()).isEqualTo(1);
        assertThat(result.rejectedCount()).isEqualTo(1);
        assertThat(result.results().get(1).callEventId()).isEqualTo(existingCallId);
        assertThat(result.results().get(2).errorCode()).isEqualTo("INVALID_DURATION");
    }
}
