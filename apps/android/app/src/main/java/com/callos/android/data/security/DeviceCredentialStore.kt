package com.callos.android.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.callos.android.BuildConfig
import java.util.UUID

data class EnrolledDeviceSession(
    val deviceId: String,
    val organizationId: String,
    val organizationName: String,
    val organizationCode: String,
    val userId: String,
    val employeeName: String,
    val deviceToken: String,
    val expiresAt: String,
)

interface DeviceCredentialStore {
    fun getOrCreateAppDeviceId(): String
    fun getCredential(): EnrolledDeviceSession?
    fun saveCredential(session: EnrolledDeviceSession)
    fun clearCredential(revocationReason: String? = null)
    fun getRevocationNotice(): String?
    fun getApiBaseUrl(): String
    fun setApiBaseUrl(url: String)
}

class EncryptedDeviceCredentialStore(
    context: Context,
) : DeviceCredentialStore {

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        PREFS_NAME,
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun getOrCreateAppDeviceId(): String {
        val existing = prefs.getString(KEY_APP_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val generated = "android-${UUID.randomUUID()}"
        prefs.edit().putString(KEY_APP_DEVICE_ID, generated).apply()
        return generated
    }

    override fun getCredential(): EnrolledDeviceSession? {
        val token = prefs.getString(KEY_DEVICE_TOKEN, null) ?: return null
        val deviceId = prefs.getString(KEY_DEVICE_ID, null) ?: return null
        val orgId = prefs.getString(KEY_ORG_ID, null) ?: return null
        return EnrolledDeviceSession(
            deviceId = deviceId,
            organizationId = orgId,
            organizationName = prefs.getString(KEY_ORG_NAME, "") ?: "",
            organizationCode = prefs.getString(KEY_ORG_CODE, "") ?: "",
            userId = prefs.getString(KEY_USER_ID, "") ?: "",
            employeeName = prefs.getString(KEY_EMPLOYEE_NAME, "") ?: "",
            deviceToken = token,
            expiresAt = prefs.getString(KEY_EXPIRES_AT, "") ?: "",
        )
    }

    override fun saveCredential(session: EnrolledDeviceSession) {
        prefs.edit()
            .putString(KEY_DEVICE_ID, session.deviceId)
            .putString(KEY_ORG_ID, session.organizationId)
            .putString(KEY_ORG_NAME, session.organizationName)
            .putString(KEY_ORG_CODE, session.organizationCode)
            .putString(KEY_USER_ID, session.userId)
            .putString(KEY_EMPLOYEE_NAME, session.employeeName)
            .putString(KEY_DEVICE_TOKEN, session.deviceToken)
            .putString(KEY_EXPIRES_AT, session.expiresAt)
            .remove(KEY_REVOCATION_NOTICE)
            .apply()
    }

    override fun clearCredential(revocationReason: String?) {
        val editor = prefs.edit()
            .remove(KEY_DEVICE_ID)
            .remove(KEY_ORG_ID)
            .remove(KEY_ORG_NAME)
            .remove(KEY_ORG_CODE)
            .remove(KEY_USER_ID)
            .remove(KEY_EMPLOYEE_NAME)
            .remove(KEY_DEVICE_TOKEN)
            .remove(KEY_EXPIRES_AT)
        if (revocationReason != null) {
            editor.putString(KEY_REVOCATION_NOTICE, revocationReason)
        } else {
            editor.remove(KEY_REVOCATION_NOTICE)
        }
        editor.apply()
    }

    override fun getRevocationNotice(): String? = prefs.getString(KEY_REVOCATION_NOTICE, null)

    override fun getApiBaseUrl(): String =
        prefs.getString(KEY_API_BASE_URL, BuildConfig.DEFAULT_API_BASE_URL)
            ?: BuildConfig.DEFAULT_API_BASE_URL

    override fun setApiBaseUrl(url: String) {
        val normalized = url.trim().trimEnd('/') + "/"
        prefs.edit().putString(KEY_API_BASE_URL, normalized).apply()
    }

    companion object {
        private const val PREFS_NAME = "callos_device_credentials"
        private const val KEY_APP_DEVICE_ID = "app_device_id"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_ORG_ID = "organization_id"
        private const val KEY_ORG_NAME = "organization_name"
        private const val KEY_ORG_CODE = "organization_code"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_EMPLOYEE_NAME = "employee_name"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_EXPIRES_AT = "expires_at"
        private const val KEY_REVOCATION_NOTICE = "revocation_notice"
        private const val KEY_API_BASE_URL = "api_base_url"
    }
}
