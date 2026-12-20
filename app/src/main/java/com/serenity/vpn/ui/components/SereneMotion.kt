package com.serenity.vpn.ui.components

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Dual-track motion system synthesizing:
 * - **Material 3 Expressive**: separate *Spatial* springs (position, scale, shape)
 *   and zero-overshoot *Effects* springs (opacity, color, glow).
 * - **Apple Fluid Interfaces (WWDC)**: interruptible springs with velocity continuity,
 *   no artificial fixed durations for gesture-driven or rapidly retargeted elements.
 * - **Emil Kowalski / Modern Web Motion**: UI transitions under 300ms, asymmetric
 *   open/close timing (slower where the user decides, faster where the system responds),
 *   origin-aware transforms, and graceful reduced-motion fallback.
 */
object SereneMotion {
    /** Default snappy ease-out curve for crisp UI exits & fades. */
    val ButterEase = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

    /** Exact iOS drawer/sheet deceleration curve (cubic-bezier(0.32, 0.72, 0, 1)). */
    val FluidSheetEase = CubicBezierEasing(0.32f, 0.72f, 0.0f, 1.0f)

    // -------------------------------------------------------------------------
    // Spatial Track (movement, scale, shape, corners — calm & controlled settle)
    // -------------------------------------------------------------------------

    /** Fast spatial spring for small icons, toggles, and immediate tap feedback. */
    val SpatialFast = spring<Float>(
        dampingRatio = 0.86f,
        stiffness = 620f,
    )

    /** Default spatial spring for cards, dialogs, and anchored morphs. */
    val SpatialDefault = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 420f,
    )

    /** Slow spatial spring for large sheets, banners, and horizontal tab carousels. */
    val SpatialSlow = spring<Float>(
        dampingRatio = 0.92f,
        stiffness = 340f,
    )

    /** Asymmetric press-down spring (immediate response under finger). */
    val PressSpring = spring<Float>(
        dampingRatio = 0.72f,
        stiffness = 560f,
    )

    /** Asymmetric release spring (organic fluid settle after lift). */
    val ReleaseSpring = spring<Float>(
        dampingRatio = 0.66f,
        stiffness = 320f,
    )

    // -------------------------------------------------------------------------
    // Effects Track (opacity, color, glow, scrim — STRICTLY ZERO overshoot)
    // -------------------------------------------------------------------------

    /** Zero-overshoot fast effects spring (glow, highlight, quick alpha). */
    val EffectsFast = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 680f,
    )

    /** Zero-overshoot default effects spring (scrim, card opacity, crossfades). */
    val EffectsDefault = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 440f,
    )

    // -------------------------------------------------------------------------
    // Named aliases kept for compatibility across all screens
    // -------------------------------------------------------------------------

    /** Horizontal carousel tab switch spring (zero overshoot, crisp settle). */
    val TabSlideSpring = SpatialSlow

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

    val ColorTween = tween<Color>(
        durationMillis = 180,
        easing = ButterEase,
    )

    val PlacementSpring = spring<IntOffset>(
        dampingRatio = 0.90f,
        stiffness = Spring.StiffnessMediumLow,
    )

    // -------------------------------------------------------------------------
    // Unified Close / Exit Transitions (synchronized fade + collapse, no gaps)
    // -------------------------------------------------------------------------

    /** Crisp vertical collapse whose fade and height finish together (zero blank gap). */
    val CollapseVerticalTween = tween<IntSize>(
        durationMillis = 200,
        easing = FluidSheetEase,
    )

    /** Slightly faster fade for vertical exits so content stays legible until nearly closed. */
    val ExitFadeTween = tween<Float>(
        durationMillis = 165,
        easing = ButterEase,
    )

    /** Crisp horizontal collapse (e.g. armed delete pill label). */
    val CollapseHorizontalTween = tween<IntSize>(
        durationMillis = 190,
        easing = FluidSheetEase,
    )

    /** Slightly faster fade for horizontal exits. */
    val ExitFadeHorizontalTween = tween<Float>(
        durationMillis = 155,
        easing = ButterEase,
    )

    /** Tactile pop-out exit for checkmarks and small badges. */
    val ExitPopScaleTween = tween<Float>(
        durationMillis = 150,
        easing = FluidSheetEase,
    )

    /** Quick fade paired with [ExitPopScaleTween]. */
    val ExitPopFadeTween = tween<Float>(
        durationMillis = 130,
        easing = ButterEase,
    )
}

internal fun readReducedMotionSetting(context: android.content.Context): Boolean = try {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
} catch (_: Throwable) {
    false
}

/**
 * Checks Android's system animator scale with consistent Compose call order and
 * refreshes the value whenever the host returns to ON_RESUME.
 */
@Composable
fun rememberPrefersReducedMotion(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduced by remember(context) { mutableStateOf(readReducedMotionSetting(context)) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduced = readReducedMotionSetting(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}
