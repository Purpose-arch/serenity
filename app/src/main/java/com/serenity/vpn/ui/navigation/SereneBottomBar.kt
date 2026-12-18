package com.serenity.vpn.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
 * Sized strictly by [SereneTokens]. Uses [rememberUpdatedState] so taps/drags
 * always resolve the live [selectedTab] (fixes getting stuck off Home).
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
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var fingerPos by remember { mutableStateOf(Offset.Unspecified) }
    var barPullX by remember { mutableFloatStateOf(0f) }

    val animFraction = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            hoveredIndex = selectedIndex
            animFraction.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.64f, stiffness = 360f),
            )
        }
    }

    val visualFraction = if (isDragging) dragFraction else animFraction.value
    val activeIdx = if (isDragging) hoveredIndex else selectedIndex

    val deltaFromTarget = abs(visualFraction - selectedIndex.toFloat()).coerceIn(0f, 1.5f)
    val dragStretch = if (isDragging) 0.12f + (deltaFromTarget * 0.14f) else (deltaFromTarget * 0.18f)
    val pillScale by animateFloatAsState(
        targetValue = if (isDragging) 1.10f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 400f),
        label = "BarPillScale",
    )
    val animatedStretch by animateFloatAsState(
        targetValue = dragStretch.coerceIn(0f, 0.28f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "BarPillStretch",
    )
    val animatedBarPull by animateFloatAsState(
        targetValue = if (isDragging) barPullX else 0f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 340f),
        label = "BarPull",
    )
    val animBarGlow by animateFloatAsState(
        targetValue = if (isDragging && fingerPos != Offset.Unspecified) 0.20f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 380f),
        label = "BarGlow",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SereneTokens.BottomBarMarginH,
                vertical = SereneTokens.BottomBarMarginV,
            )
            .graphicsLayer {
                translationX = animatedBarPull
                scaleX = 1f + if (isDragging) 0.015f else 0f
                scaleY = 1f + if (isDragging) 0.02f else 0f
            }
            .height(SereneTokens.BottomBarHeight)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceGlass,
                rimTop = palette.specularLine,
                rimBottom = palette.rimBottom,
                rimWidth = 0.85.dp,
                specularTopAlpha = 0.14f,
            )
            .clip(SereneShapes.Capsule)
            .drawWithContent {
                drawContent()
                if (animBarGlow > 0.005f && fingerPos != Offset.Unspecified) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.glow.copy(alpha = animBarGlow), Color.Transparent),
                            center = fingerPos,
                            radius = size.height * 1.45f,
                        ),
                    )
                }
            }
            .padding(SereneTokens.BottomBarPadding),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slotWidthDp = maxWidth / count
            val slotWidthPx = with(density) { slotWidthDp.toPx() }.coerceAtLeast(1f)
            val maxPullPx = with(density) { 8.dp.toPx() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tabs, slotWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val startX = down.position.x
                            var releasedNormally = false
                            isDragging = true
                            fingerPos = down.position
                            val rawInit = ((down.position.x / slotWidthPx) - 0.5f)
                                .coerceIn(0f, (count - 1).toFloat())
                            dragFraction = rawInit
                            val initIdx = (down.position.x / slotWidthPx).toInt().coerceIn(0, count - 1)
                            hoveredIndex = initIdx
                            barPullX = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!change.pressed) {
                                        releasedNormally = true
                                        break
                                    }
                                    fingerPos = change.position
                                    val dx = change.position.x - startX
                                    barPullX = maxPullPx * tanh((dx / (slotWidthPx * 1.6f)).toDouble()).toFloat()

                                    val f = ((change.position.x / slotWidthPx) - 0.5f)
                                        .coerceIn(-0.08f, (count - 1) + 0.08f)
                                    dragFraction = f
                                    val nextIdx = (change.position.x / slotWidthPx).toInt().coerceIn(0, count - 1)
                                    if (nextIdx != hoveredIndex) {
                                        hoveredIndex = nextIdx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    change.consume()
                                }
                            } finally {
                                val finalIdx = hoveredIndex.coerceIn(0, count - 1)
                                val releaseFrac = dragFraction.coerceIn(0f, (count - 1).toFloat())
                                isDragging = false
                                barPullX = 0f
                                scope.launch {
                                    animFraction.snapTo(releaseFrac)
                                    animFraction.animateTo(
                                        targetValue = finalIdx.toFloat(),
                                        animationSpec = spring(dampingRatio = 0.64f, stiffness = 360f),
                                    )
                                }
                                if (releasedNormally) {
                                    val target = tabs[finalIdx]
                                    if (target != currentTab) {
                                        currentOnSelect(target)
                                    }
                                }
                            }
                        }
                    },
            ) {
                Box(
                    modifier = Modifier
                        .offset { IntOffset((visualFraction * slotWidthPx).roundToInt(), 0) }
                        .width(slotWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = pillScale + animatedStretch * 0.52f
                            scaleY = pillScale - animatedStretch * 0.14f
                        }
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = if (isDragging) {
                                palette.accent.copy(alpha = if (palette.isDark) 0.34f else 0.22f)
                            } else {
                                palette.accentSoft
                            },
                            rimTop = palette.specularLine,
                            rimBottom = palette.accent.copy(alpha = 0.24f),
                            rimWidth = 0.85.dp,
                            specularTopAlpha = if (isDragging) 0.22f else 0.14f,
                        ),
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, tab ->
                        val isActive = index == activeIdx
                        val tint by animateColorAsState(
                            targetValue = if (isActive) palette.accent else palette.textSecondary,
                            animationSpec = tween(170),
                            label = "NavIconTint",
                        )
                        val iconScale by animateFloatAsState(
                            targetValue = when {
                                isActive && isDragging -> 1.22f
                                isActive -> 1.12f
                                else -> 0.96f
                            },
                            animationSpec = spring(dampingRatio = 0.60f, stiffness = 420f),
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
}
