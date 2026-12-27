package com.serenity.vpn.ui.components

import java.util.Locale

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_IMPORT_FILE_BYTES = 5 * 1024 * 1024
private val BASE64_PAYLOAD_REGEX = Regex("^[A-Za-z0-9+/=_-]{16,}$")
private val KNOWN_PROXY_SCHEMES = setOf(
    "vless", "vmess", "trojan", "ss", "ssr",
    "hysteria2", "hy2", "tuic", "wg", "wireguard",
    "socks", "socks5", "anytls", "naive",
)

internal fun isValidSubscriptionHttpUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("https://", ignoreCase = true) && !trimmed.startsWith("http://", ignoreCase = true)) {
        return false
    }
    return runCatching {
        val uri = Uri.parse(trimmed)
        !uri.host.isNullOrBlank()
    }.getOrDefault(false)
}

/**
 * Clean, fast, iOS-style morphing subscription import dialog.
 * - Live source format badge (`https` / `uri` / `base64`).
 * - Grouped inset fields with paste button and basic URL/payload validation.
 * - Dimmed primary button while payload is empty or invalid.
 */
@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, urlOrPayload: String) -> Unit,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }

    val trimmed = payload.trim()
    val detectedFormat = remember(trimmed) {
        when {
            trimmed.isEmpty() -> null
            isValidSubscriptionHttpUrl(trimmed) ->
                if (trimmed.startsWith("https://", ignoreCase = true)) "https" else "http"
            trimmed.contains("://") -> {
                val scheme = trimmed.substringBefore("://").lowercase(Locale.ROOT)
                if (scheme in KNOWN_PROXY_SCHEMES) scheme.take(12) else null
            }
            BASE64_PAYLOAD_REGEX.matches(trimmed) -> "base64"
            else -> null
        }
    }
    val canImport = detectedFormat != null

    val filePicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(16 * 1024)
                            var total = 0
                            while (true) {
                                val n = stream.read(buf)
                                if (n < 0) break
                                total += n
                                if (total > MAX_IMPORT_FILE_BYTES) return@use null
                                out.write(buf, 0, n)
                            }
                            out.toString(Charsets.UTF_8.name())
                        }
                    }.getOrNull()?.trim()
                }
                if (!content.isNullOrEmpty()) {
                    payload = content
                    if (title.isBlank()) {
                        title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.').orEmpty()
                    }
                }
            }
        }
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            // Header with live detected source badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subs_dialog_title).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DialogMiniActionPill(
                        label = stringResource(R.string.action_file).lowercase(Locale.ROOT),
                        onClick = { filePicker.launch(arrayOf("text/*", "application/json", "application/x-yaml", "*/*")) },
                        accent = palette.accent,
                    )
                    AnimatedVisibility(
                        visible = detectedFormat != null,
                        enter = scaleIn(SereneMotion.SpatialFast, initialScale = 0.85f) + fadeIn(SereneMotion.ExitFadeTween),
                        exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.82f) + fadeOut(SereneMotion.ExitPopFadeTween),
                    ) {
                        if (detectedFormat != null) {
                            DialogMiniActionPill(
                                label = detectedFormat,
                                onClick = null,
                                accent = palette.accent,
                                active = true,
                            )
                        }
                    }
                }
            }

            // Grouped inset form card
            DialogInsetCard(
                contentSpacing = SereneDialogTokens.ItemGap,
            ) {
                DialogInsetTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = stringResource(R.string.subs_dialog_name_hint).lowercase(Locale.ROOT),
                    singleLine = true,
                    trailing = if (title.isNotEmpty()) {
                        {
                            DialogMiniActionPill(
                                label = "×",
                                onClick = { title = "" },
                            )
                        }
                    } else {
                        null
                    },
                )


                DialogInsetTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    placeholder = stringResource(R.string.subs_dialog_payload_hint).lowercase(Locale.ROOT),
                    singleLine = false,
                    minHeight = 104.dp,
                    maxLines = 6,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    trailing = {
                        if (payload.isNotEmpty()) {
                            DialogMiniActionPill(
                                label = "×",
                                onClick = { payload = "" },
                            )
                        } else {
                            DialogMiniActionPill(
                                label = stringResource(R.string.action_paste).lowercase(Locale.ROOT),
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                    if (!text.isNullOrEmpty()) {
                                        payload = text
                                    }
                                },
                                accent = palette.accent,
                            )
                        }
                    },
                )
            }

            // Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_cancel).lowercase(Locale.ROOT),
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                    onClick = { dismissWithMorph() },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_import).lowercase(Locale.ROOT),
                    enabled = canImport,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = {
                        if (canImport) {
                            val t = title
                            val p = payload
                            dismissWithMorph { onAdd(t, p) }
                        }
                    },
                )
            }
        }
    }
}
