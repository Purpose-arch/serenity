package com.serenity.vpn.ui.components

import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.serenity.vpn.R
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens

private data class InstalledAppItem(
    val packageName: String,
    val label: String,
)

@Composable
fun AppBypassDialog(
    selectedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onApplyRussianPreset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    var query by remember { mutableStateOf("") }

    val apps = remember {
        val pm = context.packageManager
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { it.packageName != context.packageName }
            .map { InstalledAppItem(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    val filtered = remember(query, apps, selectedPackages) {
        val q = query.trim().lowercase()
        val list = if (q.isEmpty()) apps else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        list.sortedByDescending { it.packageName in selectedPackages }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .padding(horizontal = SereneTokens.DialogMarginH)
                .sereneRowSurface(
                    shape = SereneShapes.Modal,
                    fillColor = palette.surfaceElevated,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.DialogPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.DialogGap),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.bypass_title).lowercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.textPrimary,
                )
                SereneGlassPillChip(
                    label = stringResource(R.string.bypass_preset_ru).lowercase(),
                    selected = true,
                    onClick = onApplyRussianPreset,
                )
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.bypass_search_hint).lowercase()) },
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

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
            ) {
                itemsIndexed(filtered, key = { _, app -> app.packageName }) { index, app ->
                    val checked = app.packageName in selectedPackages
                    val innerOuter = SereneTokens.concentric(SereneTokens.DialogRadius, SereneTokens.Space12)
                    val shape = SereneShapes.expressiveGroupShape(
                        index = index,
                        count = filtered.size,
                        outer = innerOuter,
                        inner = SereneShapes.GroupInnerRadius,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                            .sereneRowSurface(
                                shape = shape,
                                fillColor = if (checked) palette.accentSoft else palette.surfaceRow,
                                borderColor = if (checked) palette.accent.copy(alpha = 0.4f) else Color.Transparent,
                            )
                            .clickable { onTogglePackage(app.packageName) }
                            .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label.lowercase(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = app.packageName.lowercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                            )
                        }
                        SereneGlassCheckbox(
                            checked = checked,
                            onCheckedChange = { onTogglePackage(app.packageName) },
                        )
                    }
                }
            }

            SereneGlassPrimaryButton(
                text = stringResource(R.string.action_done, selectedPackages.size).lowercase(),
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}
