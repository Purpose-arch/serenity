package com.serenity.vpn.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons

internal fun latencyColor(ms: Int?, palette: SerenePalette): Color = when {
    ms == null -> palette.textSecondary
    ms == NodeLatencyTester.TIMEOUT_MS || ms <= 0 -> palette.danger
    ms < 130 -> palette.connected
    ms < 280 -> palette.warning
    else -> palette.danger
}

@Composable
internal fun LatencyBadge(
    latencyMs: Int?,
    color: Color,
    useOdometer: Boolean = false,
) {
    if (latencyMs == null) return
    val text = if (latencyMs == NodeLatencyTester.TIMEOUT_MS || latencyMs <= 0) {
        stringResource(R.string.servers_ms_timeout).lowercase()
    } else {
        stringResource(R.string.servers_ms, latencyMs).lowercase()
    }
    val animColor by animateColorAsState(
        targetValue = color,
        animationSpec = SereneMotion.ColorTween,
        label = "LatencyBadgeColor",
    )
    Box(
        modifier = Modifier
            .background(animColor.copy(alpha = 0.12f), SereneShapes.Capsule)
            .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
    ) {
        if (useOdometer) {
            SmoothOdometerText(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = animColor,
                coalesceMs = 80L,
            )
        } else {
            SmoothRollingText(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = animColor,
                coalesceMs = 90L,
            )
        }
    }
}

@Composable
internal fun SpinningRefreshIcon(
    spinning: Boolean,
    contentDescription: String?,
    tint: Color,
) {
    if (spinning) {
        val spin = rememberInfiniteTransition(label = "PingSpin")
        val spinDeg by spin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "PingSpinDeg",
        )
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .size(SereneTokens.IconInline)
                .graphicsLayer { rotationZ = spinDeg },
        )
    } else {
        Icon(
            imageVector = SereneIcons.Refresh,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(SereneTokens.IconInline),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SubgroupPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) palette.accentSoft else palette.surfaceRow,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) palette.accent else palette.textSecondary,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillFg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) palette.accent.copy(alpha = 0.45f) else palette.rimTop,
        animationSpec = SereneMotion.ColorTween,
        label = "SubgroupPillBorder",
    )
    Box(
        modifier = modifier
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.055f,
                maxDragDp = 4f,
                glowColor = palette.accent,
                glowAlpha = 0.16f,
            )
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                borderColor = border,
                borderWidth = 0.65.dp,
            )
            .combinedClickable(
                interactionSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
    ) {
        SmoothRollingText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            coalesceMs = 40L,
        )
    }
}
