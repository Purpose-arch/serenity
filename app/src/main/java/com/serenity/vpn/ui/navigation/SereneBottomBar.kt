package com.serenity.vpn.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.sereneGlass
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * Floating Liquid Glass bottom navigation capsule matching FlClash v0.9.4:
 * - Dual-edge asymmetric springs (`leftEdge` & `rightEdge`) physically stretch the pill across tabs.
 * - Pill geometry is drawn strictly in [drawBehind] — ZERO recomposition and ZERO relayout per frame
 *   while dragging or switching tabs.
 */
@Composable
fun SereneBottomBar(
    selectedTab: SereneTab,
    onSelectTab: (SereneTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val currentTab by rememberUpdatedState(selectedTab)
    val currentOnSelect by rememberUpdatedState(onSelectTab)

    val tabs = SereneTab.entries
    val count = tabs.size
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)

    var isDragging by remember { mutableStateOf(false) }
    val dragFraction = remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }

    val leftEdge = remember { Animatable(selectedIndex.toFloat()) }
    val rightEdge = remember { Animatable(selectedIndex.toFloat() + 1f) }

    val leadSpring = remember { spring<Float>(dampingRatio = 0.88f, stiffness = 540f) }
    val trailSpring = remember { spring<Float>(dampingRatio = 0.86f, stiffness = 270f) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            hoveredIndex = selectedIndex
            val targetLeft = selectedIndex.toFloat()
            val targetRight = targetLeft + 1f
            val movingRight = targetLeft >= leftEdge.value
            launch {
                leftEdge.animateTo(
                    targetValue = targetLeft,
                    animationSpec = if (movingRight) trailSpring else leadSpring,
                )
            }
            launch {
                rightEdge.animateTo(
                    targetValue = targetRight,
                    animationSpec = if (movingRight) leadSpring else trailSpring,
                )
            }
        }
    }

    val activeIdx = if (isDragging) hoveredIndex else selectedIndex
    val dragSlopPx = with(density) { 6.dp.toPx() }
    val pillRimWidthPx = with(density) { 0.8.dp.toPx() }
    val pillRimTop = palette.specularLine
    val pillRimBottom = palette.accent.copy(alpha = 0.24f)
    val pillFill = palette.accentSoft

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SereneTokens.BottomBarMarginH,
                vertical = SereneTokens.BottomBarMarginV,
            )
            .height(SereneTokens.BottomBarHeight)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceGlass,
                rimTop = palette.specularLine,
                rimBottom = palette.rimBottom,
                rimWidth = 0.85.dp,
                specularTopAlpha = 0.14f,
                drawTopHairline = true,
            )
            .clip(SereneShapes.Capsule)
            .padding(SereneTokens.BottomBarPadding),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val slot = width / count
                        val startX = down.position.x
                        var moved = false
                        var releasedNormally = false
                        val initIdx = (down.position.x / slot).toInt().coerceIn(0, count - 1)
                        hoveredIndex = initIdx
                        dragFraction.floatValue = leftEdge.value
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    releasedNormally = true
                                    break
                                }
                                if (!moved && abs(change.position.x - startX) > dragSlopPx) {
                                    moved = true
                                    isDragging = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                if (moved) {
                                    val f = ((change.position.x / slot) - 0.5f)
                                        .coerceIn(0f, (count - 1).toFloat())
                                    dragFraction.floatValue = f
                                    val nextIdx = (change.position.x / slot).toInt().coerceIn(0, count - 1)
                                    if (nextIdx != hoveredIndex) {
                                        hoveredIndex = nextIdx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            val finalIdx = hoveredIndex.coerceIn(0, count - 1)
                            val wasDragging = moved
                            val releaseFrac = dragFraction.floatValue.coerceIn(0f, (count - 1).toFloat())
                            if (wasDragging) {
                                scope.launch {
                                    leftEdge.snapTo(releaseFrac)
                                    rightEdge.snapTo(releaseFrac + 1f)
                                }
                            }
                            isDragging = false
                            if (releasedNormally) {
                                val target = tabs[finalIdx]
                                if (target != currentTab) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(target)
                                }
                            }
                        }
                    }
                }
                .drawBehind {
                    val slotWidth = size.width / count
                    val curLeft = if (isDragging) dragFraction.floatValue else leftEdge.value
                    val curRight = if (isDragging) dragFraction.floatValue + 1f else rightEdge.value
                    val safeLeft = min(curLeft, curRight - 0.2f).coerceIn(0f, count.toFloat())
                    val safeRight = max(curRight, curLeft + 0.2f).coerceIn(0f, count.toFloat())
                    val x = safeLeft * slotWidth
                    val w = (safeRight - safeLeft) * slotWidth
                    val h = size.height
                    val cr = CornerRadius(h / 2f, h / 2f)
                    val topLeft = Offset(x, 0f)
                    val pillSize = Size(w, h)
                    drawRoundRect(
                        color = pillFill,
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                            startY = 0f,
                            endY = h * 0.44f,
                        ),
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                    )
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(pillRimTop, pillRimBottom),
                            startY = 0f,
                            endY = h,
                        ),
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                        style = Stroke(width = pillRimWidthPx),
                    )
                },
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isActive = index == activeIdx
                    val tint by animateColorAsState(
                        targetValue = if (isActive) palette.accent else palette.textSecondary,
                        animationSpec = tween(160, easing = SereneMotion.ButterEase),
                        label = "NavIconTint",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = if (isActive) 1.11f else 0.94f,
                        animationSpec = if (isActive) {
                            spring(dampingRatio = 0.72f, stiffness = 480f)
                        } else {
                            spring(dampingRatio = 0.92f, stiffness = 520f)
                        },
                        label = "NavIconScale",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = stringResource(tab.labelRes),
                            tint = tint,
                            modifier = Modifier
                                .size(SereneTokens.IconNav)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                }
            }
        }
    }
}
