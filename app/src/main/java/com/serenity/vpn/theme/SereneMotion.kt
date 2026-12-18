package com.serenity.vpn.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI

/**
 * Critically damped spring motion system carried over from Serene Design Code.
 */
object SereneMotion {
    fun appleSpring(durationSec: Float, bounce: Float = 0f): SpringSpec<Float> {
        val omega = (2.0 * PI / durationSec.coerceAtLeast(0.08f)).toFloat()
        return spring(
            dampingRatio = (1f - bounce).coerceIn(0.45f, 1.2f),
            stiffness = omega * omega,
        )
    }

    val AppleEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)
    val ButterEase = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    val AppleInteractive = appleSpring(durationSec = 0.18f, bounce = 0f)
    val AppleSnappy = appleSpring(durationSec = 0.26f, bounce = 0.06f)
    val AppleSmooth = appleSpring(durationSec = 0.36f, bounce = 0f)

    val SmoothOffset = spring<IntOffset>(dampingRatio = 1.0f, stiffness = 310f)
    val PanelResize = spring<IntSize>(dampingRatio = 1.0f, stiffness = 500f)
    val SoftResize = spring<IntSize>(dampingRatio = 1.0f, stiffness = 220f)

    fun tabTransition(forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return (fadeIn(tween(220, easing = ButterEase)) +
            slideInHorizontally(SmoothOffset) { dir * (it / 10) } +
            scaleIn(AppleSmooth, initialScale = 0.985f))
            .togetherWith(
                fadeOut(tween(150, easing = AppleEase)) +
                    slideOutHorizontally(SmoothOffset) { -dir * (it / 12) } +
                    scaleOut(AppleSmooth, targetScale = 0.99f),
            )
            .using(SizeTransform(clip = false) { _, _ -> PanelResize })
    }
}
