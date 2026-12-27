package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMonoFontFamily
import com.serenity.vpn.theme.SereneShapes

/**
 * Animated Liquid Glass popover menu replacing boxy Material 3 DropdownMenu.
 * Uses [MutableTransitionState] so both opening and closing transitions play cleanly.
 */
@Composable
internal fun SereneGlassPopover(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopEnd,
    offset: IntOffset = IntOffset(0, 0),
    transformOrigin: TransformOrigin = TransformOrigin(1f, 0f),
    minWidth: Dp = 188.dp,
    maxWidth: Dp = 280.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalSerenePalette.current
    val visibleState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        visibleState.targetState = expanded
    }

    if (visibleState.currentState || visibleState.targetState) {
        Popup(
            alignment = alignment,
            offset = offset,
            onDismissRequest = onDismissRequest,
            properties = PopupProperties(focusable = true),
        ) {
            val reducedMotion = rememberPrefersReducedMotion()
            AnimatedVisibility(
                visibleState = visibleState,
                enter = if (reducedMotion) {
                    fadeIn(tween(120))
                } else {
                    fadeIn(tween(160, easing = SereneMotion.ButterEase)) +
                        scaleIn(
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
                            initialScale = 0.86f,
                            transformOrigin = transformOrigin,
                        ) +
                        slideInVertically(
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                            initialOffsetY = { (-it * 0.08f).toInt() },
                        )
                },
                exit = if (reducedMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(130, easing = SereneMotion.FluidSheetEase)) +
                        scaleOut(
                            animationSpec = tween(140, easing = SereneMotion.FluidSheetEase),
                            targetScale = 0.90f,
                            transformOrigin = transformOrigin,
                        ) +
                        slideOutVertically(
                            animationSpec = tween(130, easing = SereneMotion.FluidSheetEase),
                            targetOffsetY = { (-it * 0.06f).toInt() },
                        )
                },
            ) {
                val shape = RoundedCornerShape(20.dp)
                val fill = palette.surfaceElevated.copy(alpha = if (palette.isDark) 0.96f else 0.98f)
                Column(
                    modifier = modifier
                        .padding(6.dp)
                        .widthIn(min = minWidth, max = maxWidth)
                        .shadow(
                            elevation = if (palette.isDark) 18.dp else 14.dp,
                            shape = shape,
                            ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.16f),
                            spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.16f),
                        )
                        .sereneGlass(
                            shape = shape,
                            fillColor = fill,
                            rimTop = palette.rimTop,
                            rimBottom = palette.rimBottom,
                            rimWidth = 0.75.dp,
                            specularTopAlpha = if (palette.isDark) 0.16f else 0.55f,
                        )
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun SereneGlassPopoverItem(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    selected: Boolean = false,
    destructive: Boolean = false,
    countText: String? = null,
    trailingActionIcon: ImageVector? = null,
    trailingActionDesc: String? = null,
    onTrailingAction: (() -> Unit)? = null,
) {
    val palette = LocalSerenePalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val itemShape = RoundedCornerShape(14.dp)
    val bg by animateColorAsState(
        targetValue = when {
            pressed && destructive -> palette.danger.copy(alpha = 0.14f)
            pressed -> palette.surfaceSubtle.copy(alpha = if (palette.isDark) 0.85f else 0.95f)
            selected -> palette.accentSoft
            else -> Color.Transparent
        },
        animationSpec = tween(120),
        label = "PopoverItemBg",
    )
    val fg = when {
        destructive -> palette.danger
        selected -> palette.accent
        else -> palette.textPrimary
    }
    val iconTint = when {
        destructive -> palette.danger
        selected -> palette.accent
        else -> palette.textSecondary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 42.dp)
            .clip(itemShape)
            .background(bg, itemShape)
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(16.dp),
                )
            } else if (selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(palette.accent),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (countText != null || (trailingActionIcon != null && onTrailingAction != null)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 10.dp),
            ) {
                if (countText != null) {
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = SereneMonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (selected) palette.accent else palette.textSecondary,
                        maxLines = 1,
                    )
                }
                if (trailingActionIcon != null && onTrailingAction != null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(SereneShapes.Capsule)
                            .background(palette.surfaceSubtle.copy(alpha = 0.55f), SereneShapes.Capsule)
                            .sereneClickable(onClick = onTrailingAction),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = trailingActionIcon,
                            contentDescription = trailingActionDesc,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SereneGlassPopoverDivider(
    modifier: Modifier = Modifier,
) {
    SereneHairlineDivider(
        modifier = modifier.padding(horizontal = 10.dp, vertical = 2.dp),
    )
}
