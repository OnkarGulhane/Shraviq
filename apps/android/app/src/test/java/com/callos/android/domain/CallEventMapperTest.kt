package com.callos.android.domain

import com.callos.android.data.local.PendingCallEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.ZoneOffset

class CallEventMapperTest {

    @Test
    fun mapsAndroidCallTypesDeterministicallyAndPreservesUnknownPhoneFallback() {
        assertEquals("INCOMING", CallEventMapper.mapAndroidCallType(CallEventMapper.ANDROID_INCOMING_TYPE))
        assertEquals("OUTGOING", CallEventMapper.mapAndroidCallType(CallEventMapper.ANDROID_OUTGOING_TYPE))
        assertEquals("MISSED", CallEventMapper.mapAndroidCallType(CallEventMapper.ANDROID_MISSED_TYPE))
        assertEquals("REJECTED", CallEventMapper.mapAndroidCallType(CallEventMapper.ANDROID_REJECTED_TYPE))
        assertEquals("BLOCKED", CallEventMapper.mapAndroidCallType(CallEventMapper.ANDROID_BLOCKED_TYPE))
        assertEquals("UNKNOWN", CallEventMapper.mapAndroidCallType(99))

        val entity = CallEventMapper.mapToEntity(
            RawAndroidCallRecord(
                systemCallLogId = 42L,
                androidCallType = CallEventMapper.ANDROID_MISSED_TYPE,
                phoneNumber = "   ",
                timestampEpochMs = 1_765_276_500_000L,
                durationSeconds = -5,
                simAccountLabel = "SIM1",
            ),
            zoneId = ZoneOffset.UTC,
        )

        assertEquals("MISSED", entity.callType)
        assertEquals("Unknown", entity.phoneOriginal)
        assertEquals(0, entity.durationSeconds)
        assertEquals("SIM1", entity.simSource)
        assertEquals(PendingCallEventEntity.STATE_PENDING, entity.syncState)
    }

    @Test
    fun generatesSameDeterministicUuidAcrossReReads() {
        val uuidA = CallEventMapper.buildDeterministicEventUuid(101L, 1_765_276_500_000L)
        val uuidB = CallEventMapper.buildDeterministicEventUuid(101L, 1_765_276_500_000L)
        val uuidDifferent = CallEventMapper.buildDeterministicEventUuid(102L, 1_765_276_500_000L)

        assertEquals(uuidA, uuidB)
        assertNotEquals(uuidA, uuidDifferent)
    }
}
