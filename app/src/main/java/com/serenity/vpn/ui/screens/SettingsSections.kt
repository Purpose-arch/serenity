package com.serenity.vpn.ui.screens

import java.util.Locale

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.ThemePreset
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.theme.resolveSerenePalette
import com.serenity.vpn.ui.components.SereneGlassPillChip
import com.serenity.vpn.ui.components.SereneGlassSwitch
import com.serenity.vpn.ui.components.SereneHairlineDivider
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SereneSectionLabel
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@Composable
internal fun SettingsHairlineDivider() {
    SereneHairlineDivider()
}

@Composable
internal fun SettingsCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!title.isNullOrBlank()) {
            SereneSectionLabel(text = title)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .sereneRowSurface(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceRow,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.CardInnerGap),
        ) {
            content()
        }
    }
}

@Composable
internal fun ThemePresetList(
    selectedPreset: ThemePreset,
    effectiveDark: Boolean,
    onSelectThemePreset: (ThemePreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val palette = LocalSerenePalette.current
    val previewPalettes = remember(context, effectiveDark) {
        ThemePreset.entries.associateWith { preset ->
            resolveSerenePalette(context, preset, effectiveDark)
        }
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
    ) {
        val presets = ThemePreset.entries
        presets.forEachIndexed { index, preset ->
            val active = selectedPreset == preset
            val preview = previewPalettes.getValue(preset)
            val rowShape = SereneShapes.expressiveGroupShape(index, presets.size)
            val rowBg by animateColorAsState(
                targetValue = if (active) palette.accentSoft else palette.surfaceRow,
                animationSpec = SereneMotion.ColorTween,
                label = "ThemeRowBg",
            )
            val label = when (preset) {
                ThemePreset.IOS_CLASSIC -> stringResource(R.string.theme_ios_classic)
                ThemePreset.IOS_26_GLASS -> stringResource(R.string.theme_ios_26)
                ThemePreset.GRAPHITE -> stringResource(R.string.theme_graphite)
                ThemePreset.MATERIAL_YOU -> stringResource(R.string.theme_material_you)
                ThemePreset.OLED_PURE -> stringResource(R.string.theme_oled_pure)
            }.lowercase(Locale.ROOT)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                    .semantics {
                        role = Role.RadioButton
                        selected = active
                    }
                    .sereneTactileCapsule(
                        shape = rowShape,
                        pressScale = 1.015f,
                        maxDragDp = 3f,
                        glowColor = preview.accent,
                        glowAlpha = 0.14f,
                    )
                    .sereneRowSurface(
                        shape = rowShape,
                        fillColor = rowBg,
                        borderColor = if (active) palette.accent.copy(alpha = 0.45f) else Color.Transparent,
                        borderWidth = 0.75.dp,
                    )
                    .sereneClickable { onSelectThemePreset(preset) }
                    .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val swatches = remember(preview) {
                    listOf(preview.background, preview.surfaceRow, preview.accent)
                }
                Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    swatches.forEach { swatch ->
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(0.8.dp, palette.rimTop, CircleShape),
                        )
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) palette.accent else palette.textPrimary,
                    modifier = Modifier.weight(1f),
                )
                AnimatedVisibility(
                    visible = active,
                    enter = scaleIn(
                        SereneMotion.SpatialFast,
                    ) + fadeIn(tween(160, easing = SereneMotion.FluidSheetEase)),
                    exit = scaleOut(SereneMotion.ExitPopScaleTween, targetScale = 0.72f) + fadeOut(SereneMotion.ExitPopFadeTween),
                ) {
                    Icon(
                        imageVector = SereneIcons.Check,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(SereneTokens.IconInline),
                    )
                }
            }
        }
    }
}

/**
 * Renders a [SereneLiquidSegmentedControl] on normal widths (>= 360dp),
 * and gracefully wraps into [SereneGlassPillChip] rows on narrow displays (< 360dp)
 * when there are 4 or more options so labels never clip.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> AdaptiveSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    height: Dp = SereneTokens.SegmentedCompactHeight,
    enabled: Boolean = true,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    if (items.size >= 4 && screenWidthDp < 360) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            items.forEach { (value, label) ->
                SereneGlassPillChip(
                    label = label,
                    selected = value == selected,
                    enabled = enabled,
                    onClick = { onSelect(value) },
                )
            }
        }
    } else {
        SereneLiquidSegmentedControl(
            items = items,
            selected = selected,
            onSelect = onSelect,
            height = height,
            enabled = enabled,
        )
    }
}

@Composable
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .sereneTactileCapsule(
                shape = SereneShapes.Small,
                pressScale = 1.015f,
                maxDragDp = 2f,
                glowColor = palette.accent,
                glowAlpha = 0.08f,
            )
            .sereneClickable(onClick = onToggle),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f),
        )
        SereneGlassSwitch(
            checked = checked,
            onCheckedChange = { onToggle() },
        )
    }
}

@Composable
internal fun SettingsSubPageHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(SereneTokens.HeaderHeight)
            .padding(horizontal = SereneTokens.HeaderTitleInset)
            .sereneClickable(onClick = onBack),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
    ) {
        Icon(
            imageVector = SereneIcons.ChevronRight,
            contentDescription = stringResource(R.string.settings_back),
            tint = palette.accent,
            modifier = Modifier
                .size(SereneTokens.IconRow)
                .clip(CircleShape)
                .graphicsLayer { rotationZ = 180f },
        )
        Text(
            text = title.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.textPrimary,
        )
    }
}

@Composable
internal fun SettingsNavRow(
    icon: ImageVector,
    label: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badgeCount: String? = null,
    iconTint: Color? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    val resolvedTint = iconTint ?: palette.accent
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
            .sereneTactileCapsule(
                shape = shape,
                pressScale = 1.015f,
                maxDragDp = 3f,
                glowColor = resolvedTint,
                glowAlpha = 0.14f,
            )
            .sereneRowSurface(
                shape = shape,
                fillColor = palette.surfaceRow,
            )
            .sereneClickable(onClick = onClick)
            .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(SereneTokens.IconRow),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label.lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle.lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary,
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space4 + 2.dp),
        ) {
            if (trailingContent != null) {
                trailingContent()
            }
            if (badgeCount != null) {
                SmoothOdometerText(
                    text = badgeCount,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                )
            }
            Icon(
                imageVector = SereneIcons.ChevronRight,
                contentDescription = null,
                tint = palette.textSecondary,
                modifier = Modifier.size(SereneTokens.IconInline),
            )
        }
    }
}

@Composable
internal fun SettingsDiagnosticsSection(
    versionName: String,
    versionCode: Int,
    onLogsBoundsChanged: (Rect) -> Unit,
    onOpenLogs: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        verticalArrangement = Arrangement.spacedBy(SereneTokens.GroupGap),
    ) {
        SettingsNavRow(
            icon = SereneIcons.Document,
            label = stringResource(R.string.settings_logs),
            shape = SereneShapes.expressiveGroupShape(0, 2),
            modifier = Modifier.onGloballyPositioned { coords ->
                onLogsBoundsChanged(coords.boundsInRoot())
            },
            onClick = onOpenLogs,
        )

        val versionShape = SereneShapes.expressiveGroupShape(1, 2)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = SereneTokens.RowMinHeight)
                .sereneRowSurface(
                    shape = versionShape,
                    fillColor = palette.surfaceRow,
                )
                .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.RowPaddingV),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
            ) {
                Icon(
                    imageVector = SereneIcons.Info,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(SereneTokens.IconRow),
                )
                Text(
                    text = stringResource(R.string.settings_version).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary,
                )
            }
            Text(
                text = "$versionName ($versionCode)",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textSecondary,
            )
        }
    }
}
