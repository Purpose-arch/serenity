package com.serenity.vpn.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact Kotlin port of the spring & morph physics from FlClash's
 * `plugins/prism_ui/lib/popup.dart` and `plugins/prism_ui/lib/motion.dart`.
 */
internal object PrismPopupPhysics {
    const val OPEN_DURATION_S = 0.450
    const val DISMISS_DURATION_S = 0.340
    const val CORNERS_DELAY_S = 0.07
    const val CORNERS_REACH_PER_WIDTH = 0.48
    const val PLATTER_IN_CONTROL = 0.41
    const val OPEN_CONTENT_BLUR = 3.2
    const val OPEN_BLUR_BUMP = 1.6
    const val MAX_CONTENT_BLUR = 3.6
    const val DROPLET_CONTENT_OUT_S = 0.16

    /** `_open`: SpringDescription.withDampingRatio(mass: 1, stiffness: 400, ratio: 0.754) */
    val openSpring = DampedSpring(mass = 1.0, stiffness = 400.0, dampingRatio = 0.754, start = 0.0, end = 1.0)

    /** `_corners`: SpringDescription.withDampingRatio(mass: 1, stiffness: 324, ratio: 0.75) */
    val cornersSpring = DampedSpring(mass = 1.0, stiffness = 324.0, dampingRatio = 0.75, start = 1.0, end = 0.0)

    /**
     * Faster, tauter droplet return spring (asymmetric close < open):
     * stays fluid and liquid without feeling sluggish on dismiss.
     */
    val dropletSpring = DampedSpring(mass = 1.0, stiffness = 295.0, dampingRatio = 0.84, start = 0.0, end = 1.0)

    /**
     * Exact port of `riseAndFall(time, peak, sharpness)` from `prism_ui/lib/motion.dart`.
     */
    fun riseAndFall(time: Double, peak: Double, sharpness: Double): Double {
        if (time <= 0.0) return 0.0
        val x = time / peak
        return x.pow(sharpness) * exp(sharpness * (1.0 - x))
    }

    /** Exact Flutter `Curves.easeOut` approximation (cubic-bezier(0.0, 0.0, 0.58, 1.0)). */
    fun easeOut(t: Double): Double {
        val u = t.coerceIn(0.0, 1.0)
        return 1.0 - (1.0 - u).pow(3.0)
    }

    /** Exact Flutter `Curves.easeIn` approximation. */
    fun easeIn(t: Double): Double {
        val u = t.coerceIn(0.0, 1.0)
        return u * u * u
    }

    fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    fun lerpOffset(a: Offset, b: Offset, t: Float): Offset = Offset(
        x = a.x + (b.x - a.x) * t,
        y = a.y + (b.y - a.y) * t,
    )

    private fun beyondRound(anchor: Rect): Size = Size(
        width = max(0f, anchor.width - anchor.height),
        height = max(0f, anchor.height - anchor.width),
    )

    data class MorphFrameState(
        val platter: Rect,
        val radiusPx: Float,
        val progress: Double,
        val contentAlpha: Float,
        val contentScale: Float,
        val contentBlurPx: Float,
        val scrimAlpha: Float,
        val fillAlpha: Float,
    )

    /**
     * Exact port of `_openingOf(time, card)` + blur & alpha from `prism_ui/lib/popup.dart`.
     */
    fun computeOpenFrame(
        timeS: Double,
        card: Rect,
        anchor: Rect?,
        cardRadiusPx: Float,
        density: Float,
    ): MorphFrameState {
        val progress = openSpring.x(timeS)
        val settled = progress.coerceIn(0.0, 1.0)
        if (anchor == null) {
            val scale = lerp(0.88, 1.0, progress).toFloat()
            val w = card.width * scale
            val h = card.height * scale
            val cx = card.center.x
            val cy = card.center.y
            val blurSigma = (OPEN_CONTENT_BLUR * (1.0 - settled)).toFloat() * density * 0.38f
            return MorphFrameState(
                platter = Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f),
                radiusPx = cardRadiusPx * scale,
                progress = progress,
                contentAlpha = (settled * 1.4).coerceIn(0.0, 1.0).toFloat(),
                contentScale = scale,
                contentBlurPx = blurSigma.coerceAtLeast(0f),
                scrimAlpha = settled.toFloat(),
                fillAlpha = (settled * 2.0).coerceIn(0.0, 1.0).toFloat(),
            )
        }
        val shortest = min(anchor.width, anchor.height).toDouble()
        val scale = lerp(
            (PLATTER_IN_CONTROL * shortest / max(1f, card.width)).coerceIn(0.14, 0.92),
            1.0,
            progress,
        )
        val isCompactAnchor = anchor.width < card.width * 0.6f
        val startHeight = if (isCompactAnchor) card.width.toDouble() else card.height.toDouble() * 0.85
        val height = lerp(startHeight, card.height.toDouble(), progress)
        val toCard = (card.center.y - anchor.center.y).toDouble()
        val distance = abs(toCard)
        val dip = if (isCompactAnchor) {
            sign(toCard) * (min(1.0, distance / 30.0) * 23.0 + 0.124 * distance) *
                riseAndFall(timeS, 0.098, 3.3) * (density / 2.75)
        } else {
            0.0
        }
        val beyond = beyondRound(anchor)
        val beyondFactor = (1.0 - progress).coerceIn(0.0, 1.0).toFloat()
        val center = lerpOffset(anchor.center, card.center, progress.toFloat()) + Offset(0f, dip.toFloat())
        val platterW = max(1f, (card.width * scale + beyond.width * beyondFactor).toFloat())
        val platterH = max(1f, (height * scale + beyond.height * beyondFactor).toFloat())
        val platter = Rect(
            left = center.x - platterW / 2f,
            top = center.y - platterH / 2f,
            right = center.x + platterW / 2f,
            bottom = center.y + platterH / 2f,
        )
        val cornersVal = cornersSpring.x(max(0.0, timeS - CORNERS_DELAY_S))
        val corners = cardRadiusPx + card.width * CORNERS_REACH_PER_WIDTH * cornersVal
        val radius = max(0.0, min(height / 2.0, corners) * scale).toFloat()
        val blurSigma = sqrt(
            (OPEN_CONTENT_BLUR * (1.0 - settled)).pow(2.0) +
                (OPEN_BLUR_BUMP * riseAndFall(timeS, 0.069, 2.1)).pow(2.0),
        ).toFloat() * density * 0.40f

        val contentScale = (platterW / max(1f, card.width)).coerceIn(0.18f, 1.12f)
        return MorphFrameState(
            platter = platter,
            radiusPx = radius,
            progress = progress,
            contentAlpha = settled.toFloat(),
            contentScale = contentScale,
            contentBlurPx = blurSigma.coerceAtLeast(0f),
            scrimAlpha = settled.toFloat(),
            fillAlpha = (settled * 2.4).coerceIn(0.0, 1.0).toFloat(),
        )
    }

    /**
     * Tuned port of `_paintReturn(start, time)` from `prism_ui/lib/popup.dart`:
     * - Snappy asymmetric close (`0.34s` vs `0.45s` open).
     * - Solid glass droplet stays crisp while collapsing, fading cleanly only on final merge.
     * - Center scale+fade fallback when no anchor is attached.
     */
    fun computeReturnFrame(
        timeS: Double,
        card: Rect,
        anchor: Rect?,
        cardRadiusPx: Float,
        density: Float,
        startOpening: MorphFrameState?,
    ): MorphFrameState {
        val from = startOpening?.platter ?: card
        val fromRadius = startOpening?.radiusPx ?: cardRadiusPx
        val ringing = 1.0 - easeIn(((timeS - 0.26) / 0.08).coerceIn(0.0, 1.0))
        val progress = 1.0 + (dropletSpring.x(timeS) - 1.0) * ringing
        val clampedProgress = progress.coerceIn(0.0, 1.0)
        val remaining = (1.0 - clampedProgress).toFloat()

        if (anchor == null) {
            val scale = lerp(1.0, 0.88, clampedProgress).toFloat()
            val w = from.width * scale
            val h = from.height * scale
            val cx = from.center.x
            val cy = from.center.y
            val fadeOut = (1.0 - easeOut((timeS / 0.22).coerceIn(0.0, 1.0))).toFloat()
            val blurSigma = (MAX_CONTENT_BLUR * clampedProgress).toFloat() * density * 0.32f
            return MorphFrameState(
                platter = Rect(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f),
                radiusPx = (fromRadius + 8f * density * clampedProgress.toFloat()) * scale,
                progress = progress,
                contentAlpha = (startOpening?.contentAlpha ?: 1f) * fadeOut,
                contentScale = scale,
                contentBlurPx = blurSigma.coerceAtLeast(0f),
                scrimAlpha = remaining,
                fillAlpha = fadeOut,
            )
        }

        val toCard = (from.center.y - anchor.center.y).toDouble()
        val away = sign(toCard)
        val dip = min(0.18 * abs(toCard), 18.0) * riseAndFall(timeS, 0.062, 2.5) * (density / 2.75)
        val shortest = min(anchor.width, anchor.height).toDouble()
        val scale = lerp(
            1.0,
            (PLATTER_IN_CONTROL * shortest / max(from.width, from.height).coerceAtLeast(1f)).coerceIn(0.12, 0.85),
            clampedProgress,
        )
        val beyond = beyondRound(anchor)
        val beyondFactor = clampedProgress.toFloat()
        val center = lerpOffset(from.center, anchor.center, clampedProgress.toFloat()) +
            Offset(0f, (away * dip * ringing).toFloat())
        val platterW = max(1f, (from.width * scale + beyond.width * beyondFactor).toFloat())
        val platterH = max(
            1f,
            (lerp(from.height.toDouble(), from.width.toDouble(), clampedProgress) * scale + beyond.height * beyondFactor).toFloat(),
        )
        val platter = Rect(
            left = center.x - platterW / 2f,
            top = center.y - platterH / 2f,
            right = center.x + platterW / 2f,
            bottom = center.y + platterH / 2f,
        )
        val platterRadius = max(
            0.0,
            lerp(fromRadius.toDouble(), (from.width / 2f).toDouble(), clampedProgress) * scale,
        ).toFloat()
        val reveal = (startOpening?.progress?.coerceIn(0.0, 1.0) ?: 1.0) *
            (1.0 - easeOut((timeS / DROPLET_CONTENT_OUT_S).coerceIn(0.0, 1.0)))
        // Keep the glass droplet opaque while traveling, fading out only during final merge (0.62 -> 1.0)
        val fillFade = (1.0 - easeIn(((clampedProgress - 0.62) / 0.38).coerceIn(0.0, 1.0))).toFloat()
        val blurSigma = (MAX_CONTENT_BLUR * (1.0 - reveal)).toFloat() * density * 0.32f
        val contentScale = min(platterW / max(1f, card.width), platterH / max(1f, card.height))
            .coerceIn(0.16f, 1.05f)
        return MorphFrameState(
            platter = platter,
            radiusPx = platterRadius,
            progress = progress,
            contentAlpha = reveal.toFloat().coerceIn(0f, 1f),
            contentScale = contentScale,
            contentBlurPx = blurSigma.coerceAtLeast(0f),
            scrimAlpha = remaining,
            fillAlpha = fillFade.coerceIn(0f, 1f),
        )
    }
}

/**
 * Analytic damped harmonic oscillator matching Flutter's `SpringSimulation`.
 */
internal class DampedSpring(
    private val mass: Double,
    private val stiffness: Double,
    private val dampingRatio: Double,
    private val start: Double,
    private val end: Double,
) {
    private val omega0 = sqrt(stiffness / mass)
    private val delta = start - end
    private val omegaD = omega0 * sqrt(max(1e-6, 1.0 - dampingRatio * dampingRatio))
    private val decay = dampingRatio * omega0

    fun x(t: Double): Double {
        if (t <= 0.0) return start
        return if (dampingRatio < 1.0) {
            val env = exp(-decay * t)
            val cosPart = delta * cos(omegaD * t)
            val sinPart = (decay * delta / omegaD) * sin(omegaD * t)
            end + env * (cosPart + sinPart)
        } else {
            val env = exp(-omega0 * t)
            end + env * (delta + omega0 * delta * t)
        }
    }
}
