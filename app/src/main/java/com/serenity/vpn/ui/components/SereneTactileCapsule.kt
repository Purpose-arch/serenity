package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.abs
import kotlin.math.tanh
import kotlinx.coroutines.launch

internal data class TactileCapsuleTransform(
    val translationX: Float,
    val translationY: Float,
    val scaleX: Float,
    val scaleY: Float,
)

/**
 * Tactile liquid-glass button physics:
 * 1. Fully rounded capsule with subtle hairline rim
 * 2. Grows on press (never shrinks) so the control stays visible under the finger
 * 3. Asymmetric spring response (fast engagement down, fluid settle on release)
 * 4. Soft radial light tracking the finger on the zero-overshoot Effects track
 * 5. Elastic `tanh` drag stretch preserving visual area
 */
internal fun computeTactileCapsuleTransform(
    pressed: Boolean,
    dragDeltaX: Float,
    dragDeltaY: Float,
    widthPx: Float,
    pressScale: Float = 1.12f,
    maxDragPx: Float = 20f,
    dragFalloffPx: Float = 90f,
): TactileCapsuleTransform {
    val safeFalloff = dragFalloffPx.coerceAtLeast(1f)
    val safeWidth = widthPx.coerceAtLeast(48f)
    val tx = if (pressed) maxDragPx * tanh((dragDeltaX / safeFalloff).toDouble()).toFloat() else 0f
    val ty = if (pressed) (maxDragPx * 0.6f) * tanh((dragDeltaY / safeFalloff).toDouble()).toFloat() else 0f
    val grow = if (pressed) pressScale else 1f
    val far = if (pressed) (abs(tx) + abs(ty) * 0.35f) else 0f
    val long = 1f + (far / (1.2f * safeWidth)).coerceIn(0f, 0.16f)
    return TactileCapsuleTransform(
        translationX = tx,
        translationY = ty,
        scaleX = grow * long,
        scaleY = grow / long,
    )
}

/**
 * Apple-style tactile capsule modifier with zero recomposition on pointer moves:
 * pointer position, drag delta, and spring transforms are read strictly inside
 * [graphicsLayer] and [drawWithContent] — keeping taps and drags locked at 120fps.
 */
fun Modifier.sereneTactileCapsule(
    enabled: Boolean = true,
    shape: Shape,
    pressScale: Float = 1.10f,
    maxDragDp: Float = 8f,
    glowColor: Color = Color.White,
    glowAlpha: Float = 0.25f,
): Modifier = composed {
    if (!enabled) return@composed this

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val maxDragPx = with(density) { maxDragDp.dp.toPx() }
    val falloffPx = with(density) { 45.dp.toPx() }

    val pointerPos = remember { mutableStateOf(Offset.Unspecified) }
    val sizePx = remember { mutableStateOf(IntSize.Zero) }
    val isPressed = remember { mutableStateOf(false) }

    val animTx = remember { Animatable(0f) }
    val animTy = remember { Animatable(0f) }
    val animSx = remember { Animatable(1f) }
    val animSy = remember { Animatable(1f) }
    val animGlow = remember { Animatable(0f) }

    this
        .zIndex(if (isPressed.value) 1f else 0f)
        .onSizeChanged { sizePx.value = it }
        .graphicsLayer {
            translationX = animTx.value
            translationY = animTy.value
            scaleX = animSx.value
            scaleY = animSy.value
        }
        .pointerInput(enabled, reducedMotion, pressScale, maxDragPx, falloffPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val startPos = down.position
                pointerPos.value = startPos
                isPressed.value = true

                val glowJob = scope.launch {
                    animGlow.animateTo(glowAlpha, SereneMotion.EffectsFast)
                }
                var pressSxJob: kotlinx.coroutines.Job? = null
                var pressSyJob: kotlinx.coroutines.Job? = null
                var dragSnapJob: kotlinx.coroutines.Job? = null
                if (!reducedMotion) {
                    val t = computeTactileCapsuleTransform(
                        pressed = true,
                        dragDeltaX = 0f,
                        dragDeltaY = 0f,
                        widthPx = sizePx.value.width.toFloat(),
                        pressScale = pressScale,
                        maxDragPx = maxDragPx,
                        dragFalloffPx = falloffPx,
                    )
                    pressSxJob = scope.launch { animSx.animateTo(t.scaleX, SereneMotion.PressSpring) }
                    pressSyJob = scope.launch { animSy.animateTo(t.scaleY, SereneMotion.PressSpring) }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        pointerPos.value = change.position
                        if (!reducedMotion) {
                            val d = change.position - startPos
                            val t = computeTactileCapsuleTransform(
                                pressed = true,
                                dragDeltaX = d.x,
                                dragDeltaY = d.y,
                                widthPx = sizePx.value.width.toFloat(),
                                pressScale = pressScale,
                                maxDragPx = maxDragPx,
                                dragFalloffPx = falloffPx,
                            )
                            pressSxJob?.cancel()
                            pressSyJob?.cancel()
                            dragSnapJob?.cancel()
                            dragSnapJob = scope.launch {
                                animTx.snapTo(t.translationX)
                                animTy.snapTo(t.translationY)
                                animSx.snapTo(t.scaleX)
                                animSy.snapTo(t.scaleY)
                            }
                        }
                    }
                } finally {
                    isPressed.value = false
                    pressSxJob?.cancel()
                    pressSyJob?.cancel()
                    dragSnapJob?.cancel()
                    glowJob.cancel()
                    scope.launch { animGlow.animateTo(0f, SereneMotion.EffectsFast) }
                    if (!reducedMotion) {
                        scope.launch { animTx.animateTo(0f, SereneMotion.ReleaseSpring) }
                        scope.launch { animTy.animateTo(0f, SereneMotion.ReleaseSpring) }
                        scope.launch { animSx.animateTo(1f, SereneMotion.ReleaseSpring) }
                        scope.launch { animSy.animateTo(1f, SereneMotion.ReleaseSpring) }
                    }
                }
            }
        }
        .clip(shape)
        .drawWithContent {
            drawContent()
            val g = animGlow.value
            val p = pointerPos.value
            if (g > 0.005f && p != Offset.Unspecified) {
                val radius = (size.maxDimension * 0.78f).coerceAtLeast(64f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = g), Color.Transparent),
                        center = p,
                        radius = radius,
                    ),
                )
            }
        }
}
