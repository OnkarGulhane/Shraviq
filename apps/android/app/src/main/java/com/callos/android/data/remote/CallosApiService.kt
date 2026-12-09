package com.callos.android.data.remote

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

data class PairDeviceRequestDto(
    val pairingToken: String,
    val appDeviceId: String,
    val model: String,
    val osVersion: String,
    val appVersion: String,
    val recordingCapable: Boolean,
    val capabilityNotes: String?,
)

data class PairDeviceResponseDto(
    val deviceId: String,
    val organizationId: String,
    val organizationName: String,
    val organizationCode: String,
    val userId: String,
    val employeeName: String,
    val deviceToken: String,
    val expiresAt: String,
)

data class DeviceSyncStatusRequestDto(
    val recordingCapable: Boolean?,
    val capabilityNotes: String?,
    val appVersion: String?,
    val osVersion: String?,
    val errorCategory: String?,
    val errorMessage: String?,
)

data class SyncEventDto(
    val clientEventUuid: String,
    val callType: String,
    val phoneOriginal: String,
    val eventTimestamp: String,
    val deviceTimezoneOffset: String?,
    val durationSeconds: Int?,
    val simSource: String?,
    val syncSource: String?,
    val schemaVersion: String?,
)

data class SyncBatchRequestDto(
    val events: List<SyncEventDto>,
)

data class SyncItemResultDto(
    val clientEventUuid: String,
    val status: String,
    val callEventId: String?,
    val errorCode: String?,
    val errorMessage: String?,
)

data class SyncBatchResponseDto(
    val acceptedCount: Int,
    val duplicateCount: Int,
    val rejectedCount: Int,
    val results: List<SyncItemResultDto>,
)

interface CallosApiService {
    @POST("api/v1/devices/pair")
    suspend fun pairDevice(
        @Body body: PairDeviceRequestDto,
    ): Response<PairDeviceResponseDto>

    @POST("api/v1/devices/sync-status")
    suspend fun updateSyncStatus(
        @Header("Authorization") authorization: String,
        @Body body: DeviceSyncStatusRequestDto,
    ): Response<Unit>

    @POST("api/v1/call-events/sync")
    suspend fun syncCallEvents(
        @Header("Authorization") authorization: String,
        @Body body: SyncBatchRequestDto,
    ): Response<SyncBatchResponseDto>

    companion object {
        fun create(baseUrl: String): CallosApiService {
            val normalizedBaseUrl = baseUrl.trim().trimEnd('/') + "/"
            val logger = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(logger)
                .build()

            return Retrofit.Builder()
                .baseUrl(normalizedBaseUrl)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(CallosApiService::class.java)
        }
    }
}
