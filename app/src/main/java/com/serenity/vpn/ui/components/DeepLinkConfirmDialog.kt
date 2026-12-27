package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette

/**
 * Confirmation dialog shown before importing an external `serenity://` deep link (`P5-03`).
 */
@Composable
fun DeepLinkConfirmDialog(
    title: String,
    url: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val displayHost = runCatching { java.net.URI(url).host.orEmpty() }.getOrDefault("")

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = null,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Text(
                text = stringResource(R.string.deeplink_confirm_title).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            DialogInsetCard(contentPadding = 12.dp, contentSpacing = 4.dp) {
                if (title.isNotBlank()) {
                    Text(
                        text = title.lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary,
                    )
                }
                if (displayHost.isNotBlank()) {
                    Text(
                        text = displayHost.lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent,
                    )
                }
                Text(
                    text = url,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.serenity.vpn.theme.SereneMonoFontFamily),
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(R.string.deeplink_confirm_hint).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.labelMedium,
                color = palette.warning,
            )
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
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = { dismissWithMorph { onConfirm() } },
                )
            }
        }
    }
}
