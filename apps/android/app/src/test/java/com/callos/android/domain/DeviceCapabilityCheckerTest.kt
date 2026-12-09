package com.callos.android.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityCheckerTest {

    @Test
    fun reportsMetadataOnlyHonestyWhenNoVerifiedDialerIntegrationExistsOnAndroid10To15() {
        val status = DeviceCapabilityChecker.evaluate(
            sdkInt = 35,
            manufacturer = "Samsung",
            verifiedDialerIntegration = false,
        )

        assertFalse(status.recordingCapable)
        assertEquals(DeviceCapabilityChecker.LABEL_METADATA_ONLY, status.statusLabel)
        assertTrue(status.capabilityNotes.contains("Samsung"))
        assertTrue(status.capabilityNotes.contains("Android 35"))
    }

    @Test
    fun reportsRecordingSupportedOnlyWhenVerifiedDialerIntegrationIsPresent() {
        val status = DeviceCapabilityChecker.evaluate(
            sdkInt = 34,
            manufacturer = "Pixel",
            verifiedDialerIntegration = true,
        )

        assertTrue(status.recordingCapable)
        assertEquals(DeviceCapabilityChecker.LABEL_RECORDING_SUPPORTED, status.statusLabel)
        assertTrue(status.capabilityNotes.contains("Verified"))
    }
}
