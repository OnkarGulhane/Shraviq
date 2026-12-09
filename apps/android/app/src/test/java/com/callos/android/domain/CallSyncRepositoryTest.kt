package com.callos.android.domain

import com.callos.android.data.local.PendingCallEventDao
import com.callos.android.data.local.PendingCallEventEntity
import com.callos.android.data.remote.CallosApiService
import com.callos.android.data.remote.DeviceSyncStatusRequestDto
import com.callos.android.data.remote.PairDeviceRequestDto
import com.callos.android.data.remote.PairDeviceResponseDto
import com.callos.android.data.remote.SyncBatchRequestDto
import com.callos.android.data.remote.SyncBatchResponseDto
import com.callos.android.data.remote.SyncItemResultDto
import com.callos.android.data.security.DeviceCredentialStore
import com.callos.android.data.security.EnrolledDeviceSession
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class CallSyncRepositoryTest {

    private val defaultHardware = DeviceHardwareMetadata(
        model = "Pixel 8",
        osVersion = "15 (API 35)",
        appVersion = "1.0.0",
        capability = RecordingCapabilityStatus(
            recordingCapable = false,
            statusLabel = DeviceCapabilityChecker.LABEL_METADATA_ONLY,
            capabilityNotes = "Metadata capture only",
        ),
    )

    @Test
    fun pairAndSyncOfflineQueueWithIdempotentDuplicateAck() = runTest {
        val store = InMemoryCredentialStore()
        val dao = InMemoryPendingDao()
        val fakeApi = FakeCallosApiService(
            pairHandler = { req ->
                assertEquals("PAIR-123456", req.pairingToken)
                Response.success(
                    PairDeviceResponseDto(
                        deviceId = "dev-1",
                        organizationId = "org-1",
                        organizationName = "Acme Sales",
                        organizationCode = "ORG-ACME",
                        userId = "emp-1",
                        employeeName = "Riya Rep",
                        deviceToken = "dev_secret_token",
                        expiresAt = "2027-01-01T00:00:00Z",
                    ),
                )
            },
            syncHandler = { auth, body ->
                assertEquals("Bearer dev_secret_token", auth)
                assertEquals(2, body.events.size)
                Response.success(
                    SyncBatchResponseDto(
                        acceptedCount = 1,
                        duplicateCount = 1,
                        rejectedCount = 0,
                        results = listOf(
                            SyncItemResultDto(body.events[0].clientEventUuid, "ACCEPTED", "c-1", null, null),
                            SyncItemResultDto(body.events[1].clientEventUuid, "DUPLICATE_ACKNOWLEDGED", "c-2", null, null),
                        ),
                    ),
                )
            },
        )
        val reader = FakeCallLogReader(
            hasPerm = true,
            records = listOf(
                RawAndroidCallRecord(1L, CallEventMapper.ANDROID_INCOMING_TYPE, "+919876543210", 1_765_276_500_000L, 45, "SIM1"),
                RawAndroidCallRecord(2L, CallEventMapper.ANDROID_OUTGOING_TYPE, "+919811112222", 1_765_276_600_000L, 12, "SIM1"),
            ),
        )
        val repo = CallSyncRepository(store, dao, reader) { fakeApi }

        val paired = repo.pairDevice("https://api.callos.test", "PAIR-123456", defaultHardware)
        assertTrue(paired.isSuccess)
        assertNotNull(store.getCredential())

        val syncOutcome = repo.syncPendingAndRecentCalls(defaultHardware)
        assertEquals(SyncOutcome.Success(syncedNow = 2, remainingPending = 0), syncOutcome)
        assertEquals(0, dao.countPending())
        assertEquals(2, dao.countSynced())
    }

    @Test
    fun keepsEventsPendingOnIoExceptionForRetry() = runTest {
        val store = InMemoryCredentialStore().apply {
            saveCredential(EnrolledDeviceSession("d1", "o1", "Acme", "ORG-1", "u1", "Riya", "dev_tok", ""))
        }
        val dao = InMemoryPendingDao()
        val fakeApi = FakeCallosApiService(
            syncHandler = { _, _ -> throw IOException("Offline") },
        )
        val reader = FakeCallLogReader(
            hasPerm = true,
            records = listOf(
                RawAndroidCallRecord(10L, CallEventMapper.ANDROID_MISSED_TYPE, "+919800001111", 1_765_276_700_000L, 0, null),
            ),
        )
        val repo = CallSyncRepository(store, dao, reader) { fakeApi }

        val outcome = repo.syncPendingAndRecentCalls(defaultHardware)
        assertTrue(outcome is SyncOutcome.RetryableError)
        assertEquals(1, dao.countPending())
        assertEquals(0, dao.countSynced())
    }

    @Test
    fun clearsDeviceCredentialImmediatelyWhenServerReturns401Revoked() = runTest {
        val store = InMemoryCredentialStore().apply {
            saveCredential(EnrolledDeviceSession("d1", "o1", "Acme", "ORG-1", "u1", "Riya", "dev_revoked", ""))
        }
        val dao = InMemoryPendingDao()
        val fakeApi = FakeCallosApiService(
            syncHandler = { _, _ ->
                Response.error(401, """{"code":"DEVICE_REVOKED"}""".toResponseBody("application/json".toMediaType()))
            },
        )
        val reader = FakeCallLogReader(
            hasPerm = true,
            records = listOf(
                RawAndroidCallRecord(11L, CallEventMapper.ANDROID_INCOMING_TYPE, "+919822223333", 1_765_276_800_000L, 30, null),
            ),
        )
        val repo = CallSyncRepository(store, dao, reader) { fakeApi }

        val outcome = repo.syncPendingAndRecentCalls(defaultHardware)
        assertTrue(outcome is SyncOutcome.DeviceRevoked)
        assertNull(store.getCredential())
        assertNotNull(store.getRevocationNotice())
    }

    @Test
    fun reportsSyncStatusErrorWhenCallLogPermissionIsMissing() = runTest {
        val store = InMemoryCredentialStore().apply {
            saveCredential(EnrolledDeviceSession("d1", "o1", "Acme", "ORG-1", "u1", "Riya", "dev_tok", ""))
        }
        val dao = InMemoryPendingDao()
        var reportedErrorCategory: String? = null
        val fakeApi = FakeCallosApiService(
            statusHandler = { _, dto ->
                reportedErrorCategory = dto.errorCategory
                Response.success(Unit)
            },
        )
        val repo = CallSyncRepository(store, dao, FakeCallLogReader(hasPerm = false, emptyList())) { fakeApi }

        val outcome = repo.syncPendingAndRecentCalls(defaultHardware)
        assertTrue(outcome is SyncOutcome.PermissionMissing)
        assertEquals("PERMISSION_DENIED", reportedErrorCategory)
    }

    private class InMemoryCredentialStore : DeviceCredentialStore {
        private var session: EnrolledDeviceSession? = null
        private var revocationNotice: String? = null
        private var apiBaseUrl: String = "https://api.callos.test/"

        override fun getOrCreateAppDeviceId(): String = "android-test-uuid"
        override fun getCredential(): EnrolledDeviceSession? = session
        override fun saveCredential(session: EnrolledDeviceSession) {
            this.session = session
            this.revocationNotice = null
        }

        override fun clearCredential(revocationReason: String?) {
            this.session = null
            this.revocationNotice = revocationReason
        }

        override fun getRevocationNotice(): String? = revocationNotice
        override fun getApiBaseUrl(): String = apiBaseUrl
        override fun setApiBaseUrl(url: String) {
            apiBaseUrl = url.trim().trimEnd('/') + "/"
        }
    }

    private class InMemoryPendingDao : PendingCallEventDao {
        private val items = linkedMapOf<String, PendingCallEventEntity>()

        override suspend fun insertAllIgnoreDuplicates(events: List<PendingCallEventEntity>) {
            for (e in events) {
                items.putIfAbsent(e.clientEventUuid, e)
            }
        }

        override suspend fun findPendingBatch(limit: Int): List<PendingCallEventEntity> =
            items.values.filter { it.syncState == PendingCallEventEntity.STATE_PENDING }.take(limit)

        override suspend fun countPending(): Int =
            items.values.count { it.syncState == PendingCallEventEntity.STATE_PENDING }

        override suspend fun countSynced(): Int =
            items.values.count { it.syncState == PendingCallEventEntity.STATE_SYNCED }

        override suspend fun updateSyncResult(
            clientEventUuid: String,
            syncState: String,
            lastError: String?,
        ) {
            val current = items[clientEventUuid] ?: return
            items[clientEventUuid] = current.copy(
                syncState = syncState,
                lastError = lastError,
                retryCount = current.retryCount + 1,
            )
        }
    }

    private class FakeCallLogReader(
        private val hasPerm: Boolean,
        private val records: List<RawAndroidCallRecord>,
    ) : CallLogReader {
        override fun hasCallLogPermission(): Boolean = hasPerm
        override fun readRecentCalls(sinceEpochMs: Long, limit: Int): List<RawAndroidCallRecord> = records
    }

    private class FakeCallosApiService(
        private val pairHandler: suspend (PairDeviceRequestDto) -> Response<PairDeviceResponseDto> = {
            error("Unexpected pairDevice call")
        },
        private val statusHandler: suspend (String, DeviceSyncStatusRequestDto) -> Response<Unit> = { _, _ ->
            Response.success(Unit)
        },
        private val syncHandler: suspend (String, SyncBatchRequestDto) -> Response<SyncBatchResponseDto> = { _, _ ->
            error("Unexpected syncCallEvents call")
        },
    ) : CallosApiService {
        override suspend fun pairDevice(body: PairDeviceRequestDto): Response<PairDeviceResponseDto> =
            pairHandler(body)

        override suspend fun updateSyncStatus(
            authorization: String,
            body: DeviceSyncStatusRequestDto,
        ): Response<Unit> = statusHandler(authorization, body)

        override suspend fun syncCallEvents(
            authorization: String,
            body: SyncBatchRequestDto,
        ): Response<SyncBatchResponseDto> = syncHandler(authorization, body)
    }
}
