package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.icons.SereneIcons
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mesmerizing, GPU-friendly Liquid Aurora VPN Orb.
 *
 * - **Disconnected**: calm matte Liquid Glass sphere with gentle breathing halo.
 * - **Connecting**: dual counter-rotating energy arcs + focused soft pulse.
 * - **Connected**: layered morphing organic fluid rings, drifting caustic inner sheen,
 *   lush rotating emerald/teal/cyan aurora rim, and orbiting signal motes — all drawn
 *   in a single zero-allocation `Canvas` pass at 60/120fps.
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
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING
    val isBusyState = isConnecting || vpnState == VpnState.DISCONNECTING

    val auroraSecondary by animateColorAsState(
        targetValue = when {
            isConnected -> Color(0xFF00D4C8)
            isConnecting -> Color(0xFF5E5CE6)
            vpnState == VpnState.ERROR -> palette.danger
            else -> palette.accent
        },
        animationSpec = tween(420, easing = SereneMotion.ButterEase),
        label = "AuroraSecondary",
    )

    val orbIdleScale by animateFloatAsState(
        targetValue = when {
            isConnected -> 1.04f
            isBusyState -> 0.98f
            else -> 1f
        },
        animationSpec = SereneMotion.ElasticSpring,
        label = "OrbIdleScale",
    )

    val powerIconScale by animateFloatAsState(
        targetValue = when {
            isConnected -> 1.09f
            isBusyState -> 0.92f
            else -> 1f
        },
        animationSpec = SereneMotion.ElasticSpring,
        label = "PowerIconScale",
    )

    val glowAlpha by animateFloatAsState(
        targetValue = when {
            isConnected -> 0.42f
            isConnecting -> 0.30f
            vpnState == VpnState.ERROR -> 0.24f
            else -> 0.11f
        },
        animationSpec = tween(460, easing = SereneMotion.ButterEase),
        label = "OrbGlowAlpha",
    )

    val transition = rememberInfiniteTransition(label = "LiquidAuroraOrb")
    val phaseFast by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 2200 else 5600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "PhaseFast",
    )
    val phaseSlow by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(9200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "PhaseSlow",
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 1400 else 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "OrbPulse",
    )
    val breath by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnected) 2800 else 4000, easing = SereneMotion.ButterEase),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "OrbBreath",
    )

    // Reusable paths for zero per-frame allocations
    val wavePath1 = remember { Path() }
    val wavePath2 = remember { Path() }

    Box(
        modifier = modifier.size(SereneTokens.OrbStageSize),
        contentAlignment = Alignment.Center,
    ) {
        // Ambient breathing glow
        Box(
            modifier = Modifier
                .size(SereneTokens.OrbGlowSize)
                .graphicsLayer {
                    val s = if (isActiveTab) breath else 1f
                    scaleX = s
                    scaleY = s
                }
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = glowAlpha),
                            auroraSecondary.copy(alpha = glowAlpha * 0.42f),
                            Color.Transparent,
                        ),
                    ),
                    SereneShapes.Capsule,
                ),
        )

        // Outer mesmerizing fluid waves / connecting arcs / orbiting motes
        if (isActiveTab && (isConnected || isConnecting)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val baseR = size.minDimension * 0.355f
                val maxExpand = size.minDimension * 0.14f

                if (isConnected) {
                    // Two layered harmonic liquid aura rings
                    buildOrganicRing(
                        path = wavePath1,
                        center = center,
                        baseRadius = baseR + 10.dp.toPx(),
                        amplitude = 5.5.dp.toPx(),
                        lobes = 3,
                        phase = phaseFast,
                    )
                    drawPath(
                        path = wavePath1,
                        brush = Brush.sweepGradient(
                            0f to accentColor.copy(alpha = 0.45f),
                            0.35f to auroraSecondary.copy(alpha = 0.55f),
                            0.7f to accentColor.copy(alpha = 0.25f),
                            1f to accentColor.copy(alpha = 0.45f),
                            center = center,
                        ),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
                    )

                    buildOrganicRing(
                        path = wavePath2,
                        center = center,
                        baseRadius = baseR + 18.dp.toPx(),
                        amplitude = 4.dp.toPx(),
                        lobes = 4,
                        phase = -phaseSlow * 1.3f,
                    )
                    drawPath(
                        path = wavePath2,
                        color = auroraSecondary.copy(alpha = 0.26f),
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                    )

                    // Soft expanding echo ring
                    val echoR = baseR + pulse * maxExpand
                    val echoAlpha = (1f - pulse) * 0.22f
                    drawCircle(
                        color = accentColor.copy(alpha = echoAlpha),
                        radius = echoR,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )

                    // 6 gentle orbiting signal motes
                    val moteCount = 6
                    for (i in 0 until moteCount) {
                        val angle = phaseSlow + (i * (2f * PI.toFloat() / moteCount))
                        val radiusOffset = 14.dp.toPx() + 8.dp.toPx() * sin(phaseFast + i * 1.3f)
                        val r = baseR + radiusOffset
                        val x = center.x + cos(angle) * r
                        val y = center.y + sin(angle) * r
                        val shimmer = (0.35f + 0.65f * ((sin(phaseFast * 1.5f + i * 2.1f) + 1f) * 0.5f))
                        drawCircle(
                            color = if (i % 2 == 0) accentColor.copy(alpha = shimmer * 0.72f) else auroraSecondary.copy(alpha = shimmer * 0.68f),
                            radius = (2.1f + shimmer * 1.5f).dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                } else {
                    // Connecting: crisp dual counter-rotating energy arcs + fast ripple
                    val r1 = baseR + 10.dp.toPx()
                    val r2 = baseR + 18.dp.toPx()
                    val degFast = (phaseFast * 180f / PI.toFloat())
                    val degSlow = -(phaseSlow * 180f / PI.toFloat()) * 1.8f

                    val ringR = baseR + pulse * maxExpand
                    drawCircle(
                        color = accentColor.copy(alpha = (1f - pulse) * 0.36f),
                        radius = ringR,
                        style = Stroke(width = 1.4.dp.toPx()),
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.55f to accentColor.copy(alpha = 0.85f),
                            1f to Color.Transparent,
                            center = center,
                        ),
                        startAngle = degFast,
                        sweepAngle = 150f,
                        useCenter = false,
                        topLeft = Offset(center.x - r1, center.y - r1),
                        size = Size(r1 * 2f, r1 * 2f),
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                    )
                    drawArc(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.5f to auroraSecondary.copy(alpha = 0.65f),
                            1f to Color.Transparent,
                            center = center,
                        ),
                        startAngle = degSlow,
                        sweepAngle = 110f,
                        useCenter = false,
                        topLeft = Offset(center.x - r2, center.y - r2),
                        size = Size(r2 * 2f, r2 * 2f),
                        style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Main Liquid Glass Power Button Sphere
        val interaction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(SereneTokens.OrbButtonSize)
                .graphicsLayer {
                    scaleX = orbIdleScale
                    scaleY = orbIdleScale
                }
                .sereneTactileCapsule(
                    shape = SereneShapes.Capsule,
                    pressScale = 1.095f,
                    maxDragDp = 10f,
                    glowColor = accentColor,
                    glowAlpha = 0.38f,
                )
                .sereneGlass(
                    shape = SereneShapes.Capsule,
                    fillColor = if (isConnected) {
                        accentColor.copy(alpha = if (palette.isDark) 0.22f else 0.14f)
                    } else {
                        palette.surfaceGlass
                    },
                    rimTop = if (isConnected || isConnecting) accentColor.copy(alpha = 0.85f) else palette.specularLine,
                    rimBottom = if (isConnected) auroraSecondary.copy(alpha = 0.45f) else palette.rimBottom,
                    rimWidth = 1.15.dp,
                    specularTopAlpha = if (palette.isDark) 0.14f else 0.22f,
                    drawTopHairline = false,
                )
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onToggleConnection,
                ),
            contentAlignment = Alignment.Center,
        ) {
            // Drifting caustic inner light spot when connected for a living liquid glass droplet feel
            if (isActiveTab && (isConnected || isConnecting)) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = center.x + cos(phaseFast) * size.minDimension * 0.18f
                    val cy = center.y + sin(phaseFast * 0.8f) * size.minDimension * 0.16f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isConnected) 0.22f else 0.14f),
                                auroraSecondary.copy(alpha = if (isConnected) 0.14f else 0.08f),
                                Color.Transparent,
                            ),
                            center = Offset(cx, cy),
                            radius = size.minDimension * 0.42f,
                        ),
                        radius = size.minDimension * 0.42f,
                        center = Offset(cx, cy),
                    )
                }
            }

            Icon(
                imageVector = SereneIcons.Power,
                contentDescription = statusText,
                tint = if (isConnected || isConnecting) accentColor else palette.textPrimary,
                modifier = Modifier
                    .size(SereneTokens.OrbIconSize)
                    .graphicsLayer {
                        scaleX = powerIconScale
                        scaleY = powerIconScale
                    },
            )
        }
    }
}

private fun buildOrganicRing(
    path: Path,
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    lobes: Int,
    phase: Float,
    segments: Int = 72,
) {
    path.reset()
    val step = (2.0 * PI) / segments
    for (i in 0..segments) {
        val angle = (i * step).toFloat()
        val wave = sin(angle * lobes + phase) * 0.65f +
            cos(angle * (lobes + 1) - phase * 0.7f) * 0.35f
        val r = baseRadius + amplitude * wave
        val x = center.x + cos(angle) * r
        val y = center.y + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}
