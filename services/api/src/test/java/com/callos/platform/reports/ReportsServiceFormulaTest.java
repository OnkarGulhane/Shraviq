package com.callos.platform.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.callos.platform.calls.CallEventEntity;
import com.callos.platform.calls.CallEventRepository;
import com.callos.platform.calls.CallType;
import com.callos.platform.device.DeviceRepository;
import com.callos.platform.identity.UserRepository;
import com.callos.platform.organization.OrganizationEntity;
import com.callos.platform.security.TenantAccessService;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReportsServiceFormulaTest {

    private final ReportsService service = new ReportsService(
            mock(CallEventRepository.class),
            mock(ExcludedPhoneNumberService.class),
            mock(TenantAccessService.class),
            mock(UserRepository.class),
            mock(DeviceRepository.class));

    @Test
    void evaluatesApprovedTbd007MetricsAndOrgTimezoneWorkingHoursFixtures() {
        UUID orgId = UUID.randomUUID();
        UUID deviceId = UUID.randomUUID();
        UUID empId = UUID.randomUUID();
        UUID sharedContactId = UUID.randomUUID();

        OrganizationEntity org = new OrganizationEntity(
                orgId, "ORG-FIX1", "Acme", "Asia/Kolkata", "en-IN", "INR",
                LocalTime.of(9, 30), LocalTime.of(18, 30), 60, false, "ACTIVE", Instant.now(), Instant.now());
        ZoneId ist = ZoneId.of("Asia/Kolkata");

        // Call 1: 10:00 IST MISSED from Client A, later followed up by Call 2 connected -> NOT never-attended
        Instant t1 = ZonedDateTime.of(2026, 12, 9, 10, 0, 0, 0, ist).toInstant();
        CallEventEntity c1 = call(orgId, deviceId, empId, CallType.MISSED, "9876543210", "+919876543210", t1, 0, sharedContactId);

        // Call 2: 11:00 IST OUTGOING 120s connected on Client A's SECOND phone number -> same contact => 1 unique client
        Instant t2 = ZonedDateTime.of(2026, 12, 9, 11, 0, 0, 0, ist).toInstant();
        CallEventEntity c2 = call(orgId, deviceId, empId, CallType.OUTGOING, "9876500001", "+919876500001", t2, 120, sharedContactId);

        // Call 3: 19:00 IST (outside 09:30..18:30 shift) MISSED from Client B with no subsequent connected call -> Never Attended
        Instant t3 = ZonedDateTime.of(2026, 12, 9, 19, 0, 0, 0, ist).toInstant();
        CallEventEntity c3 = call(orgId, deviceId, empId, CallType.MISSED, "9911223344", "+919911223344", t3, 0, null);

        // Call 4: 15:00 IST OUTGOING 0s from Client C -> Not Picked Up by Client
        Instant t4 = ZonedDateTime.of(2026, 12, 9, 15, 0, 0, 0, ist).toInstant();
        CallEventEntity c4 = call(orgId, deviceId, empId, CallType.OUTGOING, "9988776655", "+919988776655", t4, 0, null);

        // Call 5: 16:00 IST INCOMING 60s connected from Client C -> Connected #2
        Instant t5 = ZonedDateTime.of(2026, 12, 9, 16, 0, 0, 0, ist).toInstant();
        CallEventEntity c5 = call(orgId, deviceId, empId, CallType.INCOMING, "9988776655", "+919988776655", t5, 60, null);

        ReportsService.AggregateMetrics metrics =
                service.computeAggregateMetrics(List.of(c1, c2, c3, c4, c5), org, ist);

        assertThat(metrics.totalCalls()).isEqualTo(5);
        assertThat(metrics.connectedCalls()).isEqualTo(2);
        assertThat(metrics.avgConnectedDurationSeconds()).isEqualTo(90); // (120 + 60) / 2
        assertThat(metrics.neverAttendedCount()).isEqualTo(1); // Only c3 (c1 had c2 connected afterwards)
        assertThat(metrics.notPickedUpByClientCount()).isEqualTo(1); // Only c4 (OUTGOING 0s)
        assertThat(metrics.uniqueClients()).isEqualTo(3); // Client A (shared contactId), Client B, Client C
        assertThat(metrics.workingHoursCalls()).isEqualTo(4); // t1, t2, t4, t5
        assertThat(metrics.nonWorkingHoursCalls()).isEqualTo(1); // t3
    }

    private CallEventEntity call(
            UUID orgId,
            UUID deviceId,
            UUID empId,
            CallType type,
            String phoneOrig,
            String phoneNorm,
            Instant ts,
            int dur,
            UUID contactId) {
        CallEventEntity entity = new CallEventEntity(
                UUID.randomUUID(), orgId, deviceId, empId, UUID.randomUUID(), type,
                phoneOrig, phoneNorm, ts, "+05:30", dur, "SIM1", "ANDROID", "1.0", ts, ts, ts);
        entity.setContactId(contactId);
        return entity;
    }
}
