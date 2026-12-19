package com.serenity.vpn.ui.navigation

import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * Exact constants, springs, and fluid physics ported directly from
 * FlClash v0.9.6 (`plugins/prism_ui/lib/navigation_dock.dart`).
 */
internal object FlClashDockPhysics {
    // Geometry (dp / sp)
    val BarHeight = 62.dp
    val BarPadding = 4.dp
    val EdgeMargin = 20.dp
    val IconSize = 24.dp
    val LabelSize = 10.sp
    val LabelLineHeight = 12.sp
    val LabelGap = 2.dp

    // Press, lens lift, and magnification
    const val PressGrowthRatio = 1f / 8f
    const val MaxPressGrowthPx = 16f
    const val LensGrowthDp = 8f
    const val LensMagnify = 0.16f
    const val LiftSnapThreshold = 0.975f
    const val LiftReleaseTolerance = 0.04f

    // Jelly velocity squash & stretch
    const val JellySpeedScale = 3f
    const val JellyStretchMax = 0.20f
    const val JellyBrakeScale = 25f
    const val JellySquashMax = 0.15f
    const val JellyAspectRatio = 1.4f

    // Touch glow & rubber-band overdrag
    const val GlowReachDp = 28f
    const val GlowSpreadGrowth = 3f
    const val GlowPeakAlpha = 0.09f
    const val GlowWashShare = 0.65f
    const val OverdragLimit = 0.35f
    const val PullLimitRatio = 7f / 32f
    const val PullStretchFactor = 0.45f
    const val FlingProjectionSec = 0.10f

    // Exact spring specs ported from prism_ui/lib/navigation_dock.dart
    val TrackSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 2740f)      // ~120ms critical
    val PressSpring = spring<Float>(dampingRatio = 0.593f, stiffness = 311f)
    val FollowSpring = spring<Float>(dampingRatio = 0.90f, stiffness = 1024f)
    val LiftSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 632f)        // ~250ms critical
    val TravelSpring = spring<Float>(dampingRatio = 0.85f, stiffness = 247f)     // ~400ms, bounce 0.15
    val JellySpring = spring<Float>(dampingRatio = 0.40f, stiffness = 100f)
    val GlowInSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 3950f)     // ~100ms critical
    val GlowOutSpring = spring<Float>(dampingRatio = 1.0f, stiffness = 158f)     // ~500ms critical

    /** Exact iOS rubber-band resistance formula from prism_ui. */
    fun rubberBand(overshoot: Float, limit: Float): Float {
        if (limit <= 0f || overshoot == 0f) return 0f
        val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
        return limit * pull * sign(overshoot)
    }

    /** Hyperbolic tangent saturation used by FlClash's jelly oscillator. */
    fun saturate(value: Float): Float {
        val clamped = value.coerceIn(-10f, 10f)
        return 1f - 2f / (exp(2f * clamped) + 1f)
    }

    /**
     * Computes target jelly stretch (+) when accelerating or squash (-) when braking.
     */
    fun jellyTarget(velocity: Float, acceleration: Float): Float {
        val speedStretch = JellyStretchMax * saturate(abs(velocity) / JellySpeedScale)
        val braking = max(0f, -acceleration * sign(velocity))
        val brakeSquash = JellySquashMax * saturate(braking / JellyBrakeScale)
        return (speedStretch - brakeSquash).coerceIn(-0.18f, 0.24f)
    }

    /**
     * Projects a drag flick forward by 100ms to land cleanly on an adjacent tab (clamped ±1).
     */
    fun projectFlingIndex(
        targetPos: Float,
        velocityPxPerSec: Float,
        slotWidthPx: Float,
        currentIndex: Int,
        lastIndex: Int,
    ): Int {
        if (slotWidthPx <= 1f || lastIndex <= 0) return currentIndex.coerceIn(0, lastIndex)
        val leadSlots = (velocityPxPerSec / slotWidthPx) * FlingProjectionSec
        val raw = kotlin.math.round(targetPos + leadSlots).toInt()
        return raw.coerceIn(currentIndex - 1, currentIndex + 1).coerceIn(0, lastIndex)
    }

    /** How far a full press scales a bar whose longest side is [longestSidePx]. */
    fun pressGrowth(longestSidePx: Float): Float {
        if (longestSidePx <= 1f) return 0f
        return min(PressGrowthRatio * 0.35f, MaxPressGrowthPx / longestSidePx)
    }
}
