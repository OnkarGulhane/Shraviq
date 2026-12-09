package com.callos.android.domain

import com.callos.android.data.local.PendingCallEventEntity
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class RawAndroidCallRecord(
    val systemCallLogId: Long,
    val androidCallType: Int,
    val phoneNumber: String?,
    val timestampEpochMs: Long,
    val durationSeconds: Int,
    val simAccountLabel: String?,
)

object CallEventMapper {
    // Matches android.provider.CallLog.Calls constants without binding tests to Android framework stubs.
    const val ANDROID_INCOMING_TYPE = 1
    const val ANDROID_OUTGOING_TYPE = 2
    const val ANDROID_MISSED_TYPE = 3
    const val ANDROID_VOICEMAIL_TYPE = 4
    const val ANDROID_REJECTED_TYPE = 5
    const val ANDROID_BLOCKED_TYPE = 6

    fun mapAndroidCallType(androidType: Int): String =
        when (androidType) {
            ANDROID_INCOMING_TYPE -> "INCOMING"
            ANDROID_OUTGOING_TYPE -> "OUTGOING"
            ANDROID_MISSED_TYPE -> "MISSED"
            ANDROID_REJECTED_TYPE -> "REJECTED"
            ANDROID_BLOCKED_TYPE -> "BLOCKED"
            else -> "UNKNOWN"
        }

    fun buildDeterministicEventUuid(systemCallLogId: Long, timestampEpochMs: Long): String {
        val key = "callos-log:$systemCallLogId:$timestampEpochMs"
        return UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString()
    }

    fun mapToEntity(
        raw: RawAndroidCallRecord,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PendingCallEventEntity {
        val instant = Instant.ofEpochMilli(raw.timestampEpochMs)
        val offset = zoneId.rules.getOffset(instant).id
        val normalizedPhone = raw.phoneNumber?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown"
        val logKey = "${raw.systemCallLogId}:${raw.timestampEpochMs}"
        val duration = raw.durationSeconds.coerceAtLeast(0)

        return PendingCallEventEntity(
            clientEventUuid = buildDeterministicEventUuid(raw.systemCallLogId, raw.timestampEpochMs),
            systemCallLogKey = logKey,
            callType = mapAndroidCallType(raw.androidCallType),
            phoneOriginal = normalizedPhone.take(64),
            eventTimestampIso = DateTimeFormatter.ISO_INSTANT.format(instant),
            deviceTimezoneOffset = offset.take(16),
            durationSeconds = duration,
            simSource = raw.simAccountLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(64),
            syncSource = "ANDROID_COMPANION",
            schemaVersion = "1.0",
            syncState = PendingCallEventEntity.STATE_PENDING,
        )
    }
}
