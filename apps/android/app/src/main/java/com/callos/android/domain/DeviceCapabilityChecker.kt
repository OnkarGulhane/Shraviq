package com.callos.android.domain

import android.os.Build

data class RecordingCapabilityStatus(
    val recordingCapable: Boolean,
    val statusLabel: String,
    val capabilityNotes: String,
)

object DeviceCapabilityChecker {
    const val LABEL_METADATA_ONLY = "Metadata Only (Recording Unavailable)"
    const val LABEL_RECORDING_SUPPORTED = "Recording Supported"

    fun evaluate(
        sdkInt: Int = Build.VERSION.SDK_INT,
        manufacturer: String = Build.MANUFACTURER ?: "Android",
        verifiedDialerIntegration: Boolean = false,
    ): RecordingCapabilityStatus {
        val normalizedMfr = manufacturer.trim().ifEmpty { "Android" }
        if (verifiedDialerIntegration && sdkInt >= Build.VERSION_CODES.Q) {
            return RecordingCapabilityStatus(
                recordingCapable = true,
                statusLabel = LABEL_RECORDING_SUPPORTED,
                capabilityNotes = "Verified organization call-recording integration active on $normalizedMfr (API $sdkInt).",
            )
        }

        val restrictionReason = if (sdkInt >= 29) {
            "Android $sdkInt restricts third-party voice call audio recording without system/dialer privileges; capturing call metadata reliably."
        } else {
            "Device does not have verified recording capability enabled; capturing call metadata reliably."
        }

        return RecordingCapabilityStatus(
            recordingCapable = false,
            statusLabel = LABEL_METADATA_ONLY,
            capabilityNotes = "$normalizedMfr: $restrictionReason",
        )
    }
}
