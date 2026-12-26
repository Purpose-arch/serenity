package com.serenity.vpn.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3-tier static ambient mesh shader adapted from AndroidPoet/mirage (`StaticMeshGradient`)
 * and styropyr0/PrismalAGSL's API-level degradation strategy:
 * - API 33+: Hardware AGSL `RuntimeShader` with premultiplied alpha output (zero per-frame cost once settled).
 * - API 26–32: Pure Compose layered radial `Brush` fallback inside `drawWithCache`.
 *
 * Strictly zero infinite clock ticks at idle — colors transition smoothly on `VpnState` changes only.
 */
@Composable
fun SereneAmbientMeshBackground(
    vpnState: VpnState,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val glassOn = SereneGlassState.enabled
    val reducedMotion = rememberPrefersReducedMotion()

    val strengthTarget = when {
        !glassOn -> 0f
        vpnState == VpnState.CONNECTED -> if (palette.isDark) 0.22f else 0.14f
        vpnState == VpnState.CONNECTING -> if (palette.isDark) 0.20f else 0.13f
        vpnState == VpnState.ERROR -> if (palette.isDark) 0.14f else 0.10f
        else -> if (palette.isDark) 0.08f else 0.05f
    }
    val tintTarget = when (vpnState) {
        VpnState.CONNECTED -> accentColor
        VpnState.CONNECTING -> palette.accent
        VpnState.ERROR -> palette.warning
        else -> if (palette.isDark) Color(0xFF4F6D9A) else palette.accent
    }
    val tintColor by animateColorAsState(
        targetValue = tintTarget,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else tween(520, easing = SereneMotion.ButterEase),
        label = "AmbientMeshTint",
    )
    val strength by animateFloatAsState(
        targetValue = strengthTarget,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else tween(520, easing = SereneMotion.ButterEase),
        label = "AmbientMeshStrength",
    )

    if (strength <= 0.002f) return

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslStaticMeshLayer(
            tintColor = tintColor,
            secondaryColor = palette.accent,
            baseColor = palette.background,
            strength = strength,
            modifier = modifier,
        )
    } else {
        FallbackRadialMeshLayer(
            tintColor = tintColor,
            secondaryColor = palette.accent,
            strength = strength,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslStaticMeshLayer(
    tintColor: Color,
    secondaryColor: Color,
    baseColor: Color,
    strength: Float,
    modifier: Modifier = Modifier,
) {
    val shader = remember { RuntimeShader(STATIC_MESH_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                onDrawBehind {
                    if (size.width <= 0f || size.height <= 0f) return@onDrawBehind
                    shader.setFloatUniform("uSize", size.width, size.height)
                    shader.setFloatUniform("uStrength", strength)
                    shader.setColorUniform("uTint", tintColor.toArgb())
                    shader.setColorUniform("uSecondary", secondaryColor.toArgb())
                    shader.setColorUniform("uBase", baseColor.toArgb())
                    drawRect(brush = brush)
                }
            },
    )
}

@Composable
private fun FallbackRadialMeshLayer(
    tintColor: Color,
    secondaryColor: Color,
    strength: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val mainBrush = Brush.radialGradient(
                    colors = listOf(
                        tintColor.copy(alpha = strength),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.46f),
                    radius = size.maxDimension * 0.58f,
                )
                val topBrush = Brush.radialGradient(
                    colors = listOf(
                        secondaryColor.copy(alpha = strength * 0.45f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.2f, size.height * 0.14f),
                    radius = size.maxDimension * 0.45f,
                )
                onDrawBehind {
                    drawRect(mainBrush)
                    drawRect(topBrush)
                }
            },
    )
}

/**
 * Lightweight connecting-state border sweep adapted from AndroidPoet/mirage (`PulsingBorder`).
 * Animates strictly while [active] is true and reduced motion is off; zero draw/ticker cost at rest.
 */
@Composable
fun SerenePulsingBorderHalo(
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.dp,
    cornerRadius: Dp = 48.dp,
) {
    val reducedMotion = rememberPrefersReducedMotion()
    if (!active || reducedMotion) return

    val transition = rememberInfiniteTransition(label = "ConnectingBorderSweep")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ConnectingBorderAngle",
    )

    Box(
        modifier = modifier
            .graphicsLayer { alpha = 0.85f }
            .drawWithCache {
                val strokePx = strokeWidth.toPx()
                val cr = cornerRadius.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.maxDimension * 0.55f
                onDrawBehind {
                    val rad = angle * (PI / 180.0)
                    val dx = (cos(rad) * radius).toFloat()
                    val dy = (sin(rad) * radius).toFloat()
                    val sweepBrush = Brush.linearGradient(
                        0.0f to Color.Transparent,
                        0.32f to accentColor.copy(alpha = 0.22f),
                        0.50f to Color.White.copy(alpha = 0.88f),
                        0.68f to accentColor.copy(alpha = 0.72f),
                        1.0f to Color.Transparent,
                        start = center - Offset(dx, dy),
                        end = center + Offset(dx, dy),
                    )
                    drawRoundRect(
                        brush = sweepBrush,
                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                        size = Size(
                            (size.width - strokePx).coerceAtLeast(0f),
                            (size.height - strokePx).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = strokePx),
                    )
                }
            },
    )
}

// AGSL rules (from AndreFrelicot/paper-shaders-android):
// - fragCoord is local pixel coordinates
// - output color MUST be premultiplied alpha
private const val STATIC_MESH_AGSL = """
uniform float2 uSize;
uniform float uStrength;
layout(color) uniform half4 uTint;
layout(color) uniform half4 uSecondary;
layout(color) uniform half4 uBase;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uSize, float2(1.0));
    float dCenter = length((uv - float2(0.50, 0.48)) * float2(1.0, 1.35));
    float dTop = length((uv - float2(0.18, 0.12)) * float2(1.1, 1.5));
    float dBottom = length((uv - float2(0.84, 0.82)) * float2(1.0, 1.4));

    float w1 = exp(-dCenter * dCenter * 3.8);
    float w2 = exp(-dTop * dTop * 4.5) * 0.45;
    float w3 = exp(-dBottom * dBottom * 5.0) * 0.30;

    half3 rgb = uTint.rgb * w1 + uSecondary.rgb * (w2 + w3);
    float alpha = clamp((w1 + w2 + w3) * uStrength, 0.0, 0.38);
    return half4(rgb * alpha, alpha);
}
"""
