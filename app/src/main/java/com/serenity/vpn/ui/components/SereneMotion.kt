package com.serenity.vpn.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * Shared motion specs for FlClash-smooth, critically-damped liquid transitions across Serenity.
 * Keeping every screen on the same spring family prevents stepped/mismatched edges.
 */
object SereneMotion {
    val ButterEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    val PanelSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 420f,
    )

    val ElasticSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = 360f,
    )

    val ResizeSpring = spring<androidx.compose.ui.unit.IntSize>(
        dampingRatio = 0.88f,
        stiffness = 440f,
    )

    val ColorTween = tween<androidx.compose.ui.graphics.Color>(
        durationMillis = 220,
        easing = ButterEase,
    )

    val PlacementSpring = spring<androidx.compose.ui.unit.IntOffset>(
        dampingRatio = 0.84f,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/**
 * GPU-only staggered entrance animation (alpha + subtle slide-up + scale settle) for cards/rows.
 * Safe for 60/120/165 fps: only touches graphicsLayer properties, zero relayout.
 */
fun Modifier.sereneStaggerEnter(
    index: Int,
    active: Boolean = true,
    stepDelayMs: Long = 32L,
    maxStaggerSteps: Int = 8,
    offsetYPx: Float = 26f,
): Modifier = composed {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            val capped = index.coerceIn(0, maxStaggerSteps)
            if (capped > 0) delay(capped * stepDelayMs)
            visible = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "SereneStagger_$index",
    )
    this.graphicsLayer {
        alpha = progress.coerceIn(0f, 1f)
        translationY = (1f - progress) * offsetYPx
        val s = 0.97f + 0.03f * progress
        scaleX = s
        scaleY = s
    }
}
