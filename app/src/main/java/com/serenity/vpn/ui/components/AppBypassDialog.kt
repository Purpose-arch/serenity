package com.serenity.vpn.ui.components

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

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

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.8f)
                .sereneGlass(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceElevated,
                    rimTop = palette.rimTop,
                    rimBottom = palette.rimBottom,
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("исключения vpn", style = MaterialTheme.typography.headlineSmall, color = palette.textPrimary)
                Box(
                    modifier = Modifier
                        .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.04f, glowColor = palette.glow)
                        .background(palette.accentSoft, SereneShapes.Capsule)
                        .clickable { onApplyRussianPreset() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text("рф-пресет", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("поиск приложения") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(filtered, key = { it.packageName }) { app ->
                    val checked = app.packageName in selectedPackages
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (checked) palette.accentSoft else palette.background.copy(alpha = 0.25f),
                                SereneShapes.Inner,
                            )
                            .clickable { onTogglePackage(app.packageName) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label.lowercase(), style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                            Text(app.packageName, style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
                        }
                        Checkbox(checked = checked, onCheckedChange = { onTogglePackage(app.packageName) })
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .sereneTactileCapsule(shape = SereneShapes.Capsule, pressScale = 1.05f, glowColor = palette.glow)
                    .background(palette.accent, SereneShapes.Capsule)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Text("готово (${selectedPackages.size})", style = MaterialTheme.typography.labelLarge, color = palette.background)
            }
        }
    }
}
