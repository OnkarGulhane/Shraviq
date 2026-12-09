package com.callos.android.domain

import com.callos.android.data.local.PendingCallEventDao
import com.callos.android.data.local.PendingCallEventEntity
import com.callos.android.data.remote.CallosApiService
import com.callos.android.data.remote.DeviceSyncStatusRequestDto
import com.callos.android.data.remote.PairDeviceRequestDto
import com.callos.android.data.remote.SyncBatchRequestDto
import com.callos.android.data.remote.SyncEventDto
import com.callos.android.data.security.DeviceCredentialStore
import com.callos.android.data.security.EnrolledDeviceSession
import java.io.IOException

sealed class SyncOutcome {
    data class Success(
        val syncedNow: Int,
        val remainingPending: Int,
    ) : SyncOutcome()

    data object NotEnrolled : SyncOutcome()
    data class PermissionMissing(val message: String) : SyncOutcome()
    data class DeviceRevoked(val reason: String) : SyncOutcome()
    data class RetryableError(val message: String) : SyncOutcome()
}

data class DeviceHardwareMetadata(
    val model: String,
    val osVersion: String,
    val appVersion: String,
    val capability: RecordingCapabilityStatus,
)

class CallSyncRepository(
    private val credentialStore: DeviceCredentialStore,
    private val dao: PendingCallEventDao,
    private val callLogReader: CallLogReader,
    private val apiFactory: (String) -> CallosApiService,
) {

    suspend fun pairDevice(
        apiBaseUrl: String,
        pairingToken: String,
        hardware: DeviceHardwareMetadata,
    ): Result<EnrolledDeviceSession> {
        val cleanedToken = pairingToken.trim()
        if (cleanedToken.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pairing code is required"))
        }

        credentialStore.setApiBaseUrl(apiBaseUrl)
        val service = apiFactory(credentialStore.getApiBaseUrl())
        val appDeviceId = credentialStore.getOrCreateAppDeviceId()

        return try {
            val response = service.pairDevice(
                PairDeviceRequestDto(
                    pairingToken = cleanedToken,
                    appDeviceId = appDeviceId,
                    model = hardware.model,
                    osVersion = hardware.osVersion,
                    appVersion = hardware.appVersion,
                    recordingCapable = hardware.capability.recordingCapable,
                    capabilityNotes = hardware.capability.capabilityNotes,
                ),
            )

            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException("Pairing failed with HTTP ${response.code()}"),
                )
            }

            val body = response.body()
                ?: return Result.failure(IllegalStateException("Empty pairing response"))

            val session = EnrolledDeviceSession(
                deviceId = body.deviceId,
                organizationId = body.organizationId,
                organizationName = body.organizationName,
                organizationCode = body.organizationCode,
                userId = body.userId,
                employeeName = body.employeeName,
                deviceToken = body.deviceToken,
                expiresAt = body.expiresAt,
            )
            credentialStore.saveCredential(session)
            Result.success(session)
        } catch (ex: IOException) {
            Result.failure(ex)
        }
    }

    suspend fun syncPendingAndRecentCalls(
        hardware: DeviceHardwareMetadata,
        lookbackWindowMs: Long = DEFAULT_LOOKBACK_WINDOW_MS,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): SyncOutcome {
        val session = credentialStore.getCredential() ?: return SyncOutcome.NotEnrolled
        val service = apiFactory(credentialStore.getApiBaseUrl())
        val authHeader = "Bearer ${session.deviceToken}"

        if (!callLogReader.hasCallLogPermission()) {
            reportSyncStatusSafe(
                service = service,
                authHeader = authHeader,
                hardware = hardware,
                errorCategory = "PERMISSION_DENIED",
                errorMessage = "READ_CALL_LOG permission missing on Android device",
            )
            return SyncOutcome.PermissionMissing("READ_CALL_LOG permission is not granted")
        }

        val recentRaw = callLogReader.readRecentCalls(
            sinceEpochMs = nowEpochMs - lookbackWindowMs,
            limit = 200,
        )
        if (recentRaw.isNotEmpty()) {
            dao.insertAllIgnoreDuplicates(recentRaw.map { CallEventMapper.mapToEntity(it) })
        }

        var totalSynced = 0
        while (true) {
            val pendingBatch = dao.findPendingBatch(BATCH_SIZE)
            if (pendingBatch.isEmpty()) break

            val response = try {
                service.syncCallEvents(
                    authorization = authHeader,
                    body = SyncBatchRequestDto(
                        events = pendingBatch.map {
                            SyncEventDto(
                                clientEventUuid = it.clientEventUuid,
                                callType = it.callType,
                                phoneOriginal = it.phoneOriginal,
                                eventTimestamp = it.eventTimestampIso,
                                deviceTimezoneOffset = it.deviceTimezoneOffset,
                                durationSeconds = it.durationSeconds,
                                simSource = it.simSource,
                                syncSource = it.syncSource,
                                schemaVersion = it.schemaVersion,
                            )
                        },
                    ),
                )
            } catch (ex: IOException) {
                return SyncOutcome.RetryableError(ex.message ?: "Network error during sync")
            }

            if (response.code() == 401 || response.code() == 403) {
                val reason = "Device credential rejected or revoked (HTTP ${response.code()}). Re-pair required."
                credentialStore.clearCredential(reason)
                return SyncOutcome.DeviceRevoked(reason)
            }

            if (!response.isSuccessful) {
                return SyncOutcome.RetryableError("Server returned HTTP ${response.code()}")
            }

            val body = response.body()
                ?: return SyncOutcome.RetryableError("Empty response from sync endpoint")

            for (item in body.results) {
                when (item.status) {
                    "ACCEPTED", "DUPLICATE_ACKNOWLEDGED" -> {
                        dao.updateSyncResult(
                            clientEventUuid = item.clientEventUuid,
                            syncState = PendingCallEventEntity.STATE_SYNCED,
                            lastError = null,
                        )
                        totalSynced++
                    }

                    else -> {
                        dao.updateSyncResult(
                            clientEventUuid = item.clientEventUuid,
                            syncState = PendingCallEventEntity.STATE_REJECTED,
                            lastError = "${item.errorCode ?: "REJECTED"}: ${item.errorMessage ?: "Invalid payload"}",
                        )
                    }
                }
            }
        }

        reportSyncStatusSafe(
            service = service,
            authHeader = authHeader,
            hardware = hardware,
            errorCategory = null,
            errorMessage = null,
        )

        return SyncOutcome.Success(
            syncedNow = totalSynced,
            remainingPending = dao.countPending(),
        )
    }

    private suspend fun reportSyncStatusSafe(
        service: CallosApiService,
        authHeader: String,
        hardware: DeviceHardwareMetadata,
        errorCategory: String?,
        errorMessage: String?,
    ) {
        try {
            service.updateSyncStatus(
                authorization = authHeader,
                body = DeviceSyncStatusRequestDto(
                    recordingCapable = hardware.capability.recordingCapable,
                    capabilityNotes = hardware.capability.capabilityNotes,
                    appVersion = hardware.appVersion,
                    osVersion = hardware.osVersion,
                    errorCategory = errorCategory,
                    errorMessage = errorMessage,
                ),
            )
        } catch (_: Exception) {
            // Best-effort diagnostics should not block queue progress.
        }
    }

    companion object {
        private const val BATCH_SIZE = 50
        const val DEFAULT_LOOKBACK_WINDOW_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
