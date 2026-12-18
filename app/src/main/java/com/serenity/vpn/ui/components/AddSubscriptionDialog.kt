package com.serenity.vpn.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onAdd: (title: String, urlOrPayload: String) -> Unit,
) {
    val palette = LocalSerenePalette.current
    var title by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceElevated,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "добавить подписку",
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("название (необязательно)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = payload,
                onValueChange = { payload = it },
                label = { Text("https-ссылка, base64 или uri") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "hwid никогда не отправляется без вашего явного включения",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "отмена",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(8.dp),
                )
                Box(
                    modifier = Modifier
                        .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.05f, glowColor = palette.glow)
                        .background(palette.accent, SereneShapes.Capsule)
                        .clickable {
                            if (payload.isNotBlank()) {
                                onAdd(title, payload)
                                onDismiss()
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "импорт",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.background,
                    )
                }
            }
        }
    }
}
