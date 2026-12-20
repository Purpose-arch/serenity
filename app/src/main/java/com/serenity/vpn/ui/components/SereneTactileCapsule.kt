package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.tanh
import kotlinx.coroutines.Job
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
 * Apple-style tactile capsule modifier backed by [Modifier.Node] with zero recomposition
 * and zero `composed {}` allocation overhead on list rows.
 */
fun Modifier.sereneTactileCapsule(
    enabled: Boolean = true,
    shape: Shape,
    pressScale: Float = 1.10f,
    maxDragDp: Float = 8f,
    glowColor: Color = Color.White,
    glowAlpha: Float = 0.25f,
): Modifier {
    if (!enabled) return this
    return this then TactileCapsuleElement(
        shape = shape,
        pressScale = pressScale,
        maxDragDp = maxDragDp,
        glowColor = glowColor,
        glowAlpha = glowAlpha,
    )
}

private data class TactileCapsuleElement(
    val shape: Shape,
    val pressScale: Float,
    val maxDragDp: Float,
    val glowColor: Color,
    val glowAlpha: Float,
) : ModifierNodeElement<TactileCapsuleNode>() {
    override fun create(): TactileCapsuleNode = TactileCapsuleNode(
        shape = shape,
        pressScale = pressScale,
        maxDragDp = maxDragDp,
        glowColor = glowColor,
        glowAlpha = glowAlpha,
    )

    override fun update(node: TactileCapsuleNode) {
        node.updateParams(
            shape = shape,
            pressScale = pressScale,
            maxDragDp = maxDragDp,
            glowColor = glowColor,
            glowAlpha = glowAlpha,
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "sereneTactileCapsule"
        properties["shape"] = shape
        properties["pressScale"] = pressScale
        properties["maxDragDp"] = maxDragDp
        properties["glowColor"] = glowColor
        properties["glowAlpha"] = glowAlpha
    }
}

private class TactileCapsuleNode(
    private var shape: Shape,
    private var pressScale: Float,
    private var maxDragDp: Float,
    private var glowColor: Color,
    private var glowAlpha: Float,
) : DelegatingNode(),
    LayoutModifierNode,
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {

    private var pointerPos: Offset = Offset.Unspecified
    private var widthPx: Float = 0f
    private var isPressed: Boolean = false
    private var reducedMotion: Boolean = false
    private var maxDragPx: Float = 0f
    private var falloffPx: Float = 1f

    private val animTx = Animatable(0f)
    private val animTy = Animatable(0f)
    private val animSx = Animatable(1f)
    private val animSy = Animatable(1f)
    private val animGlow = Animatable(0f)

    private val pointerInputNode = delegate(
        SuspendingPointerInputModifierNode {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val startPos = down.position
                pointerPos = startPos
                isPressed = true
                invalidatePlacement()

                val glowJob: Job = coroutineScope.launch {
                    animGlow.animateTo(glowAlpha, SereneMotion.EffectsFast)
                }
                var pressSxJob: Job? = null
                var pressSyJob: Job? = null
                var dragSnapJob: Job? = null
                if (!reducedMotion) {
                    val t = computeTactileCapsuleTransform(
                        pressed = true,
                        dragDeltaX = 0f,
                        dragDeltaY = 0f,
                        widthPx = widthPx,
                        pressScale = pressScale,
                        maxDragPx = maxDragPx,
                        dragFalloffPx = falloffPx,
                    )
                    pressSxJob = coroutineScope.launch { animSx.animateTo(t.scaleX, SereneMotion.PressSpring) }
                    pressSyJob = coroutineScope.launch { animSy.animateTo(t.scaleY, SereneMotion.PressSpring) }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        pointerPos = change.position
                        invalidateDraw()
                        if (!reducedMotion) {
                            val d = change.position - startPos
                            val t = computeTactileCapsuleTransform(
                                pressed = true,
                                dragDeltaX = d.x,
                                dragDeltaY = d.y,
                                widthPx = widthPx,
                                pressScale = pressScale,
                                maxDragPx = maxDragPx,
                                dragFalloffPx = falloffPx,
                            )
                            pressSxJob?.cancel()
                            pressSyJob?.cancel()
                            dragSnapJob?.cancel()
                            dragSnapJob = coroutineScope.launch {
                                animTx.snapTo(t.translationX)
                                animTy.snapTo(t.translationY)
                                animSx.snapTo(t.scaleX)
                                animSy.snapTo(t.scaleY)
                            }
                        }
                    }
                } finally {
                    isPressed = false
                    invalidatePlacement()
                    pressSxJob?.cancel()
                    pressSyJob?.cancel()
                    dragSnapJob?.cancel()
                    glowJob.cancel()
                    coroutineScope.launch { animGlow.animateTo(0f, SereneMotion.EffectsFast) }
                    if (!reducedMotion) {
                        coroutineScope.launch { animTx.animateTo(0f, SereneMotion.ReleaseSpring) }
                        coroutineScope.launch { animTy.animateTo(0f, SereneMotion.ReleaseSpring) }
                        coroutineScope.launch { animSx.animateTo(1f, SereneMotion.ReleaseSpring) }
                        coroutineScope.launch { animSy.animateTo(1f, SereneMotion.ReleaseSpring) }
                    }
                }
            }
        },
    )

    override fun onAttach() {
        val density = currentValueOf(LocalDensity)
        val context = currentValueOf(LocalContext)
        reducedMotion = readReducedMotionSetting(context)
        maxDragPx = with(density) { maxDragDp.dp.toPx() }
        falloffPx = with(density) { 45.dp.toPx() }
    }

    override fun onDetach() {
        isPressed = false
        pointerPos = Offset.Unspecified
    }

    fun updateParams(
        shape: Shape,
        pressScale: Float,
        maxDragDp: Float,
        glowColor: Color,
        glowAlpha: Float,
    ) {
        val needsRedraw = this.glowColor != glowColor || this.glowAlpha != glowAlpha
        val needsPlacement = this.shape != shape || this.pressScale != pressScale
        this.shape = shape
        this.pressScale = pressScale
        this.maxDragDp = maxDragDp
        this.glowColor = glowColor
        this.glowAlpha = glowAlpha
        if (isAttached) {
            val density = currentValueOf(LocalDensity)
            maxDragPx = with(density) { maxDragDp.dp.toPx() }
            falloffPx = with(density) { 45.dp.toPx() }
            if (needsPlacement) invalidatePlacement()
            if (needsRedraw) invalidateDraw()
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        widthPx = placeable.width.toFloat()
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(
                x = 0,
                y = 0,
                zIndex = if (isPressed) 1f else 0f,
            ) {
                translationX = animTx.value
                translationY = animTy.value
                scaleX = animSx.value
                scaleY = animSy.value
                clip = true
                this.shape = this@TactileCapsuleNode.shape
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val g = animGlow.value
        val p = pointerPos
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
