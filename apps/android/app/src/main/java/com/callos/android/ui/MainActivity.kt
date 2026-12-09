package com.callos.android.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.callos.android.BuildConfig
import com.callos.android.data.local.CallosDatabase
import com.callos.android.data.remote.CallosApiService
import com.callos.android.data.security.EncryptedDeviceCredentialStore
import com.callos.android.domain.CallSyncRepository
import com.callos.android.domain.DeviceCapabilityChecker
import com.callos.android.domain.DeviceHardwareMetadata
import com.callos.android.domain.SyncOutcome
import com.callos.android.domain.SystemCallLogReader
import com.callos.android.worker.CallSyncWorker
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var store: EncryptedDeviceCredentialStore
    private lateinit var db: CallosDatabase
    private lateinit var callLogReader: SystemCallLogReader
    private lateinit var repository: CallSyncRepository

    private var uiState by mutableStateOf(
        CompanionUiState(
            apiBaseUrl = BuildConfig.DEFAULT_API_BASE_URL,
            session = null,
            hasCallLogPermission = false,
            pendingQueueCount = 0,
            syncedQueueCount = 0,
            capability = DeviceCapabilityChecker.evaluate(),
            revocationNotice = null,
            statusMessage = null,
            busy = false,
        ),
    )

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        lifecycleScope.launch {
            refreshState()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        store = EncryptedDeviceCredentialStore(applicationContext)
        db = CallosDatabase.getInstance(applicationContext)
        callLogReader = SystemCallLogReader(applicationContext)
        repository = CallSyncRepository(
            credentialStore = store,
            dao = db.pendingCallEventDao(),
            callLogReader = callLogReader,
            apiFactory = { baseUrl -> CallosApiService.create(baseUrl) },
        )

        setContent {
            MaterialTheme {
                CallosCompanionRoot(
                    state = uiState,
                    onPair = { apiBaseUrl, code -> handlePair(apiBaseUrl, code) },
                    onSyncNow = { handleSyncNow() },
                    onRequestPermission = { requestCallPermissions() },
                    onUnpair = { handleUnpair() },
                )
            }
        }

        lifecycleScope.launch {
            refreshState()
            if (store.getCredential() != null) {
                CallSyncWorker.schedulePeriodic(applicationContext)
            }
        }
    }

    private fun currentHardwareMetadata(): DeviceHardwareMetadata =
        DeviceHardwareMetadata(
            model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            osVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            appVersion = BuildConfig.VERSION_NAME,
            capability = DeviceCapabilityChecker.evaluate(),
        )

    private fun requestCallPermissions() {
        val needed = buildList {
            if (ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.READ_CALL_LOG,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_CALL_LOG)
            }
            if (ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.READ_PHONE_STATE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.READ_PHONE_STATE)
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun handlePair(apiBaseUrl: String, pairingCode: String) {
        lifecycleScope.launch {
            uiState = uiState.copy(busy = true, statusMessage = null)
            val result = repository.pairDevice(apiBaseUrl, pairingCode, currentHardwareMetadata())
            uiState = result.fold(
                onSuccess = {
                    CallSyncWorker.schedulePeriodic(applicationContext)
                    CallSyncWorker.enqueueImmediate(applicationContext)
                    uiState.copy(
                        busy = false,
                        statusMessage = "Device enrolled successfully.",
                    )
                },
                onFailure = { ex ->
                    uiState.copy(
                        busy = false,
                        statusMessage = ex.message ?: "Pairing failed",
                    )
                },
            )
            refreshState()
        }
    }

    private fun handleSyncNow() {
        lifecycleScope.launch {
            uiState = uiState.copy(busy = true, statusMessage = null)
            val outcome = repository.syncPendingAndRecentCalls(currentHardwareMetadata())
            val msg = when (outcome) {
                is SyncOutcome.Success ->
                    "Synced ${outcome.syncedNow} events (${outcome.remainingPending} remaining in queue)."
                is SyncOutcome.NotEnrolled -> "Device is not paired yet."
                is SyncOutcome.PermissionMissing -> outcome.message
                is SyncOutcome.DeviceRevoked -> outcome.reason
                is SyncOutcome.RetryableError -> "Queued offline: ${outcome.message}"
            }
            uiState = uiState.copy(busy = false, statusMessage = msg)
            refreshState()
        }
    }

    private fun handleUnpair() {
        lifecycleScope.launch {
            store.clearCredential(null)
            uiState = uiState.copy(statusMessage = "Local device credential cleared.")
            refreshState()
        }
    }

    private suspend fun refreshState() {
        val dao = db.pendingCallEventDao()
        uiState = uiState.copy(
            apiBaseUrl = store.getApiBaseUrl(),
            session = store.getCredential(),
            hasCallLogPermission = callLogReader.hasCallLogPermission(),
            pendingQueueCount = dao.countPending(),
            syncedQueueCount = dao.countSynced(),
            capability = DeviceCapabilityChecker.evaluate(),
            revocationNotice = store.getRevocationNotice(),
        )
    }
}
