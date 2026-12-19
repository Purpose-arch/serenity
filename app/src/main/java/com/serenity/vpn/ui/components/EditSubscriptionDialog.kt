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
import androidx.compose.foundation.layout.padding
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
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.theme.LocalSerenePalette

/**
 * Clean, unified iOS-style dialog for editing an existing subscription's title and URL.
 */
@Composable
fun EditSubscriptionDialog(
    subscription: Subscription,
    anchorBoundsInRoot: Rect?,
    onDismissStart: () -> Unit = {},
    onDismiss: () -> Unit,
    onSave: (title: String, url: String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    val clipboard = LocalClipboardManager.current
    var title by remember(subscription.id) { mutableStateOf(subscription.title) }
    var url by remember(subscription.id) { mutableStateOf(subscription.url) }
    val canSave = title.isNotBlank() && (subscription.url.isBlank() || url.isNotBlank())
    val detectedFormat = remember(url) {
        val trimmed = url.trim()
        when {
            trimmed.startsWith("https://", ignoreCase = true) -> "https"
            trimmed.startsWith("http://", ignoreCase = true) -> "http"
            else -> null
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
                Text(
                    text = stringResource(R.string.subs_edit_title).lowercase(),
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

            DialogInsetCard(
                contentSpacing = SereneDialogTokens.ItemGap,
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
                if (subscription.url.isNotBlank()) {
                    DialogHairlineDivider()
                    DialogInsetTextField(
                        value = url,
                        onValueChange = { url = it },
                        placeholder = stringResource(R.string.subs_dialog_payload_hint).lowercase(),
                        maxLines = 4,
                        minHeight = 64.dp,
                        trailing = {
                            DialogMiniActionPill(
                                label = stringResource(R.string.action_paste).lowercase(),
                                onClick = {
                                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                        url = it
                                    }
                                },
                                accent = palette.accent,
                            )
                        },
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = SereneDialogTokens.FooterTopGap),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    color = palette.textSecondary,
                    onClick = { dismissWithMorph() },
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(),
                    enabled = canSave,
                    onClick = {
                        if (canSave) {
                            dismissWithMorph { onSave(title.trim(), url.trim()) }
                        }
                    },
                )
            }
        }
    }
}
