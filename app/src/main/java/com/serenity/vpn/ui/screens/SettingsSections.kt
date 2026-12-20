package com.serenity.vpn.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneGlassSwitch
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

@Composable
internal fun SettingsHairlineDivider() {
    val palette = LocalSerenePalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(palette.rimTop.copy(alpha = 0.5f)),
    )
}

@Composable
internal fun SettingsCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title.lowercase(),
            style = MaterialTheme.typography.titleSmall,
            color = palette.textSecondary,
            modifier = Modifier.padding(horizontal = SereneTokens.HeaderTitleInset + 10.dp),
        )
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
internal fun ToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val palette = LocalSerenePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .sereneTactileCapsule(
                shape = SereneShapes.Small,
                pressScale = 1.015f,
                maxDragDp = 2f,
                glowColor = palette.accent,
                glowAlpha = 0.08f,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label.lowercase(),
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
internal fun SettingsNavRow(
    icon: ImageVector,
    label: String,
    shape: Shape,
    modifier: Modifier = Modifier,
    badgeCount: String? = null,
    iconTint: Color? = null,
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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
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
                imageVector = icon,
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(SereneTokens.IconRow),
            )
            Text(
                text = label.lowercase(),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textPrimary,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space4 + 2.dp),
        ) {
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
