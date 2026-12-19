package com.serenity.vpn.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Shared motion specs modeled directly after FlClash v0.9.4:
 * calm, critically-damped, zero-wobble sliding and anchored corner morphs.
 */
object SereneMotion {
    val ButterEase = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

    /** Horizontal carousel tab switch spring (zero overshoot, crisp settle). */
    val TabSlideSpring = spring<Float>(
        dampingRatio = 0.92f,
        stiffness = 380f,
    )

    /** Anchored `+` button unfold & menu morph spring. */
    val AnchorMorphSpring = spring<Float>(
        dampingRatio = 0.90f,
        stiffness = 440f,
    )

    /** General panel / sheet spring. */
    val PanelSpring = spring<Float>(
        dampingRatio = 0.92f,
        stiffness = 420f,
    )

    /** Crisp low-bounce spring for subtle control settles. */
    val ElasticSpring = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 400f,
    )

    /** Smooth accordion / card height resize spring. */
    val ResizeSpring = spring<IntSize>(
        dampingRatio = 0.92f,
        stiffness = 420f,
    )

    val ColorTween = tween<androidx.compose.ui.graphics.Color>(
        durationMillis = 190,
        easing = ButterEase,
    )

    val PlacementSpring = spring<IntOffset>(
        dampingRatio = 0.90f,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/**
 * Kept as a clean no-op so screens slide together as one solid cohesive sheet
 * inside the horizontal FlClash-style tab carousel (no delayed waterfall pops).
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.sereneStaggerEnter(
    index: Int,
    active: Boolean = true,
    stepDelayMs: Long = 0L,
    maxStaggerSteps: Int = 0,
    offsetYPx: Float = 0f,
): Modifier = this
