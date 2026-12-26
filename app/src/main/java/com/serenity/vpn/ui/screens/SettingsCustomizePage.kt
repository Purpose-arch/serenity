package com.serenity.vpn.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.UiCustomizationSettings
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface

@Composable
internal fun SettingsCustomizePage(
    ui: UiCustomizationSettings,
    onUpdateUi: (UiCustomizationSettings) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = SereneTokens.ScreenPaddingH,
            vertical = SereneTokens.ScreenPaddingTop,
        ),
        verticalArrangement = Arrangement.spacedBy(SereneTokens.SectionGap),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsSubPageHeader(
                    title = stringResource(R.string.settings_customize_ui),
                    onBack = onBack,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.customize_reset).lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                    modifier = Modifier
                        .sereneRowSurface(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.accentSoft,
                            borderColor = palette.accent.copy(alpha = 0.25f),
                        )
                        .sereneClickable { onUpdateUi(UiCustomizationSettings()) }
                        .padding(horizontal = SereneTokens.Space12, vertical = SereneTokens.Space4 + 2.dp),
                )
            }
        }

        item(key = "section_home") {
            SettingsCard(title = stringResource(R.string.customize_section_home)) {
                Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4)) {
                    ToggleRow(
                        label = stringResource(R.string.customize_home_node_pill),
                        checked = ui.showHomeNodePill,
                        onToggle = { onUpdateUi(ui.copy(showHomeNodePill = !ui.showHomeNodePill)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_home_speed_strip),
                        checked = ui.showHomeSpeedStrip,
                        onToggle = { onUpdateUi(ui.copy(showHomeSpeedStrip = !ui.showHomeSpeedStrip)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_home_route_capsule),
                        checked = ui.showHomeRouteCapsule,
                        onToggle = { onUpdateUi(ui.copy(showHomeRouteCapsule = !ui.showHomeRouteCapsule)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_home_clean_header),
                        checked = ui.hideDuplicateHeaderFlag,
                        onToggle = { onUpdateUi(ui.copy(hideDuplicateHeaderFlag = !ui.hideDuplicateHeaderFlag)) },
                    )
                }
            }
        }

        item(key = "section_servers") {
            SettingsCard(title = stringResource(R.string.customize_section_servers)) {
                Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4)) {
                    ToggleRow(
                        label = stringResource(R.string.customize_srv_groups_pinned),
                        checked = ui.pinServerGroups,
                        onToggle = { onUpdateUi(ui.copy(pinServerGroups = !ui.pinServerGroups)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_srv_hero_selected),
                        checked = ui.highlightActiveServerCard,
                        onToggle = { onUpdateUi(ui.copy(highlightActiveServerCard = !ui.highlightActiveServerCard)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_srv_compact_rows),
                        checked = ui.compactServerRows,
                        onToggle = { onUpdateUi(ui.copy(compactServerRows = !ui.compactServerRows)) },
                    )
                }
            }
        }

        item(key = "section_subs") {
            SettingsCard(title = stringResource(R.string.customize_section_subs)) {
                Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4)) {
                    ToggleRow(
                        label = stringResource(R.string.customize_sub_qr_icon),
                        checked = ui.useQrIconButton,
                        onToggle = { onUpdateUi(ui.copy(useQrIconButton = !ui.useQrIconButton)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_sub_summary),
                        checked = ui.showSubsSummary,
                        onToggle = { onUpdateUi(ui.copy(showSubsSummary = !ui.showSubsSummary)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_sub_bar_pct),
                        checked = ui.showQuotaPercent,
                        onToggle = { onUpdateUi(ui.copy(showQuotaPercent = !ui.showQuotaPercent)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_sub_last_sync),
                        checked = ui.showSubLastSync,
                        onToggle = { onUpdateUi(ui.copy(showSubLastSync = !ui.showSubLastSync)) },
                    )
                }
            }
        }

        item(key = "section_settings") {
            SettingsCard(title = stringResource(R.string.customize_section_settings)) {
                Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4)) {
                    ToggleRow(
                        label = stringResource(R.string.customize_set_swatches),
                        checked = ui.showThemeSwatches,
                        onToggle = { onUpdateUi(ui.copy(showThemeSwatches = !ui.showThemeSwatches)) },
                    )
                    SettingsHairlineDivider()
                    ToggleRow(
                        label = stringResource(R.string.customize_set_page),
                        checked = ui.enableCustomizePage,
                        onToggle = { onUpdateUi(ui.copy(enableCustomizePage = !ui.enableCustomizePage)) },
                    )
                }
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(SereneTokens.BottomBarClearance))
        }
    }
}
