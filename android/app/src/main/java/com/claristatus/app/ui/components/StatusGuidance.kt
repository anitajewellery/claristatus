package com.claristatus.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.claristatus.app.R
import com.claristatus.app.ui.theme.*

/**
 * Shared 720p guidance (UI pack C2). Both success dialogs keep their own
 * flow — this only deduplicates the guidance they both showed. Wording
 * and styling are exactly what each dialog had before the extraction;
 * where the two differed (card shape, border alpha, the 1080p-available
 * text), the caller passes its own values rather than the extraction
 * silently unifying them.
 */
@Composable
fun Share720pGuidanceDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Smartphone,
                contentDescription = null,
                tint = EmeraldPrimary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.share_in_720p_hd),
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Text(
                text = stringResource(R.string.share_720p_guidance),
                color = TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = ObsidianBackground
                )
            ) {
                Text(stringResource(R.string.open_whatsapp), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel), color = TextSecondary)
            }
        },
        containerColor = ObsidianSurface
    )
}

@Composable
fun PostingToStatusGuidanceCard(
    is1080pAvailable: Boolean,
    availableText: String,
    cornerRadius: Dp,
    borderAlpha: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        color = EmeraldPrimary.copy(alpha = 0.08f),
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = borderAlpha)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = EmeraldLight,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = stringResource(R.string.posting_without_quality_loss),
                    fontWeight = FontWeight.Bold,
                    color = EmeraldLight,
                    fontSize = 12.sp
                )
            }

            Text(
                text = if (is1080pAvailable) {
                    availableText
                } else {
                    stringResource(R.string.guidance_720p_only)
                },
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
