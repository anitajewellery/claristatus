package com.claristatus.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import com.claristatus.app.R
import com.claristatus.app.ui.theme.*

@Composable
fun TranscodeProgressDialog(
    progressPercentage: Int,
    currentPart: Int = 1,
    totalParts: Int = 1,
    onCancel: () -> Unit
) {
    // Overall batch progress (UI pack C6): completed parts plus the
    // current part's progress, from the same state the service emits.
    val overallPercentage = if (totalParts > 1) {
        (((currentPart - 1).coerceAtLeast(0) * 100) + progressPercentage) / totalParts
    } else {
        progressPercentage
    }
    var showCancelConfirm by remember { mutableStateOf(false) }

    // Cancel confirmation (UI pack C6), matching the Back behaviour
    // from PR 7: cancelling discards the whole batch, so ask first
    // instead of cancelling on a single tap.
    if (showCancelConfirm) {
        AlertDialog(
            onDismissRequest = { showCancelConfirm = false },
            icon = { Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = WarningYellow) },
            title = { Text(stringResource(R.string.cancel_compression_title), fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    stringResource(R.string.cancel_compression_message),
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = { showCancelConfirm = false },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = ObsidianBackground)
                ) {
                    Text(stringResource(R.string.keep_compressing), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCancelConfirm = false
                        onCancel()
                    }
                ) {
                    Text(stringResource(R.string.cancel_compression), color = ErrorRed)
                }
            },
            containerColor = ObsidianSurface
        )
    }

    Dialog(
        onDismissRequest = { /* Disallow outside dismiss during active transcode */ },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    text = if (totalParts > 1) stringResource(R.string.compressing_part, currentPart, totalParts) else stringResource(R.string.optimizing_for_status),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(110.dp)
                ) {
                    CircularProgressIndicator(
                        progress = { progressPercentage / 100.0f },
                        modifier = Modifier.fillMaxSize(),
                        color = EmeraldPrimary,
                        trackColor = ObsidianCard,
                        strokeWidth = 8.dp
                    )
                    Text(
                        text = stringResource(R.string.progress_percent, progressPercentage),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }

                if (totalParts > 1) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LinearProgressIndicator(
                            progress = { overallPercentage / 100.0f },
                            modifier = Modifier.fillMaxWidth(),
                            color = EmeraldPrimary,
                            trackColor = ObsidianCard
                        )
                        Text(
                            text = stringResource(R.string.overall_progress, overallPercentage),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            textAlign = TextAlign.Center,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.encoding_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp
                )

                OutlinedButton(
                    onClick = { showCancelConfirm = true },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ErrorRed
                    ),
                    border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = stringResource(R.string.cancel_processing))
                }
            }
        }
    }
}
