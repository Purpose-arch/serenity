package com.serenity.vpn.ui.components

import java.util.Locale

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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.serenity.vpn.data.PipelineDiagnosticRunner
import com.serenity.vpn.data.PipelineStep
import com.serenity.vpn.data.PipelineStepStatus
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    onOpenActiveConnections: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var filterErrorsOnly by remember { mutableStateOf(false) }
    var pipelineSteps by remember { mutableStateOf(PipelineDiagnosticRunner.initialSteps()) }
    var checkingPipeline by remember { mutableStateOf(false) }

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

    val noEntriesLabel = stringResource(R.string.logs_no_entries)
    val fullText = remember(filteredEntries, noEntriesLabel) {
        buildString {
            append("serenity ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            if (filteredEntries.isEmpty()) {
                append(noEntriesLabel)
            } else {
                filteredEntries.forEach { append(it).append('\n') }
            }
        }.trimEnd()
    }

    val diagnosticReport = remember(entries) {
        buildDiagnosticReport(entries)
    }
    var reportCopied by remember { mutableStateOf(false) }

    LaunchedEffect(reportCopied) {
        if (reportCopied) {
            delay(1800L)
            reportCopied = false
        }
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
                        text = stringResource(R.string.logs_title).lowercase(Locale.ROOT),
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
                        label = stringResource(if (filterErrorsOnly) R.string.logs_filter_errors else R.string.logs_filter_all).lowercase(Locale.ROOT),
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

            val lastErrorLine = remember(entries) {
                entries.lastOrNull { line ->
                    line.contains("ERR", ignoreCase = true) ||
                        line.contains("FAIL", ignoreCase = true) ||
                        line.contains("CRASH", ignoreCase = true) ||
                        line.contains("timeout", ignoreCase = true)
                }
            }
            val translatedHint = remember(lastErrorLine) {
                lastErrorLine?.let { com.serenity.vpn.vpn.CoreErrorTranslator.classify(it) }
            }
            val isRu = androidx.compose.ui.platform.LocalConfiguration.current.locales.get(0)?.language == "ru"

            DialogInsetCard(contentPadding = 10.dp, contentSpacing = 8.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    pipelineSteps.forEach { step ->
                        val stepLabelRes = when (step.step) {
                            PipelineStep.DEVICE -> R.string.logs_diag_step_device
                            PipelineStep.DNS -> R.string.logs_diag_step_dns
                            PipelineStep.PROXY -> R.string.logs_diag_step_proxy
                            PipelineStep.SITE -> R.string.logs_diag_step_site
                        }
                        val stepColor = when (step.status) {
                            PipelineStepStatus.OK -> palette.connected
                            PipelineStepStatus.WARN -> palette.warning
                            PipelineStepStatus.FAIL -> palette.danger
                            PipelineStepStatus.CHECKING -> palette.accent
                            PipelineStepStatus.IDLE -> palette.textSecondary
                        }
                        val cellBg = if (step.status != PipelineStepStatus.IDLE) {
                            stepColor.copy(alpha = 0.14f)
                        } else {
                            palette.background.copy(alpha = if (palette.isDark) 0.35f else 0.55f)
                        }
                        val cellBorder = if (step.status != PipelineStepStatus.IDLE) {
                            stepColor.copy(alpha = 0.35f)
                        } else {
                            palette.rimTop.copy(alpha = 0.45f)
                        }
                        val msText = when {
                            step.status == PipelineStepStatus.CHECKING -> "…"
                            step.latencyMs != null -> "${step.latencyMs}ms"
                            else -> "—"
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .sereneRowSurface(
                                    shape = com.serenity.vpn.theme.SereneShapes.Small,
                                    fillColor = cellBg,
                                    borderColor = cellBorder,
                                    borderWidth = 0.65.dp,
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(stepLabelRes).lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (step.status != PipelineStepStatus.IDLE) stepColor else palette.textSecondary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                text = msText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                    fontSize = 10.sp,
                                ),
                                color = if (step.status != PipelineStepStatus.IDLE) stepColor else palette.textSecondary.copy(alpha = 0.72f),
                                maxLines = 1,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogMiniActionPill(
                        label = stringResource(
                            if (checkingPipeline) R.string.logs_diag_checking else R.string.logs_diag_check,
                        ).lowercase(Locale.ROOT),
                        accent = palette.accent,
                        active = checkingPipeline,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (!checkingPipeline) {
                                checkingPipeline = true
                                scope.launch {
                                    pipelineSteps = PipelineDiagnosticRunner.runAll(context) { progress ->
                                        pipelineSteps = progress
                                    }
                                    checkingPipeline = false
                                }
                            }
                        },
                    )
                    if (onOpenActiveConnections != null) {
                        DialogMiniActionPill(
                            label = stringResource(R.string.logs_open_connections).lowercase(Locale.ROOT),
                            accent = palette.textSecondary,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenActiveConnections,
                        )
                    }
                }
                val failedStep = pipelineSteps.firstOrNull {
                    it.status == PipelineStepStatus.FAIL || it.status == PipelineStepStatus.WARN
                }
                if (failedStep != null) {
                    val detail = if (isRu) failedStep.detailRu else failedStep.detailEn
                    if (detail.isNotBlank()) {
                        Text(
                            text = detail.lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (failedStep.status == PipelineStepStatus.FAIL) palette.danger else palette.warning,
                        )
                    }
                } else if (translatedHint != null) {
                    Text(
                        text = if (isRu) translatedHint.messageRu else translatedHint.messageEn,
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.danger,
                    )
                }
            }

            DialogInsetCard(
                contentPadding = 10.dp,
            ) {
                if (filteredEntries.isEmpty()) {
                    Text(
                        text = stringResource(R.string.logs_empty).lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 300.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(
                            items = filteredEntries,
                            key = { index, line -> "$index:${line.hashCode()}" },
                        ) { _, line ->
                            val compactLine = remember(line) { formatCompactLogLine(line) }
                            Text(
                                text = compactLine,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                    lineHeight = 15.sp,
                                ),
                                color = when {
                                    line.contains("ERR", ignoreCase = true) ||
                                        line.contains("FAIL", ignoreCase = true) ||
                                        line.contains("CRASH", ignoreCase = true) -> palette.danger
                                    line.contains("WARN", ignoreCase = true) -> palette.warning
                                    else -> palette.textPrimary.copy(alpha = 0.90f)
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
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (confirmClear) {
                        DialogFooterGhostButton(
                            text = "${stringResource(R.string.action_clear).lowercase(Locale.ROOT)}?",
                            color = palette.danger,
                            onClick = {
                                confirmClear = false
                                onClear()
                            },
                        )
                    } else {
                        Icon(
                            imageVector = SereneIcons.Trash,
                            contentDescription = stringResource(R.string.action_clear),
                            tint = palette.danger.copy(alpha = if (entries.isNotEmpty()) 1f else 0.38f),
                            modifier = Modifier
                                .size(34.dp)
                                .sereneClickable {
                                    if (entries.isNotEmpty()) confirmClear = true
                                }
                                .padding(7.dp),
                        )
                    }
                    Icon(
                        imageVector = if (copied) SereneIcons.Check else SereneIcons.Copy,
                        contentDescription = stringResource(R.string.action_copy),
                        tint = if (copied) palette.connected else palette.textSecondary,
                        modifier = Modifier
                            .size(34.dp)
                            .sereneClickable {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("serenity_logs", fullText))
                                copied = true
                            }
                            .padding(7.dp),
                    )
                    DialogFooterGhostButton(
                        text = if (reportCopied) "✓" else stringResource(R.string.logs_report).lowercase(Locale.ROOT),
                        color = if (reportCopied) palette.connected else palette.accent,
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("serenity_diagnostic_report", diagnosticReport))
                            reportCopied = true
                        },
                    )
                }
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_close).lowercase(Locale.ROOT),
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = { dismissWithMorph() },
                )
            }
        }
    }
}

private val REDACT_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
private val REDACT_UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
private val RAW_EPOCH_PREFIX = Regex("""^(\d{13})\s*\|\s*""")

private fun formatCompactLogLine(raw: String): String {
    val match = RAW_EPOCH_PREFIX.find(raw)
    return if (match != null) {
        val millis = match.groupValues[1].toLongOrNull() ?: return raw
        val fmt = java.text.SimpleDateFormat("HH:mm:ss", Locale.ROOT)
        val rest = raw.substring(match.range.last + 1).replace(" | ", " · ")
        "${fmt.format(java.util.Date(millis))}  $rest"
    } else {
        raw.replace(" | ", " · ")
    }
}

internal fun buildDiagnosticReport(entries: List<String>): String = buildString {
    appendLine("Serenity Diagnostic Report")
    appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("Android: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
    appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
    appendLine("ABI: ${android.os.Build.SUPPORTED_ABIS.joinToString(", ")}")
    appendLine("---")
    val tail = entries.takeLast(100)
    if (tail.isEmpty()) {
        appendLine("(no entries)")
    } else {
        tail.forEach { line ->
            val sanitized = line
                .replace(REDACT_URL_REGEX, "[redacted-url]")
                .replace(REDACT_UUID_REGEX, "[redacted-uuid]")
            appendLine(sanitized)
        }
    }
}.trimEnd()
