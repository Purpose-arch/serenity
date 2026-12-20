package com.serenity.vpn.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.serenity.vpn.BuildConfig
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import kotlinx.coroutines.delay

/**
 * Refined diagnostics dialog displaying runtime status and VPN lifecycle log entries
 * in a virtualized LazyColumn with level filtering, version pill, and two-step clear confirmation.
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
    var confirmClear by remember { mutableStateOf(false) }
    var filterErrorsOnly by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }

    LaunchedEffect(confirmClear) {
        if (confirmClear) {
            delay(3000L)
            confirmClear = false
        }
    }

    val filteredEntries = remember(entries, filterErrorsOnly) {
        if (!filterErrorsOnly) {
            entries
        } else {
            entries.filter { line ->
                line.contains("ERR", ignoreCase = true) ||
                    line.contains("FAIL", ignoreCase = true) ||
                    line.contains("WARN", ignoreCase = true) ||
                    line.contains("CRASH", ignoreCase = true)
            }
        }
    }

    val fullText = remember(filteredEntries) {
        buildString {
            append("serenity ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            if (filteredEntries.isEmpty()) {
                append("(no entries)")
            } else {
                filteredEntries.forEach { append(it).append('\n') }
            }
        }.trimEnd()
    }

    SereneMorphDialog(
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        onDismiss = onDismiss,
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
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogMiniActionPill(
                        label = if (filterErrorsOnly) "warn/err" else "all",
                        onClick = { filterErrorsOnly = !filterErrorsOnly },
                        accent = if (filterErrorsOnly) palette.warning else palette.textSecondary,
                        active = filterErrorsOnly,
                    )
                    DialogMiniActionPill(
                        label = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        onClick = null,
                    )
                }
            }

            DialogInsetCard(
                contentPadding = 14.dp,
            ) {
                if (filteredEntries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.logs_empty).lowercase(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item(key = "header") {
                            Text(
                                text = "serenity ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = palette.textSecondary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                        itemsIndexed(
                            items = filteredEntries,
                            key = { index, line -> "$index:${line.hashCode()}" },
                        ) { _, line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = when {
                                    line.contains("ERR", ignoreCase = true) ||
                                        line.contains("FAIL", ignoreCase = true) ||
                                        line.contains("CRASH", ignoreCase = true) -> palette.danger
                                    line.contains("WARN", ignoreCase = true) -> palette.warning
                                    else -> palette.textPrimary
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogFooterGhostButton(
                        text = if (confirmClear) {
                            "${stringResource(R.string.action_clear).lowercase()}?"
                        } else {
                            stringResource(R.string.action_clear).lowercase()
                        },
                        color = palette.danger,
                        onClick = {
                            if (entries.isNotEmpty()) {
                                if (confirmClear) {
                                    confirmClear = false
                                    onClear()
                                } else {
                                    confirmClear = true
                                }
                            }
                        },
                        modifier = Modifier.graphicsLayer { alpha = if (entries.isNotEmpty()) 1f else 0.42f },
                    )
                    DialogFooterGhostButton(
                        text = if (copied) "✓" else stringResource(R.string.action_copy).lowercase(),
                        color = if (copied) palette.connected else palette.textSecondary,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("serenity_logs", fullText))
                            copied = true
                        },
                    )
                }
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_close).lowercase(),
                    enabled = true,
                    onClick = { dismissWithMorph() },
                )
            }
        }
    }
}
