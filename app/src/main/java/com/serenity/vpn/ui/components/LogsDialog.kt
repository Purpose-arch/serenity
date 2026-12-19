package com.serenity.vpn.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serenity.vpn.BuildConfig
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons

/**
 * Compact diagnostics dialog displaying runtime status and VPN lifecycle log entries
 * with one-tap copy and clear actions.
 */
@Composable
fun LogsDialog(
    entries: List<String>,
    anchorBoundsInRoot: Rect?,
    onClear: () -> Unit,
    onDismissStart: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    val fullText = remember(entries) {
        buildString {
            append("serenity ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            if (entries.isEmpty()) {
                append("(no entries)")
            } else {
                entries.forEach { append(it).append('\n') }
            }
        }.trimEnd()
    }

    SereneMorphDialog(
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        onDismiss = onDismiss,
        cardModifier = Modifier.widthIn(max = 380.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = SereneIcons.Document,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(SereneTokens.IconRow),
                    )
                    Text(
                        text = stringResource(R.string.logs_title).lowercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary,
                    )
                }
                Text(
                    text = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                )
            }

            DialogInsetCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (entries.isEmpty()) {
                        Text(
                            text = stringResource(R.string.logs_empty).lowercase(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
                        )
                    } else {
                        Text(
                            text = fullText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            color = palette.textPrimary,
                        )
                    }
                }
            }

            if (copied) {
                Text(
                    text = stringResource(R.string.logs_copied).lowercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.connected,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_clear).lowercase(),
                    color = palette.danger,
                    onClick = { if (entries.isNotEmpty()) onClear() },
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer { alpha = if (entries.isNotEmpty()) 1f else 0.42f },
                )
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_copy).lowercase(),
                    color = palette.textSecondary,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("serenity_logs", fullText))
                        copied = true
                    },
                    modifier = Modifier.weight(1f),
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    enabled = true,
                    onClick = { dismissWithMorph() },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
