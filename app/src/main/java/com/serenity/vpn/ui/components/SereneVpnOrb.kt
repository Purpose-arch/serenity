package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons

/**
 * Minimalist Liquid Glass VPN power orb:
 *
 * - **Disconnected**: calm, still frosted glass sphere.
 * - **Connecting**: single hairline rotating progress arc hugging the sphere edge.
 * - **Connected**: clean accented rim with one ultra-subtle breathing halo ring
 *   expanding gently outward — quiet, refined, and zero visual clutter.
 */
@Composable
fun SereneVpnOrb(
    vpnState: VpnState,
    accentColor: Color,
    statusText: String,
    isActiveTab: Boolean,
    onToggleConnection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val reducedMotion = rememberPrefersReducedMotion()
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING
    val isDisconnecting = vpnState == VpnState.DISCONNECTING
    val isBusy = isConnecting || isDisconnecting

    val iconTint by animateColorAsState(
        targetValue = if (isConnected || isConnecting) accentColor else palette.textPrimary,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "OrbIconTint",
    )

    val iconScale by animateFloatAsState(
        targetValue = when {
            isConnected -> 1.04f
            isBusy -> 0.94f
            else -> 1f
        },
        animationSpec = SereneMotion.ElasticSpring,
        label = "OrbIconScale",
    )

    val haloAlpha by animateFloatAsState(
        targetValue = when {
            isConnected -> 0.18f
            isConnecting -> 0.12f
            vpnState == VpnState.ERROR -> 0.14f
            else -> 0f
        },
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "OrbHaloAlpha",
    )

    val buttonSize = SereneTokens.OrbButtonSize

    Box(
        modifier = modifier.size(SereneTokens.OrbStageSize),
        contentAlignment = Alignment.Center,
    ) {
        // Quiet ambient glow behind the orb when active
        if (haloAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .size(SereneTokens.OrbGlowSize)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = haloAlpha),
                                Color.Transparent,
                            ),
                        ),
                        SereneShapes.Capsule,
                    ),
            )
        }

        // Single refined ring: only the active state runs its infinite transition
        if (!reducedMotion && isActiveTab && isConnected) {
            val transition = rememberInfiniteTransition(label = "MinimalVpnOrbConnected")
            val connectedPulse by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "ConnectedPulse",
            )
            Canvas(modifier = Modifier.size(SereneTokens.OrbStageSize)) {
                val orbRadius = buttonSize.toPx() / 2f
                val expand = 18.dp.toPx() * connectedPulse
                val alpha = (1f - connectedPulse) * 0.28f
                if (alpha > 0.005f) {
                    drawCircle(
                        color = accentColor.copy(alpha = alpha),
                        radius = orbRadius + expand,
                        style = Stroke(width = 1.25.dp.toPx()),
                    )
                }
            }
        } else if (!reducedMotion && isActiveTab && isConnecting) {
            val transition = rememberInfiniteTransition(label = "MinimalVpnOrbConnecting")
            val spinnerAngle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1250, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "SpinnerAngle",
            )
            Canvas(modifier = Modifier.size(SereneTokens.OrbStageSize)) {
                val orbRadius = buttonSize.toPx() / 2f
                val arcRadius = orbRadius + 5.dp.toPx()
                val strokePx = 2.dp.toPx()
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.65f to accentColor.copy(alpha = 0.85f),
                        1f to Color.Transparent,
                        center = center,
                    ),
                    startAngle = spinnerAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        // Main minimalist frosted glass power button
        val interaction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(buttonSize)
                .semantics {
                    role = Role.Button
                    contentDescription = statusText
                }
                .sereneTactileCapsule(
                    shape = SereneShapes.Capsule,
                    pressScale = 1.07f,
                    maxDragDp = 8f,
                    glowColor = accentColor,
                    glowAlpha = 0.24f,
                )
                .sereneGlass(
                    shape = SereneShapes.Capsule,
                    fillColor = if (isConnected) {
                        accentColor.copy(alpha = if (palette.isDark) 0.14f else 0.09f)
                    } else {
                        palette.surfaceGlass
                    },
                    rimTop = if (isConnected) accentColor.copy(alpha = 0.72f) else palette.specularLine,
                    rimBottom = if (isConnected) accentColor.copy(alpha = 0.28f) else palette.rimBottom,
                    rimWidth = if (isConnected) 1.25.dp else 0.9.dp,
                    specularTopAlpha = if (palette.isDark) 0.10f else 0.18f,
                )
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onToggleConnection,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = SereneIcons.Power,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(SereneTokens.OrbIconSize)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    },
            )
        }
    }
}
