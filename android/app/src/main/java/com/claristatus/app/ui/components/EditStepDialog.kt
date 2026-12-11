package com.claristatus.app.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.claristatus.app.R
import com.claristatus.app.data.model.EditSettings
import com.claristatus.app.data.model.FilterPreset
import com.claristatus.app.data.model.TextOverlayPosition
import com.claristatus.app.data.model.TrimRange
import com.claristatus.app.ui.theme.EmeraldPrimary
import com.claristatus.app.ui.theme.ErrorRed
import com.claristatus.app.ui.theme.ObsidianBackground
import com.claristatus.app.ui.theme.ObsidianBorder
import com.claristatus.app.ui.theme.ObsidianCard
import com.claristatus.app.ui.theme.ObsidianSurface
import com.claristatus.app.ui.theme.TextPrimary
import com.claristatus.app.ui.theme.TextSecondary

/**
 * Optional edit step shown before conversion: text overlay, speed and
 * colour/filter presets (native Media3 subset). Applying exports a
 * high-bitrate intermediate; the existing conversion then runs on it
 * unchanged. Closing without applying keeps the quick convert path.
 *
 * Honest scope: the preview plays the original video. The chosen
 * filter, text and speed are applied during the export, not previewed
 * live — the dialog says so in plain words.
 */
@Composable
fun EditStepDialog(
    previewUri: Uri,
    previewTrimRange: TrimRange,
    settings: EditSettings,
    isEdited: Boolean,
    exportProgress: Int?,
    errorMessage: String?,
    onSettingsChange: (EditSettings) -> Unit,
    onApply: () -> Unit,
    onRemoveEdit: () -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    val isExporting = exportProgress != null
    Dialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.edit_video_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !isExporting) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.close),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                VideoPlayerView(
                    uri = previewUri,
                    trimRange = previewTrimRange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                )

                Text(
                    text = stringResource(R.string.edit_preview_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                // Text overlay
                EditSectionLabel(stringResource(R.string.edit_text_label))
                OutlinedTextField(
                    value = settings.textOverlay,
                    onValueChange = { value ->
                        onSettingsChange(
                            settings.copy(textOverlay = value.take(EditSettings.MAX_TEXT_LENGTH))
                        )
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.edit_text_placeholder),
                            color = TextSecondary
                        )
                    },
                    singleLine = false,
                    maxLines = 2,
                    enabled = !isExporting,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = ObsidianBorder,
                        cursorColor = EmeraldPrimary
                    )
                )
                if (settings.effectiveText.isNotEmpty()) {
                    EditChipRow(
                        options = TextOverlayPosition.values().map { it.label },
                        selectedIndex = settings.textPosition.ordinal,
                        enabled = !isExporting,
                        onSelect = { index ->
                            onSettingsChange(
                                settings.copy(textPosition = TextOverlayPosition.values()[index])
                            )
                        }
                    )
                }

                // Speed
                EditSectionLabel(stringResource(R.string.edit_speed_label))
                EditChipRow(
                    options = EditSettings.SPEED_OPTIONS.map { EditSettings.speedLabel(it) },
                    selectedIndex = EditSettings.SPEED_OPTIONS.indexOf(settings.speed)
                        .coerceAtLeast(0),
                    enabled = !isExporting,
                    onSelect = { index ->
                        onSettingsChange(
                            settings.copy(speed = EditSettings.SPEED_OPTIONS[index])
                        )
                    }
                )

                // Colour / filter presets
                EditSectionLabel(stringResource(R.string.edit_filter_label))
                EditChipRow(
                    options = FilterPreset.values().map { it.label },
                    selectedIndex = settings.filter.ordinal,
                    enabled = !isExporting,
                    onSelect = { index ->
                        onSettingsChange(
                            settings.copy(filter = FilterPreset.values()[index])
                        )
                    }
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ErrorRed
                    )
                }

                if (isExporting) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(
                                R.string.edit_exporting,
                                exportProgress ?: 0
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = EmeraldPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        LinearProgressIndicator(
                            progress = { (exportProgress ?: 0) / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = EmeraldPrimary,
                            trackColor = ObsidianCard
                        )
                        TextButton(onClick = onCancelExport) {
                            Text(
                                text = stringResource(R.string.edit_cancel_export),
                                color = ErrorRed
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = onApply,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = ObsidianBackground
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (settings.isIdentity && !isEdited) {
                                    R.string.edit_no_changes
                                } else {
                                    R.string.edit_apply
                                }
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (isEdited) {
                        TextButton(
                            onClick = onRemoveEdit,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = stringResource(R.string.edit_remove),
                                color = ErrorRed
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = TextPrimary,
        fontSize = 13.sp
    )
}

@Composable
private fun EditChipRow(
    options: List<String>,
    selectedIndex: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEachIndexed { index, label ->
            val isSelected = index == selectedIndex
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { onSelect(index) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) EmeraldPrimary else ObsidianCard,
                border = BorderStroke(
                    1.dp,
                    if (isSelected) EmeraldPrimary else ObsidianBorder
                )
            ) {
                Box(
                    modifier = Modifier.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) ObsidianBackground else TextSecondary
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(0.dp))
}
