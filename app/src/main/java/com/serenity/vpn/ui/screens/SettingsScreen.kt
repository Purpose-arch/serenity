package com.serenity.vpn.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.AppLanguage
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.rules.RuleSetValidator
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.ui.components.AppBypassDialog
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneTactileCapsule

@Composable
fun SettingsScreen(
    settings: AppSettings,
    bypassPackages: Set<String>,
    privateDnsConflict: Boolean,
    onSelectRouteMode: (RouteMode) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectIpv6Mode: (Ipv6Mode) -> Unit,
    onSelectMtu: (Int) -> Unit,
    onToggleFakeIp: () -> Unit,
    onToggleAntiQuic: () -> Unit,
    onToggleAutoConnect: () -> Unit,
    onToggleBypassPackage: (String) -> Unit,
    onApplyRussianBypassPreset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    var showBypassDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.tab_settings).lowercase(),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textPrimary,
        )

        SettingsCard(title = "режим маршрутизации") {
            CapsuleSelectorRow(
                items = listOf(RouteMode.RULE to "rule", RouteMode.GLOBAL to "global", RouteMode.DIRECT to "direct"),
                selected = settings.routeMode,
                onSelect = onSelectRouteMode,
            )
            if (privateDnsConflict) {
                Text(
                    text = "private dns конфликт",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        SettingsCard(title = "сеть и dns") {
            ToggleRow("fakeip", settings.fakeIpEnabled) { onToggleFakeIp() }
            ToggleRow("анти-quic (тспу)", settings.antiQuicEnabled) { onToggleAntiQuic() }
            ToggleRow("автоподключение при запуске", settings.autoConnectOnLaunch) { onToggleAutoConnect() }
            Text("ipv6", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
            CapsuleSelectorRow(
                items = listOf(
                    Ipv6Mode.OFF to "off",
                    Ipv6Mode.PREFER_IPV4 to "prefer v4",
                    Ipv6Mode.AUTO to "auto",
                    Ipv6Mode.ON to "on",
                ),
                selected = settings.ipv6Mode,
                onSelect = onSelectIpv6Mode,
            )
            Text("tun mtu", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
            CapsuleSelectorRow(
                items = listOf(1280 to "1280", 1360 to "1360", 1400 to "1400", 1420 to "1420", 1500 to "1500"),
                selected = settings.tunMtu,
                onSelect = onSelectMtu,
            )
            Text(
                text = "правила .srs: ${RuleSetValidator.BUNDLED_RULE_SETS.size} набора (12ч)",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
        }

        SettingsCard(title = "обход vpn (без root)") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneTactileCapsule(shape = SereneShapes.Inner, pressScale = 1.03f, glowColor = palette.glow)
                    .background(palette.background.copy(alpha = 0.4f), SereneShapes.Inner)
                    .clickable { showBypassDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("исключения приложений", style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
                Text("${bypassPackages.size}", style = MaterialTheme.typography.labelLarge, color = palette.accent)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .sereneTactileCapsule(shape = SereneShapes.Inner, pressScale = 1.03f, glowColor = palette.glow)
                    .background(palette.background.copy(alpha = 0.4f), SereneShapes.Inner)
                    .clickable {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                },
                            )
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text("отключить оптимизацию батареи", style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
            }
        }

        SettingsCard(title = "тема") {
            CapsuleSelectorRow(
                items = listOf(ThemeMode.AUTO to "авто", ThemeMode.DARK to "тёмная", ThemeMode.LIGHT to "светлая"),
                selected = settings.themeMode,
                onSelect = onSelectThemeMode,
            )
        }

        SettingsCard(title = "язык") {
            CapsuleSelectorRow(
                items = listOf(AppLanguage.AUTO to "авто", AppLanguage.RU to "ru", AppLanguage.EN to "en"),
                selected = settings.language,
                onSelect = onSelectLanguage,
            )
        }
    }

    if (showBypassDialog) {
        AppBypassDialog(
            selectedPackages = bypassPackages,
            onTogglePackage = onToggleBypassPackage,
            onApplyRussianPreset = onApplyRussianBypassPreset,
            onDismiss = { showBypassDialog = false },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sereneGlass(
                shape = SereneShapes.Outer,
                fillColor = palette.surfaceGlass,
                rimTop = palette.rimTop,
                rimBottom = palette.rimBottom,
            )
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
        )
        content()
    }
}

@Composable
private fun ToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge, color = palette.textPrimary)
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun <T> CapsuleSelectorRow(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(palette.background.copy(alpha = 0.45f), SereneShapes.Capsule)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (value, label) ->
            val isSelected = value == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .sereneTactileCapsule(
                        shape = SereneShapes.Capsule,
                        pressScale = 1.04f,
                        glowColor = palette.glow,
                        glowAlpha = 0.16f,
                    )
                    .background(
                        color = if (isSelected) palette.accentSoft else palette.background.copy(alpha = 0f),
                        shape = SereneShapes.Capsule,
                    )
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = { onSelect(value) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) palette.accent else palette.textSecondary,
                )
            }
        }
    }
}
