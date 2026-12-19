package com.serenity.vpn.ui.navigation

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact constants, spring parameters, and fluid physics for the
 * Liquid Glass bottom navigation dock.
 */
internal object SereneDockPhysics {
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

    // Exact spring parameter pairs (dampingRatio, stiffness)
    val TrackSpring = SpringParams(dampingRatio = 1.0f, stiffness = 2740f)      // ~120ms critical
    val PressSpring = SpringParams(dampingRatio = 0.593f, stiffness = 311f)
    val FollowSpring = SpringParams(dampingRatio = 0.90f, stiffness = 1024f)
    val LiftSpring = SpringParams(dampingRatio = 1.0f, stiffness = 632f)        // ~250ms critical
    val TravelSpring = SpringParams(dampingRatio = 0.85f, stiffness = 247f)     // ~400ms, bounce 0.15
    val JellySpring = SpringParams(dampingRatio = 0.40f, stiffness = 100f)
    val GlowInSpring = SpringParams(dampingRatio = 1.0f, stiffness = 3950f)     // ~100ms critical
    val GlowOutSpring = SpringParams(dampingRatio = 1.0f, stiffness = 158f)     // ~500ms critical

    /** Smooth rubber-band resistance formula for overdrag past dock bounds. */
    fun rubberBand(overshoot: Float, limit: Float): Float {
        if (limit <= 0f || overshoot == 0f) return 0f
        val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
        return limit * pull * sign(overshoot)
    }

    /** Hyperbolic tangent saturation for the jelly oscillator. */
    fun saturate(value: Float): Float {
        val clamped = value.coerceIn(-10f, 10f)
        return 1f - 2f / (exp(2f * clamped) + 1f)
    }

    /** Computes target jelly stretch (+) when accelerating or squash (-) when braking. */
    fun jellyTarget(velocity: Float, acceleration: Float): Float {
        val speedStretch = JellyStretchMax * saturate(abs(velocity) / JellySpeedScale)
        val braking = max(0f, -acceleration * sign(velocity))
        val brakeSquash = JellySquashMax * saturate(braking / JellyBrakeScale)
        return (speedStretch - brakeSquash).coerceIn(-0.18f, 0.24f)
    }

    /** Projects a drag flick forward by 100ms to land cleanly on an adjacent tab (±1 max). */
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

internal data class SpringParams(
    val dampingRatio: Float,
    val stiffness: Float,
)

/**
 * Analytic continuous damped harmonic oscillator mirroring a single-ticker UI spring.
 * Calling [springTo] updates the target *in place* without resetting velocity or
 * cancelling coroutines, eliminating drag lag completely at 60/120Hz.
 */
@Stable
internal class DockSpring(
    initialValue: Float,
    private val positionTolerance: Float = 0.0005f,
    private val velocityTolerance: Float = 0.001f,
) {
    var value by mutableFloatStateOf(initialValue)
        private set
    var velocity by mutableFloatStateOf(0f)
        private set
    var acceleration by mutableFloatStateOf(0f)
        private set
    var target by mutableFloatStateOf(initialValue)
        private set

    private var params: SpringParams = SereneDockPhysics.FollowSpring
    var isRunning: Boolean = false
        private set

    fun jumpTo(newValue: Float) {
        value = newValue
        target = newValue
        velocity = 0f
        acceleration = 0f
        isRunning = false
    }

    fun springTo(newTarget: Float, spring: SpringParams) {
        target = newTarget
        params = spring
        if (!isRunning && (abs(value - target) > positionTolerance || abs(velocity) > velocityTolerance)) {
            isRunning = true
        }
    }

    /**
     * Advances the oscillator analytically by [dtSec] seconds.
     * Returns true if still active after this step.
     */
    fun step(dtSec: Float): Boolean {
        if (!isRunning) {
            acceleration = 0f
            return false
        }
        val dt = dtSec.coerceIn(0f, 0.05f)
        val x0 = value - target
        val v0 = velocity
        val k = params.stiffness
        val zeta = params.dampingRatio
        val omega0 = sqrt(k)
        val prevV = v0

        val x: Float
        val v: Float
        when {
            zeta < 0.9999f -> {
                // Underdamped
                val omegaD = omega0 * sqrt(1f - zeta * zeta)
                val decay = exp(-zeta * omega0 * dt)
                val c1 = x0
                val c2 = (v0 + zeta * omega0 * x0) / omegaD
                val cosT = cos(omegaD * dt)
                val sinT = sin(omegaD * dt)
                x = decay * (c1 * cosT + c2 * sinT)
                v = decay * (
                    (-zeta * omega0 * c1 + omegaD * c2) * cosT +
                        (-zeta * omega0 * c2 - omegaD * c1) * sinT
                    )
            }
            zeta <= 1.0001f -> {
                // Critically damped
                val decay = exp(-omega0 * dt)
                val c1 = x0
                val c2 = v0 + omega0 * x0
                x = decay * (c1 + c2 * dt)
                v = decay * (c2 - omega0 * (c1 + c2 * dt))
            }
            else -> {
                // Overdamped
                val r = sqrt(zeta * zeta - 1f)
                val r1 = -omega0 * (zeta - r)
                val r2 = -omega0 * (zeta + r)
                val c2 = (v0 - r1 * x0) / (r2 - r1)
                val c1 = x0 - c2
                val e1 = exp(r1 * dt)
                val e2 = exp(r2 * dt)
                x = c1 * e1 + c2 * e2
                v = c1 * r1 * e1 + c2 * r2 * e2
            }
        }

        if (abs(x) <= positionTolerance && abs(v) <= velocityTolerance) {
            value = target
            velocity = 0f
            acceleration = 0f
            isRunning = false
            return false
        }

        value = target + x
        velocity = v
        acceleration = if (dt > 0.0001f) (v - prevV) / dt else 0f
        return true
    }
}
