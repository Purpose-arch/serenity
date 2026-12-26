package com.serenity.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.serenity.vpn.ui.navigation.SereneDockPhysics
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * Interruptible swipe-to-dismiss wrapper applying exact interaction physics from
 * Emil Kowalski's `sonner` and `vaul`:
 * - Multi-touch lock (tracks only the initial pointer ID).
 * - Rubber-band friction when dragging upward against resistance.
 * - Velocity flick threshold (`0.11 px/ms` = `110 px/s`, exact `sonner` constant)
 *   OR distance threshold (`36.dp`) to dismiss cleanly.
 * - Smooth spring settle back when released below threshold.
 * - Instant fade/snap when system reduced motion is enabled.
 */
@Composable
fun SereneSwipeDismissPill(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val currentOnDismiss = rememberUpdatedState(onDismiss)

    val offsetY = remember { Animatable(0f) }
    val dismissDistancePx = with(density) { 36.dp.toPx() }
    val upLimitPx = with(density) { 28.dp.toPx() }
    val dismissTargetPx = with(density) { 120.dp.toPx() }
    val velocityThresholdPxPerSec = with(density) { 110.dp.toPx() } // matches sonner's 0.11 CSS px/ms

    Box(
        modifier = modifier
            .graphicsLayer {
                val y = offsetY.value
                translationY = y
                val progress = (y / (dismissDistancePx * 1.8f)).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.72f
                scaleX = 1f - progress * 0.04f
                scaleY = 1f - progress * 0.04f
            }
            .pointerInput(reducedMotion, dismissDistancePx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val startY = down.position.y
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var dragged = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            break
                        }
                        val dy = change.position.y - startY
                        if (abs(dy) > 4.dp.toPx()) {
                            dragged = true
                            change.consume()
                        }
                        if (dragged) {
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val damped = if (dy < 0f) {
                                // Rubber-band friction when pulling upward (opposite dismiss direction)
                                SereneDockPhysics.rubberBand(dy, upLimitPx)
                            } else {
                                dy
                            }
                            scope.launch {
                                offsetY.snapTo(damped)
                            }
                        }
                    }

                    if (!dragged) return@awaitEachGesture
                    val velocityY = tracker.calculateVelocity().y
                    val shouldDismiss = offsetY.value > dismissDistancePx || velocityY > velocityThresholdPxPerSec
                    if (shouldDismiss) {
                        scope.launch {
                            if (reducedMotion) {
                                currentOnDismiss.value()
                            } else {
                                offsetY.animateTo(
                                    targetValue = dismissTargetPx,
                                    animationSpec = SereneMotion.SpatialFast,
                                    initialVelocity = velocityY.coerceAtLeast(0f),
                                )
                                currentOnDismiss.value()
                            }
                        }
                    } else {
                        scope.launch {
                            if (reducedMotion) {
                                offsetY.snapTo(0f)
                            } else {
                                offsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = SereneMotion.SpatialDefault,
                                    initialVelocity = velocityY,
                                )
                            }
                        }
                    }
                }
            },
    ) {
        content()
    }
}
