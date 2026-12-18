package com.serenity.vpn.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens

@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, urlOrPayload: String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var title by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SereneTokens.DialogMarginH)
                .sereneRowSurface(
                    shape = SereneShapes.Modal,
                    fillColor = palette.surfaceElevated,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.DialogPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            Text(
                text = stringResource(R.string.subs_dialog_title).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.subs_dialog_name_hint).lowercase()) },
                singleLine = true,
                shape = SereneShapes.Inner,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.rimTop,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.textSecondary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = payload,
                onValueChange = { payload = it },
                label = { Text(stringResource(R.string.subs_dialog_payload_hint).lowercase()) },
                minLines = 3,
                maxLines = 5,
                shape = SereneShapes.Inner,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.rimTop,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    focusedLabelColor = palette.accent,
                    unfocusedLabelColor = palette.textSecondary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.action_cancel).lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        )
                        .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.PillPaddingV + 2.dp),
                )
                SereneGlassPrimaryButton(
                    text = stringResource(R.string.action_import).lowercase(),
                    onClick = {
                        if (payload.isNotBlank()) {
                            onAdd(title, payload)
                            onDismiss()
                        }
                    },
                )
            }
        }
    }
}
