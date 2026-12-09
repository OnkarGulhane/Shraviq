package com.callos.android.worker

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.callos.android.BuildConfig
import com.callos.android.data.local.CallosDatabase
import com.callos.android.data.remote.CallosApiService
import com.callos.android.data.security.EncryptedDeviceCredentialStore
import com.callos.android.domain.CallSyncRepository
import com.callos.android.domain.DeviceCapabilityChecker
import com.callos.android.domain.DeviceHardwareMetadata
import com.callos.android.domain.SyncOutcome
import com.callos.android.domain.SystemCallLogReader
import java.util.concurrent.TimeUnit

class CallSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = EncryptedDeviceCredentialStore(applicationContext)
        val db = CallosDatabase.getInstance(applicationContext)
        val repo = CallSyncRepository(
            credentialStore = store,
            dao = db.pendingCallEventDao(),
            callLogReader = SystemCallLogReader(applicationContext),
            apiFactory = { baseUrl -> CallosApiService.create(baseUrl) },
        )

        val capability = DeviceCapabilityChecker.evaluate()
        val hardware = DeviceHardwareMetadata(
            model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            osVersion = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            appVersion = BuildConfig.VERSION_NAME,
            capability = capability,
        )

        return when (repo.syncPendingAndRecentCalls(hardware)) {
            is SyncOutcome.Success -> Result.success()
            is SyncOutcome.NotEnrolled -> Result.success()
            is SyncOutcome.PermissionMissing -> Result.success()
            is SyncOutcome.DeviceRevoked -> Result.failure()
            is SyncOutcome.RetryableError -> Result.retry()
        }
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "callos_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "callos_immediate_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<CallSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueImmediate(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<CallSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
