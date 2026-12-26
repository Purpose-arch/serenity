package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.theme.LocalSerenePalette

/**
 * Advanced group editor controls for `selectionMode` (`AUTO_URLTEST` / `MANUAL` / `FALLBACK`),
 * multi-hop `chainDetourGroupId` with live DAG cycle validation, and quick presets (`P5-02`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubgroupAdvancedRoutingSection(
    selectionMode: SelectionMode,
    onSelectionModeChange: (SelectionMode) -> Unit,
    chainDetourGroupId: String?,
    availableDetourGroups: List<NodeGroupRule>,
    hasCycleError: Boolean,
    onSelectDetour: (String?) -> Unit,
    onApplyWifiPreset: () -> Unit,
    onApplyCellularPreset: () -> Unit,
) {
    val palette = LocalSerenePalette.current

    DialogInsetCard(contentPadding = 12.dp, contentSpacing = 8.dp) {
        Text(
            text = stringResource(R.string.subgroup_presets_label).lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DialogMiniActionPill(
                label = stringResource(R.string.subgroup_preset_wifi).lowercase(Locale.ROOT),
                onClick = onApplyWifiPreset,
                accent = palette.accent,
                active = false,
            )
            DialogMiniActionPill(
                label = stringResource(R.string.subgroup_preset_cellular).lowercase(Locale.ROOT),
                onClick = onApplyCellularPreset,
                accent = palette.connected,
                active = false,
            )
        }
    }

    DialogInsetCard(contentPadding = 12.dp, contentSpacing = 8.dp) {
        Text(
            text = stringResource(R.string.subgroup_selection_mode_label).lowercase(Locale.ROOT),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary,
        )
        SereneLiquidSegmentedControl(
            items = listOf(
                SelectionMode.AUTO_URLTEST to stringResource(R.string.subgroup_mode_auto).lowercase(Locale.ROOT),
                SelectionMode.MANUAL to stringResource(R.string.subgroup_mode_manual).lowercase(Locale.ROOT),
                SelectionMode.FALLBACK to stringResource(R.string.subgroup_mode_fallback).lowercase(Locale.ROOT),
            ),
            selected = selectionMode,
            onSelect = onSelectionModeChange,
            height = 36.dp,
        )
    }

    if (availableDetourGroups.isNotEmpty()) {
        DialogInsetCard(
            borderColor = if (hasCycleError) palette.danger.copy(alpha = 0.5f) else null,
            contentPadding = 12.dp,
            contentSpacing = 8.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.subgroup_detour_label).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = palette.textPrimary,
                )
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DialogMiniActionPill(
                    label = stringResource(R.string.subgroup_detour_none).lowercase(Locale.ROOT),
                    onClick = { onSelectDetour(null) },
                    accent = palette.textSecondary,
                    active = chainDetourGroupId == null,
                )
                availableDetourGroups.forEach { group ->
                    DialogMiniActionPill(
                        label = group.name.lowercase(Locale.ROOT),
                        onClick = { onSelectDetour(group.id) },
                        accent = palette.accent,
                        active = chainDetourGroupId == group.id,
                    )
                }
            }
            if (hasCycleError) {
                Text(
                    text = stringResource(R.string.subgroup_detour_cycle_error).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.danger,
                )
            }
        }
    }
}
