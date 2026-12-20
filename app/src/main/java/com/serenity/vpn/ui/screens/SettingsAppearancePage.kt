package com.serenity.vpn.ui.screens

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.AppLanguage
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.model.ThemePreset
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneGlassSwitch
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.sereneClickable

@Composable
internal fun SettingsAppearancePage(
    settings: AppSettings,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectThemePreset: (ThemePreset) -> Unit,
    onToggleLiquidGlass: () -> Unit,
    onToggleSpeedGraph: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val isSystemDark = isSystemInDarkTheme()
    val effectiveDark = when (settings.themeMode) {
        ThemeMode.AUTO -> isSystemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val brightnessLocked = settings.themePreset == ThemePreset.GRAPHITE ||
        settings.themePreset == ThemePreset.OLED_PURE

    val themeAutoLabel = stringResource(R.string.settings_theme_auto).lowercase()
    val themeDarkLabel = stringResource(R.string.settings_theme_dark).lowercase()
    val themeLightLabel = stringResource(R.string.settings_theme_light).lowercase()
    val themeModeItems = remember(themeAutoLabel, themeDarkLabel, themeLightLabel) {
        listOf(
            ThemeMode.AUTO to themeAutoLabel,
            ThemeMode.DARK to themeDarkLabel,
            ThemeMode.LIGHT to themeLightLabel,
        )
    }

    val langAutoLabel = stringResource(R.string.settings_lang_auto).lowercase()
    val langRuLabel = stringResource(R.string.settings_lang_ru).lowercase()
    val langEnLabel = stringResource(R.string.settings_lang_en).lowercase()
    val languageItems = remember(langAutoLabel, langRuLabel, langEnLabel) {
        listOf(
            AppLanguage.AUTO to langAutoLabel,
            AppLanguage.RU to langRuLabel,
            AppLanguage.EN to langEnLabel,
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = SereneTokens.ScreenPaddingH,
            vertical = SereneTokens.ScreenPaddingTop,
        ),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.SectionGap),
    ) {
        item(key = "header") {
            SettingsSubPageHeader(
                title = stringResource(R.string.settings_section_appearance),
                onBack = onBack,
            )
        }

        item(key = "theme_mode") {
            SettingsCard(title = stringResource(R.string.settings_theme)) {
                SereneLiquidSegmentedControl(
                    items = themeModeItems,
                    selected = if (brightnessLocked) ThemeMode.DARK else settings.themeMode,
                    onSelect = onSelectThemeMode,
                    height = SereneTokens.SegmentedHeight,
                    enabled = !brightnessLocked,
                )
            }
        }

        item(key = "theme_presets") {
            ThemePresetList(
                selectedPreset = settings.themePreset,
                effectiveDark = effectiveDark,
                onSelectThemePreset = onSelectThemePreset,
            )
        }

        item(key = "liquid_glass") {
            SettingsCard(title = stringResource(R.string.settings_liquid_glass)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneClickable(onClick = onToggleLiquidGlass),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_liquid_glass).lowercase(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.settings_liquid_glass_desc).lowercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                    SereneGlassSwitch(
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = { onToggleLiquidGlass() },
                    )
                }
                SettingsHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sereneClickable(onClick = onToggleSpeedGraph),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speed_graph).lowercase(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = stringResource(R.string.settings_speed_graph_desc).lowercase(),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                        )
                    }
                    SereneGlassSwitch(
                        checked = settings.showSpeedGraph,
                        onCheckedChange = { onToggleSpeedGraph() },
                    )
                }
            }
        }

        item(key = "language") {
            SettingsCard(title = stringResource(R.string.settings_language)) {
                SereneLiquidSegmentedControl(
                    items = languageItems,
                    selected = settings.language,
                    onSelect = onSelectLanguage,
                    height = SereneTokens.SegmentedHeight,
                )
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(SereneTokens.BottomBarClearance))
        }
    }
}
