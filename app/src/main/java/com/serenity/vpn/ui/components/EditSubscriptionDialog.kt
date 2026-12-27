package com.serenity.vpn.ui.components

import java.util.Locale

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current
    var title by remember(subscription.id) { mutableStateOf(subscription.title) }
    var url by remember(subscription.id) { mutableStateOf(subscription.url) }
    val urlValid = remember(url, subscription.url) {
        subscription.url.isBlank() || isValidSubscriptionHttpUrl(url)
    }
    val canSave = title.isNotBlank() && urlValid
    val detectedFormat = remember(url) {
        val trimmed = url.trim()
        when {
            !isValidSubscriptionHttpUrl(trimmed) -> null
            trimmed.startsWith("https://", ignoreCase = true) -> "https"
            else -> "http"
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
                horizontalArrangement = Arrangement.spacedBy(SereneDialogTokens.FooterButtonGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subs_edit_title).lowercase(Locale.ROOT),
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
                            onClick = null,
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
                if (subscription.url.isNotBlank()) {
                    DialogInsetTextField(
                        value = url,
                        onValueChange = { url = it },
                        placeholder = stringResource(R.string.subs_dialog_payload_hint).lowercase(Locale.ROOT),
                        maxLines = 4,
                        minHeight = 64.dp,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                        trailing = {
                            DialogMiniActionPill(
                                label = stringResource(R.string.action_paste).lowercase(Locale.ROOT),
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                    if (!text.isNullOrEmpty()) {
                                        url = text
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
                    text = stringResource(R.string.action_save).lowercase(Locale.ROOT),
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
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
