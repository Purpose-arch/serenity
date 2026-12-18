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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.sereneGlass
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh
import kotlinx.coroutines.launch

/**
 * Floating icons-only Liquid Glass bottom navigation capsule.
 * Uses [onSizeChanged] (zero subcomposition unlike BoxWithConstraints) and defers
 * all spring/drag reads into [offset] and [graphicsLayer] for locked 120fps transitions.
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

    var innerWidthPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var barPullX by remember { mutableFloatStateOf(0f) }

    val animFraction = remember { Animatable(selectedIndex.toFloat()) }
    val pillSpring = remember { spring<Float>(dampingRatio = 0.80f, stiffness = 480f) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            hoveredIndex = selectedIndex
            animFraction.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = pillSpring,
            )
        }
    }

    val activeIdx = if (isDragging) hoveredIndex else selectedIndex
    val pillScale by animateFloatAsState(
        targetValue = if (isDragging) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
        label = "BarPillScale",
    )
    val animatedBarPull by animateFloatAsState(
        targetValue = if (isDragging) barPullX else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 440f),
        label = "BarPull",
    )

    val maxPullPx = with(density) { 7.dp.toPx() }
    val dragSlopPx = with(density) { 6.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SereneTokens.BottomBarMarginH,
                vertical = SereneTokens.BottomBarMarginV,
            )
            .graphicsLayer {
                translationX = animatedBarPull
            }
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
        val slotWidthPx = if (innerWidthPx > 0) (innerWidthPx.toFloat() / count) else 1f
        val slotWidthDp = with(density) { slotWidthPx.toDp() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { innerWidthPx = it.width }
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
                        dragFraction = animFraction.value
                        barPullX = 0f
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
                                    val dx = change.position.x - startX
                                    barPullX = maxPullPx * tanh((dx / (slot * 1.6f)).toDouble()).toFloat()

                                    val f = ((change.position.x / slot) - 0.5f)
                                        .coerceIn(-0.06f, (count - 1) + 0.06f)
                                    dragFraction = f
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
                            val releaseFrac = dragFraction.coerceIn(0f, (count - 1).toFloat())
                            barPullX = 0f
                            if (wasDragging) {
                                scope.launch { animFraction.snapTo(releaseFrac) }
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
                },
        ) {
            if (innerWidthPx > 0) {
                Box(
                    modifier = Modifier
                        .offset {
                            val frac = if (isDragging) dragFraction else animFraction.value
                            IntOffset((frac * slotWidthPx).roundToInt(), 0)
                        }
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val frac = if (isDragging) dragFraction else animFraction.value
                            val delta = abs(frac - selectedIndex.toFloat()).coerceIn(0f, 1.0f)
                            val stretch = (if (isDragging) 0.08f + delta * 0.10f else delta * 0.12f)
                                .coerceIn(0f, 0.22f)
                            scaleX = pillScale + stretch * 0.40f
                            scaleY = pillScale - stretch * 0.10f
                        }
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = palette.accentSoft,
                            rimTop = palette.specularLine,
                            rimBottom = palette.accent.copy(alpha = 0.24f),
                            rimWidth = 0.8.dp,
                            specularTopAlpha = 0.14f,
                        ),
                )
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, tab ->
                    val isActive = index == activeIdx
                    val tint by animateColorAsState(
                        targetValue = if (isActive) palette.accent else palette.textSecondary,
                        animationSpec = tween(140),
                        label = "NavIconTint",
                    )
                    val iconScale by animateFloatAsState(
                        targetValue = when {
                            isActive && isDragging -> 1.18f
                            isActive -> 1.08f
                            else -> 0.96f
                        },
                        animationSpec = spring(dampingRatio = 0.76f, stiffness = 480f),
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
