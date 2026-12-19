package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

/**
 * Redesigned from scratch: clean, fast, iOS/Craft-style morphing subscription import dialog.
 * - Live source format badge (`https` / `uri` / `base64`).
 * - Grouped inset fields with zero Material floating-label lag.
 * - One-tap clipboard paste & clear actions.
 * - Dimmed primary button while payload is empty.
 */
@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, urlOrPayload: String) -> Unit,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val clipboard = LocalClipboardManager.current
    var title by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }

    val trimmed = payload.trim()
    val canImport = trimmed.isNotEmpty()
    val detectedFormat = remember(trimmed) {
        when {
            trimmed.isEmpty() -> null
            trimmed.startsWith("https://", ignoreCase = true) -> "https"
            trimmed.startsWith("http://", ignoreCase = true) -> "http"
            trimmed.contains("://") -> trimmed.substringBefore("://").lowercase().take(12)
            trimmed.length >= 16 -> "base64"
            else -> null
        }
    }

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header with live detected source badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subs_dialog_title).lowercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                )
                AnimatedVisibility(
                    visible = detectedFormat != null,
                    enter = scaleIn(SereneMotion.SpatialFast, initialScale = 0.85f) + fadeIn(SereneMotion.ExitFadeTween),
                    exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.82f) + fadeOut(SereneMotion.ExitPopFadeTween),
                ) {
                    if (detectedFormat != null) {
                        DialogMiniActionPill(
                            label = detectedFormat,
                            onClick = {},
                            accent = palette.accent,
                            active = true,
                        )
                    }
                }
            }

            // Grouped inset form card
            DialogInsetCard(
                contentSpacing = 10.dp,
            ) {
                DialogInsetTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = stringResource(R.string.subs_dialog_name_hint).lowercase(),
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

                DialogHairlineDivider()

                DialogInsetTextField(
                    value = payload,
                    onValueChange = { payload = it },
                    placeholder = stringResource(R.string.subs_dialog_payload_hint).lowercase(),
                    singleLine = false,
                    minHeight = 96.dp,
                    maxLines = 6,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (payload.isNotEmpty()) {
                        DialogMiniActionPill(
                            label = "×",
                            onClick = { payload = "" },
                        )
                    }
                    DialogMiniActionPill(
                        label = stringResource(R.string.action_paste).lowercase(),
                        onClick = {
                            val clipText = clipboard.getText()?.text
                            if (!clipText.isNullOrBlank()) {
                                payload = clipText.trim()
                            }
                        },
                        accent = palette.accent,
                        active = payload.isEmpty(),
                    )
                }
            }

            // Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    color = palette.textSecondary,
                    onClick = { dismissWithMorph() },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_import).lowercase(),
                    enabled = canImport,
                    onClick = {
                        val t = title
                        val p = payload
                        dismissWithMorph { onAdd(t, p) }
                    },
                )
            }
        }
    }
}
