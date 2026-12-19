package com.serenity.vpn.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens

/**
 * Clean dialog for editing an existing subscription's title and URL.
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

    SereneMorphDialog(
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
        onDismiss = onDismiss,
        cardModifier = Modifier.widthIn(max = 360.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Text(
                text = stringResource(R.string.subs_edit_title).lowercase(),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )

            DialogInsetCard {
                DialogInsetTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = stringResource(R.string.subs_dialog_name_hint).lowercase(),
                    singleLine = true,
                    trailing = {
                        if (title.isNotEmpty()) {
                            DialogMiniActionPill(
                                label = "×",
                                onClick = { title = "" },
                            )
                        }
                    },
                )
                if (subscription.url.isNotBlank()) {
                    DialogHairlineDivider()
                    DialogInsetTextField(
                        value = url,
                        onValueChange = { url = it },
                        placeholder = stringResource(R.string.subs_dialog_payload_hint).lowercase(),
                        maxLines = 3,
                        trailing = {
                            DialogMiniActionPill(
                                label = stringResource(R.string.action_import).lowercase(),
                                onClick = {
                                    clipboard.getText()?.text?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                        url = it
                                    }
                                },
                            )
                        },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
            ) {
                DialogFooterGhostButton(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    color = palette.textSecondary,
                    onClick = { dismissWithMorph() },
                    modifier = Modifier.weight(1f),
                )
                DialogFooterPrimaryButton(
                    text = stringResource(R.string.action_save).lowercase(),
                    enabled = canSave,
                    onClick = {
                        if (canSave) {
                            dismissWithMorph { onSave(title.trim(), url.trim()) }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
