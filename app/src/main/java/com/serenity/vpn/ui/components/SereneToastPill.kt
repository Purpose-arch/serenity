package com.serenity.vpn.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SereneNoticeKind {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
}

@Immutable
data class SereneNotice(
    val id: Long,
    val message: String,
    val kind: SereneNoticeKind = SereneNoticeKind.INFO,
    val durationMs: Long = computeNoticeDurationMs(message, kind),
)

/**
 * Reading-time-based auto-dismiss calculation. Scales smoothly with message length
 * and gives warnings/errors extra reading time without hardcoded per-screen constants.
 */
fun computeNoticeDurationMs(
    message: String,
    kind: SereneNoticeKind,
): Long {
    val chars = message.trim().length
    val baseMs = when (kind) {
        SereneNoticeKind.INFO, SereneNoticeKind.SUCCESS -> 1_600L
        SereneNoticeKind.WARNING -> 2_100L
        SereneNoticeKind.ERROR -> 2_600L
    }
    val perCharMs = when (kind) {
        SereneNoticeKind.INFO, SereneNoticeKind.SUCCESS -> 45L
        SereneNoticeKind.WARNING -> 55L
        SereneNoticeKind.ERROR -> 65L
    }
    val maxMs = if (kind == SereneNoticeKind.ERROR) 7_500L else 5_200L
    return (baseMs + chars * perCharMs).coerceIn(2_000L, maxMs)
}

@Stable
class SereneNoticeController {
    private var nextId by mutableLongStateOf(1L)
    var current by mutableStateOf<SereneNotice?>(null)
        private set

    fun show(
        message: String,
        kind: SereneNoticeKind = SereneNoticeKind.INFO,
    ) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        current = SereneNotice(
            id = nextId++,
            message = clean,
            kind = kind,
        )
    }

    fun dismiss(id: Long? = null) {
        val active = current ?: return
        if (id == null || active.id == id) {
            current = null
        }
    }
}

val LocalSereneNotice = staticCompositionLocalOf<SereneNoticeController?> { null }

/**
 * Unified top-anchored floating notification pill.
 * Zero arrows, zero swipe hints — pure glass capsule with bidirectional swipe-to-dismiss
 * (both up and down) and pause-on-drag auto-dismiss timing.
 */
@Composable
fun SereneNoticeHost(
    controller: SereneNoticeController,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val active = controller.current
    var isDragging by remember(active?.id) { mutableStateOf(false) }

    LaunchedEffect(active?.id, isDragging) {
        if (active == null || isDragging) return@LaunchedEffect
        delay(active.durationMs)
        controller.dismiss(active.id)
    }

    AnimatedContent(
        targetState = active,
        contentKey = { it?.id ?: -1L },
        transitionSpec = {
            if (targetState != null) {
                (slideInVertically(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
                    initialOffsetY = { -it },
                ) + scaleIn(
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f),
                    initialScale = 0.90f,
                ) + fadeIn(tween(180, easing = SereneMotion.ButterEase))) togetherWith
                    (slideOutVertically(
                        animationSpec = tween(160, easing = SereneMotion.FluidSheetEase),
                        targetOffsetY = { -it / 2 },
                    ) + fadeOut(tween(130))) using SizeTransform(clip = false)
            } else {
                fadeIn(tween(120)) togetherWith
                    (slideOutVertically(
                        animationSpec = tween(190, easing = SereneMotion.FluidSheetEase),
                        targetOffsetY = { -it },
                    ) + scaleOut(tween(190), targetScale = 0.90f) + fadeOut(tween(150))) using
                    SizeTransform(clip = false)
            }
        },
        modifier = modifier,
        label = "SereneNoticeHostAnim",
    ) { notice ->
        if (notice != null) {
            val dotColor = when (notice.kind) {
                SereneNoticeKind.SUCCESS -> palette.connected
                SereneNoticeKind.WARNING -> palette.warning
                SereneNoticeKind.ERROR -> palette.danger
                SereneNoticeKind.INFO -> palette.accent
            }
            SereneSwipeDismissPill(
                onDismiss = { controller.dismiss(notice.id) },
                onDragStateChanged = { dragging -> isDragging = dragging },
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(min = 120.dp, max = 340.dp)
                        .sereneRowSurface(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.surfaceGlass,
                            borderColor = palette.rimTop,
                            borderWidth = 0.8.dp,
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(dotColor, CircleShape),
                    )
                    Text(
                        text = notice.message.lowercase(Locale.ROOT),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Bidirectional interruptible swipe-to-dismiss wrapper:
 * - Swipes cleanly both upward and downward.
 * - Multi-touch lock (tracks only the initial pointer ID).
 * - Velocity flick threshold (`110 dp/s`) OR distance threshold (`32 dp`).
 * - Smooth spring settle back when released below threshold.
 */
@Composable
fun SereneSwipeDismissPill(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onDragStateChanged: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberPrefersReducedMotion()
    val currentOnDismiss = rememberUpdatedState(onDismiss)
    val currentOnDragStateChanged = rememberUpdatedState(onDragStateChanged)

    val offsetY = remember { Animatable(0f) }
    var dragOffsetPx by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var isDraggingLocal by remember { mutableStateOf(false) }
    val dismissDistancePx = with(density) { 32.dp.toPx() }
    val dismissTargetPx = with(density) { 112.dp.toPx() }
    val velocityThresholdPxPerSec = with(density) { 110.dp.toPx() }

    Box(
        modifier = modifier
            .graphicsLayer {
                val y = if (isDraggingLocal) dragOffsetPx else offsetY.value
                translationY = y
                val progress = (abs(y) / (dismissDistancePx * 1.9f)).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.72f
                scaleX = 1f - progress * 0.05f
                scaleY = 1f - progress * 0.05f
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
                            if (!dragged) {
                                dragged = true
                                isDraggingLocal = true
                                currentOnDragStateChanged.value(true)
                            }
                            change.consume()
                        }
                        if (dragged) {
                            tracker.addPosition(change.uptimeMillis, change.position)
                            dragOffsetPx = dy
                        }
                    }

                    if (!dragged) return@awaitEachGesture
                    val endOffset = dragOffsetPx
                    isDraggingLocal = false
                    currentOnDragStateChanged.value(false)
                    val velocityY = tracker.calculateVelocity().y
                    val shouldDismiss = abs(endOffset) > dismissDistancePx ||
                        abs(velocityY) > velocityThresholdPxPerSec
                    if (shouldDismiss) {
                        val dir = if (abs(velocityY) > velocityThresholdPxPerSec) {
                            if (velocityY >= 0f) 1f else -1f
                        } else {
                            if (endOffset >= 0f) 1f else -1f
                        }
                        scope.launch {
                            offsetY.snapTo(endOffset)
                            if (reducedMotion) {
                                currentOnDismiss.value()
                            } else {
                                offsetY.animateTo(
                                    targetValue = dir * dismissTargetPx,
                                    animationSpec = SereneMotion.SpatialFast,
                                    initialVelocity = velocityY,
                                )
                                currentOnDismiss.value()
                            }
                        }
                    } else {
                        scope.launch {
                            offsetY.snapTo(endOffset)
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
