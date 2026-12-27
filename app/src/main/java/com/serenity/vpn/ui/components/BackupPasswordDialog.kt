package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette

/**
 * Password prompt for AES-256-GCM encrypted backup export/import (`P5-01`).
 */
@Composable
fun BackupPasswordDialog(
    isExport: Boolean,
    errorMessage: String? = null,
    anchorBoundsInRoot: Rect? = null,
    onDismissStart: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirm: (password: String?) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var password by remember { mutableStateOf("") }
    val minLengthOk = password.isEmpty() || password.length >= 6
    val canConfirm = if (isExport) minLengthOk else password.length >= 6

    SereneMorphDialog(
        onDismiss = onDismiss,
        anchorBoundsInRoot = anchorBoundsInRoot,
        onDismissStart = onDismissStart,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SereneDialogTokens.SectionGap),
        ) {
            Text(
                text = stringResource(
                    if (isExport) R.string.backup_encrypt_title else R.string.backup_decrypt_title,
                ).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            Text(
                text = stringResource(
                    if (isExport) R.string.backup_encrypt_hint else R.string.backup_decrypt_hint,
                ).lowercase(Locale.ROOT),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
            DialogInsetCard(contentSpacing = SereneDialogTokens.ItemGap) {
                DialogInsetTextField(
                    value = password,
                    onValueChange = { password = it },
                    placeholder = stringResource(R.string.backup_password_placeholder).lowercase(Locale.ROOT),
                    singleLine = true,
                    isError = !errorMessage.isNullOrBlank(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                    ),
                )
            }
            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage.lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.danger,
                )
            } else if (password.isNotEmpty() && password.length < 6) {
                Text(
                    text = stringResource(R.string.backup_password_min_len).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.warning,
                )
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
                    text = stringResource(
                        if (isExport) R.string.action_save else R.string.action_import,
                    ).lowercase(Locale.ROOT),
                    enabled = canConfirm,
                    modifier = Modifier.weight(1f),
                    fillWidth = true,
                    onClick = {
                        val pwd = password.takeIf { it.isNotEmpty() }
                        dismissWithMorph { onConfirm(pwd) }
                    },
                )
            }
        }
    }
}
