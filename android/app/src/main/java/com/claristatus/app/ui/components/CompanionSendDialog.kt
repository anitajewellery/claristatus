package com.claristatus.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.claristatus.app.domain.CompanionClient
import com.claristatus.app.domain.DiscoveredCompanion
import com.claristatus.app.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun CompanionSendDialog(
    file: File,
    initialIp: String,
    initialPhone: String,
    onSend: (ip: String, phone: String, port: Int, onAccepted: () -> Unit, onResult: (Result<String>) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var serverIp by remember { mutableStateOf(initialIp) }
    var phoneNumber by remember { mutableStateOf(initialPhone) }
    var isSending by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    var isSearchingCompanion by remember { mutableStateOf(true) }
    var discoveredPc by remember { mutableStateOf<DiscoveredCompanion?>(null) }
    var showManualIp by remember { mutableStateOf(false) }
    var showHotspotHelp by remember { mutableStateOf(false) }

    fun triggerScan() {
        coroutineScope.launch {
            isSearchingCompanion = true
            isError = false
            statusMessage = null
            val found = CompanionClient.autoFindCompanion()
            isSearchingCompanion = false
            if (found != null) {
                discoveredPc = found
                serverIp = found.ip
                // Auto-fill phone if companion has one registered and field is blank
                if (phoneNumber.isBlank()) {
                    CompanionClient.checkCompanionStatus(context, found.ip, found.port).getOrNull()?.defaultPhone?.let {
                        if (it.isNotBlank()) phoneNumber = it
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        triggerScan()
    }

    Dialog(onDismissRequest = { if (!isSending) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Computer,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "Send 1080p via PC Companion",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Transfers uncompressed Full HD to WhatsApp CDN",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                HorizontalDivider(color = ObsidianBorder)

                // 1. Auto-Discovery State Cards
                if (discoveredPc != null) {
                    Surface(
                        color = SuccessGreen.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("🟢", fontSize = 16.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Connected: ${discoveredPc?.name}",
                                    fontWeight = FontWeight.Bold,
                                    color = SuccessGreen,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "IP: ${discoveredPc?.ip}:${discoveredPc?.port}",
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            IconButton(
                                onClick = { triggerScan() },
                                modifier = Modifier.size(28.dp),
                                enabled = !isSending && !isSearchingCompanion
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Scan Again",
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else if (isSearchingCompanion) {
                    Surface(
                        color = ObsidianCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = EmeraldPrimary
                            )
                            Text(
                                text = "Auto-scanning Wi-Fi & Hotspot for PC...",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                } else {
                    // Not discovered card
                    Surface(
                        color = ObsidianCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Wifi,
                                    contentDescription = null,
                                    tint = WarningYellow,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "PC not found automatically",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            TextButton(
                                onClick = { triggerScan() },
                                enabled = !isSending,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text("Scan Again", color = EmeraldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Phone Number Field
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Your WhatsApp Number (with country code)") },
                    placeholder = { Text("e.g. 919876543210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = ObsidianBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Manual IP Toggle (if auto-discovered, hidden by default to keep it simple)
                if (discoveredPc != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showManualIp = !showManualIp },
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = if (showManualIp) "Hide Manual IP" else "⚙️ Change IP manually",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                // PC IP Field (shown if no discovery or toggled manually)
                AnimatedVisibility(visible = discoveredPc == null || showManualIp) {
                    OutlinedTextField(
                        value = serverIp,
                        onValueChange = { serverIp = it },
                        label = { Text("PC Local IP (Wi-Fi or Hotspot)") },
                        placeholder = { Text("e.g. 192.168.43.2 or 192.168.1.5") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedBorderColor = EmeraldPrimary,
                            unfocusedBorderColor = ObsidianBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Hotspot Helper Toggle Link
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showHotspotHelp = !showHotspotHelp },
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = if (showHotspotHelp) "▲ Hide Hotspot Guide" else "💡 Router blocking? Use Mobile Hotspot",
                        color = EmeraldPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // 2. Mobile Hotspot Assistance Card (shown if toggled or on connection error)
                AnimatedVisibility(visible = showHotspotHelp || (isError && (statusMessage?.contains("connect", ignoreCase = true) == true || statusMessage?.contains("fail", ignoreCase = true) == true))) {
                    Surface(
                        color = ObsidianCard,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("💡", fontSize = 14.sp)
                                Text(
                                    text = "100% Reliable Fix: Mobile Hotspot",
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldPrimary,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = "If your home Wi-Fi router isolates devices:\n" +
                                        "1. Turn on Mobile Hotspot on this phone.\n" +
                                        "2. Connect your PC's Wi-Fi to your phone's hotspot.\n" +
                                        "3. Tap 'Scan Again 🔄' above — it will auto-detect your PC!",
                                color = TextSecondary,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }
                }

                if (statusMessage != null) {
                    Surface(
                        color = if (isError) ErrorRed.copy(alpha = 0.15f) else SuccessGreen.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusMessage.orEmpty(),
                            color = if (isError) ErrorRed else SuccessGreen,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSending,
                        colors = ButtonDefaults.textButtonColors(contentColor = TextSecondary)
                    ) {
                        Text("Cancel")
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            isSending = true
                            isError = false
                            statusMessage = "Uploading 1080p video to PC..."
                            // Use the discovered port only while the IP is
                            // still the discovered PC; a hand-typed IP has
                            // no known port, so it uses the default.
                            val sendPort = discoveredPc
                                ?.takeIf { it.ip == serverIp.trim() }
                                ?.port ?: CompanionClient.DEFAULT_PORT
                            onSend(
                                serverIp,
                                phoneNumber,
                                sendPort,
                                {
                                    // 202 accepted is not delivered: keep the
                                    // waiting state until polling resolves.
                                    isError = false
                                    statusMessage = "PC received the video. Waiting for WhatsApp delivery..."
                                }
                            ) { result ->
                                isSending = false
                                result.fold(
                                    onSuccess = { msg ->
                                        isError = false
                                        statusMessage = msg
                                    },
                                    onFailure = { err ->
                                        isError = true
                                        statusMessage = err.message ?: "Failed to connect to PC Companion"
                                        showHotspotHelp = true
                                    }
                                )
                            }
                        },
                        enabled = !isSending && phoneNumber.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = ObsidianBackground
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = ObsidianBackground,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sending...")
                        } else {
                            Icon(imageVector = Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Send to Status", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
