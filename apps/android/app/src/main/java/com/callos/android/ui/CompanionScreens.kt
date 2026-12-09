package com.callos.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.callos.android.data.security.EnrolledDeviceSession
import com.callos.android.domain.RecordingCapabilityStatus

data class CompanionUiState(
    val apiBaseUrl: String,
    val session: EnrolledDeviceSession?,
    val hasCallLogPermission: Boolean,
    val pendingQueueCount: Int,
    val syncedQueueCount: Int,
    val capability: RecordingCapabilityStatus,
    val revocationNotice: String?,
    val statusMessage: String?,
    val busy: Boolean,
)

@Composable
fun CallosCompanionRoot(
    state: CompanionUiState,
    onPair: (apiBaseUrl: String, pairingCode: String) -> Unit,
    onSyncNow: () -> Unit,
    onRequestPermission: () -> Unit,
    onUnpair: () -> Unit,
) {
    Scaffold { paddingValues ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "CallOS Companion",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )

                CapabilityDisclosureCard(capability = state.capability)

                if (state.revocationNotice != null) {
                    BannerCard(
                        title = "Device Access Revoked",
                        body = state.revocationNotice,
                        isError = true,
                    )
                }

                if (state.statusMessage != null) {
                    BannerCard(
                        title = "Sync Update",
                        body = state.statusMessage,
                        isError = false,
                    )
                }

                if (state.session == null) {
                    PairingScreen(
                        initialApiBaseUrl = state.apiBaseUrl,
                        busy = state.busy,
                        hasCallLogPermission = state.hasCallLogPermission,
                        onRequestPermission = onRequestPermission,
                        onPair = onPair,
                    )
                } else {
                    SyncStatusScreen(
                        session = state.session,
                        state = state,
                        onSyncNow = onSyncNow,
                        onRequestPermission = onRequestPermission,
                        onUnpair = onUnpair,
                    )
                }
            }
        }
    }
}

@Composable
private fun CapabilityDisclosureCard(capability: RecordingCapabilityStatus) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Device Capability: ${capability.statusLabel}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = capability.capabilityNotes,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = "Permitted call metadata (type, number, timestamp, duration) is encrypted in transit to your paired CallOS organization only.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun PairingScreen(
    initialApiBaseUrl: String,
    busy: Boolean,
    hasCallLogPermission: Boolean,
    onRequestPermission: () -> Unit,
    onPair: (apiBaseUrl: String, pairingCode: String) -> Unit,
) {
    var apiBaseUrl by remember(initialApiBaseUrl) { mutableStateOf(initialApiBaseUrl) }
    var pairingCode by remember { mutableStateOf("") }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Pair This Device",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Enter the single-use pairing code generated inside the CallOS web portal (/org/devices). Requires your explicit Call Log permission consent.",
                style = MaterialTheme.typography.bodySmall,
            )

            OutlinedTextField(
                value = apiBaseUrl,
                onValueChange = { apiBaseUrl = it },
                label = { Text("API Server URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = pairingCode,
                onValueChange = { pairingCode = it },
                label = { Text("Single-Use Pairing Code (e.g. PAIR-XXXXXX)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!hasCallLogPermission) {
                OutlinedButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Grant Call Log Permission")
                }
            }

            Button(
                onClick = { onPair(apiBaseUrl, pairingCode) },
                enabled = !busy && pairingCode.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (busy) "Pairing Device..." else "Pair Device")
            }
        }
    }
}

@Composable
private fun SyncStatusScreen(
    session: EnrolledDeviceSession,
    state: CompanionUiState,
    onSyncNow: () -> Unit,
    onRequestPermission: () -> Unit,
    onUnpair: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Enrolled Organization: ${session.organizationName} (${session.organizationCode})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Employee: ${session.employeeName}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = "Device ID: ${session.deviceId}",
                style = MaterialTheme.typography.bodySmall,
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Offline Pending Queue: ${state.pendingQueueCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Synced Total: ${state.syncedQueueCount}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            if (!state.hasCallLogPermission) {
                BannerCard(
                    title = "Permission Required",
                    body = "READ_CALL_LOG permission is disabled. Call synchronization is paused until granted.",
                    isError = true,
                )
                OutlinedButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Grant Call Log Permission")
                }
            }

            Button(
                onClick = onSyncNow,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (state.busy) "Syncing..." else "Sync Call Events Now")
            }

            OutlinedButton(
                onClick = onUnpair,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Unpair Device Credentials")
            }
        }
    }
}

@Composable
private fun BannerCard(title: String, body: String, isError: Boolean) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(text = body, style = MaterialTheme.typography.bodySmall)
        }
    }
}
