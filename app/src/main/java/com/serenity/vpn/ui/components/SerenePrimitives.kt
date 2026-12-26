package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens

/**
 * Shared hairline separator matching every screen, grouped card, and filter drawer.
 */
@Composable
fun SereneHairlineDivider(
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(palette.textSecondary.copy(alpha = 0.14f)),
    )
}

/**
 * Unified lowercase section header aligned precisely with text inside grouped cards
 * (`SereneTokens.RowPaddingH` horizontal inset).
 */
@Composable
fun SereneSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    Text(
        text = text.lowercase(Locale.ROOT),
        style = MaterialTheme.typography.titleSmall,
        color = palette.textSecondary,
        modifier = modifier.padding(horizontal = SereneTokens.RowPaddingH),
    )
}

/**
 * Unified 44.dp circular Liquid Glass action button for all tab headers.
 */
@Composable
fun SereneGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    icon: ImageVector? = null,
    contentDescription: String? = null,
    iconSize: Dp = SereneTokens.IconRow,
    iconRotationDeg: Float = 0f,
    tint: Color? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val resolvedTint = tint ?: if (active) palette.accent else palette.textPrimary
    val fill = if (active) palette.accentSoft else palette.surfaceGlass
    val rimTop = if (active) palette.accent.copy(alpha = 0.55f) else palette.rimTop
    Box(
        modifier = modifier
            .size(SereneTokens.IconButtonSize)
            .semantics(mergeDescendants = true) { role = Role.Button }
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.08f,
                glowColor = if (active) palette.accent else palette.glow,
                glowAlpha = 0.16f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = fill,
                rimTop = rimTop,
                rimBottom = palette.rimBottom,
                specularTopAlpha = SereneGlassTokens.SPECULAR_TOP_BUTTON,
            )
            .sereneClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier
                    .size(iconSize)
                    .then(
                        if (iconRotationDeg != 0f) {
                            Modifier.graphicsLayer { rotationZ = iconRotationDeg }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

/**
 * Unified expressive empty-state card reused across list tabs (`Servers`, `Subscriptions`).
 */
@Composable
fun SereneEmptyStateCard(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = SereneTokens.ScreenPaddingH)
            .sereneRowSurface(
                shape = SereneShapes.Outer,
                fillColor = palette.surfaceRow,
                borderColor = palette.rimTop,
            )
            .padding(horizontal = SereneTokens.Space24, vertical = SereneTokens.Space24 + SereneTokens.Space4),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textSecondary.copy(alpha = 0.85f),
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = message.lowercase(Locale.ROOT),
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            SereneGlassPillChip(
                label = actionLabel.lowercase(Locale.ROOT),
                selected = false,
                onClick = onAction,
            )
        }
    }
}
