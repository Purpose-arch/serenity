package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes

/**
 * Custom concentric Liquid Glass pull-to-refresh indicator designed to sit cleanly
 * in the gap opened above the first list item (never overlapping card content).
 *
 * - While pulling: scales/fades in, draws a crisp rounded progress arc matching
 *   `state.distanceFraction`, and fires a light haptic tick + micro-pop when armed.
 * - While refreshing: smoothly morphs into a sleek rotating comet arc.
 * - Respects `rememberPrefersReducedMotion()`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SerenePullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    refreshingOffset: Dp = 10.dp,
    maxPullOffset: Dp = 54.dp,
) {
    val palette = LocalSerenePalette.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberPrefersReducedMotion()

    val rawFraction = state.distanceFraction.coerceIn(0f, 1.35f)
    val clampedProgress = rawFraction.coerceIn(0f, 1f)

    // Light haptic tick once when crossing the arming threshold while dragging
    var wasArmed by remember { mutableStateOf(false) }
    LaunchedEffect(rawFraction >= 1f, isRefreshing) {
        val armed = rawFraction >= 1f && !isRefreshing
        if (armed && !wasArmed) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        wasArmed = armed
    }

    // Subtle pop when armed
    val popScale = remember { Animatable(1f) }
    LaunchedEffect(wasArmed, reducedMotion) {
        if (wasArmed && !reducedMotion) {
            popScale.animateTo(1.12f, SereneMotion.SpatialFast)
            popScale.animateTo(1f, SereneMotion.SpatialDefault)
        } else {
            popScale.snapTo(1f)
        }
    }

    val visibilityTarget = when {
        isRefreshing -> 1f
        else -> ((rawFraction - 0.08f) / 0.52f).coerceIn(0f, 1f)
    }
    val visualAlpha by animateFloatAsState(
        targetValue = visibilityTarget,
        animationSpec = if (reducedMotion) snap() else tween(140, easing = SereneMotion.ButterEase),
        label = "PtrAlpha",
    )
    if (visualAlpha <= 0.01f && !isRefreshing) return

    val targetOffsetPx = with(density) {
        when {
            isRefreshing -> refreshingOffset.toPx()
            else -> (clampedProgress * maxPullOffset.toPx() * 0.55f) - (1f - clampedProgress) * 14.dp.toPx()
        }
    }
    val currentOffsetPx by animateFloatAsState(
        targetValue = targetOffsetPx,
        animationSpec = if (isRefreshing && !reducedMotion) {
            SereneMotion.SpatialDefault
        } else {
            snap()
        },
        label = "PtrOffsetY",
    )

    val baseScale = if (isRefreshing) 1f else (0.72f + 0.28f * clampedProgress)

    // Only run the infinite rotation ticker while actively refreshing
    val spinAngle = if (isRefreshing && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "PtrSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "PtrSpinAngle",
        )
        angle
    } else {
        rawFraction * 180f
    }

    val accent = palette.accent
    val trackColor = palette.textSecondary.copy(alpha = if (palette.isDark) 0.22f else 0.16f)

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = currentOffsetPx
                alpha = visualAlpha
                val s = baseScale * popScale.value
                scaleX = s
                scaleY = s
            }
            .size(size)
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceElevated.copy(alpha = if (palette.isDark) 0.90f else 0.94f),
                borderColor = palette.rimTop,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size * 0.52f)) {
            val strokePx = 2.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(
                (this.size.width - strokePx).coerceAtLeast(0f),
                (this.size.height - strokePx).coerceAtLeast(0f),
            )
            val topLeft = Offset(inset, inset)

            // Subtle base ring
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            if (isRefreshing) {
                // Sleek rotating comet arc
                drawArc(
                    color = accent.copy(alpha = 0.35f),
                    startAngle = spinAngle - 90f,
                    sweepAngle = 150f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                drawArc(
                    color = accent,
                    startAngle = spinAngle - 30f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else {
                // Progress arc that fills smoothly as the user pulls down
                val sweep = (clampedProgress * 290f).coerceIn(0f, 290f)
                if (sweep > 2f) {
                    drawArc(
                        color = accent,
                        startAngle = -90f + spinAngle * 0.35f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}

/**
 * Helper computing the smooth downward translation applied to list content so
 * the pull-to-refresh indicator sits cleanly in its own space without overlapping row 0.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSerenePullContentOffsetPx(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    refreshingGap: Dp = 54.dp,
    maxPullGap: Dp = 64.dp,
): Float {
    val density = LocalDensity.current
    val reducedMotion = rememberPrefersReducedMotion()
    val rawFraction = state.distanceFraction.coerceIn(0f, 1.35f)
    val targetPx = with(density) {
        when {
            isRefreshing -> refreshingGap.toPx()
            else -> {
                val damped = rawFraction.coerceAtMost(1f) * 0.85f +
                    (rawFraction - 1f).coerceAtLeast(0f) * 0.25f
                damped * maxPullGap.toPx()
            }
        }
    }
    val animated by animateFloatAsState(
        targetValue = targetPx,
        animationSpec = if (isRefreshing || rawFraction <= 0.001f) {
            if (reducedMotion) snap() else SereneMotion.SpatialDefault
        } else {
            snap()
        },
        label = "PtrListOffsetY",
    )
    return animated
}
