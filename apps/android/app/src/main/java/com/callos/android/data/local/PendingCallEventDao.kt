package com.callos.android.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface PendingCallEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoreDuplicates(events: List<PendingCallEventEntity>)

    @Query(
        "SELECT * FROM pending_call_events " +
            "WHERE syncState = 'PENDING' " +
            "ORDER BY createdAtEpochMs ASC " +
            "LIMIT :limit",
    )
    suspend fun findPendingBatch(limit: Int): List<PendingCallEventEntity>

    @Query("SELECT COUNT(*) FROM pending_call_events WHERE syncState = 'PENDING'")
    suspend fun countPending(): Int

    @Query("SELECT COUNT(*) FROM pending_call_events WHERE syncState = 'SYNCED'")
    suspend fun countSynced(): Int

    @Query(
        "UPDATE pending_call_events " +
            "SET syncState = :syncState, lastError = :lastError, retryCount = retryCount + 1 " +
            "WHERE clientEventUuid = :clientEventUuid",
    )
    suspend fun updateSyncResult(
        clientEventUuid: String,
        syncState: String,
        lastError: String?,
    )
}
