package com.callos.android.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pending_call_events",
    indices = [
        Index(value = ["systemCallLogKey"], unique = true),
        Index(value = ["syncState"]),
    ],
)
data class PendingCallEventEntity(
    @PrimaryKey val clientEventUuid: String,
    val systemCallLogKey: String,
    val callType: String,
    val phoneOriginal: String,
    val eventTimestampIso: String,
    val deviceTimezoneOffset: String,
    val durationSeconds: Int,
    val simSource: String?,
    val syncSource: String = "ANDROID_COMPANION",
    val schemaVersion: String = "1.0",
    val syncState: String = STATE_PENDING,
    val retryCount: Int = 0,
    val lastError: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
) {
    companion object {
        const val STATE_PENDING = "PENDING"
        const val STATE_SYNCED = "SYNCED"
        const val STATE_REJECTED = "REJECTED"
    }
}
