package com.serenity.vpn.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import kotlin.math.abs
import kotlin.math.tanh

internal data class TactileCapsuleTransform(
    val translationX: Float,
    val translationY: Float,
    val scaleX: Float,
    val scaleY: Float,
)

/**
 * Exact 5-step Apple-style tactile button physics:
 * 1. Fully rounded capsule with subtle `#D7F0FF` 0.5dp top hairline (`sereneGlass(drawTopHairline = true)`)
 * 2. Grows on press (never shrinks) so the control stays visible under the finger
 * 3. Spring-damped velocity response
 * 4. Soft radial light (`alpha = 0.25f`) tracking the finger
 * 5. Elastic `tanh` drag stretch preserving visual area:
 *    `tx = maxDrag * tanh(dx / 90)`, `long = 1 + far / (1.2 * width)`,
 *    `scaleX = grow * long`, `scaleY = grow / long`.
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
 * Apple-style tactile capsule modifier with spring physics, grow-on-press,
 * moving radial specular highlight under finger, and elastic `tanh` drag stretch.
 * Defers translation/scale/glow reads to draw/layer phases so dragging stays silky smooth.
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
    val maxDragPx = with(density) { maxDragDp.dp.toPx() }
    val falloffPx = with(density) { 45.dp.toPx() }

    var isPressed by remember { mutableStateOf(false) }
    var pointerPos by remember { mutableStateOf(Offset.Unspecified) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val target = computeTactileCapsuleTransform(
        pressed = isPressed,
        dragDeltaX = dragDelta.x,
        dragDeltaY = dragDelta.y,
        widthPx = sizePx.width.toFloat(),
        pressScale = pressScale,
        maxDragPx = maxDragPx,
        dragFalloffPx = falloffPx,
    )

    val springSpec = remember { spring<Float>(dampingRatio = 0.58f, stiffness = 340f) }
    val animTx by animateFloatAsState(target.translationX, springSpec, label = "TactileTx")
    val animTy by animateFloatAsState(target.translationY, springSpec, label = "TactileTy")
    val animSx by animateFloatAsState(target.scaleX, springSpec, label = "TactileSx")
    val animSy by animateFloatAsState(target.scaleY, springSpec, label = "TactileSy")
    val animGlow by animateFloatAsState(
        targetValue = if (isPressed && pointerPos != Offset.Unspecified) glowAlpha else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 400f),
        label = "TactileGlow",
    )

    this
        .onSizeChanged { sizePx = it }
        .graphicsLayer {
            translationX = animTx
            translationY = animTy
            scaleX = animSx
            scaleY = animSy
        }
        .pointerInput(enabled) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val startPos = down.position
                isPressed = true
                pointerPos = startPos
                dragDelta = Offset.Zero
                try {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        pointerPos = change.position
                        dragDelta = change.position - startPos
                    }
                } finally {
                    isPressed = false
                    dragDelta = Offset.Zero
                }
            }
        }
        .clip(shape)
        .drawWithContent {
            drawContent()
            if (animGlow > 0.005f && pointerPos != Offset.Unspecified) {
                val radius = (size.maxDimension * 0.78f).coerceAtLeast(64f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = animGlow), Color.Transparent),
                        center = pointerPos,
                        radius = radius,
                    ),
                )
            }
        }
}
