package com.serenity.vpn.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.sereneGlass
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Floating Liquid Glass bottom navigation dock with exact dual-clip lens rendering:
 *
 * - **Zero double-text**: base muted icons/labels are clipped with an even-odd inverse
 *   path *outside* the pill capsule, while accented icons/labels are clipped *inside*
 *   the pill capsule and magnified by `1 + 0.16 * lift`. No pixel is ever drawn twice.
 * - **Clean lift transition**: resting state shows a soft neutral platter; pressing or
 *   dragging smoothly clears the platter into a lifted clear glass lens with a soft shadow.
 * - **Uninterrupted spring physics**: `snapshotFlow` drives the jelly oscillator and
 *   snap-latch lift drop without cancelling running animations.
 * - **Immediate drag response**: tracked single-job spring updates follow the finger
 *   across tabs with rubber-band edge overdrag and 100ms fling projection.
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
    val lastIndex = (count - 1).coerceAtLeast(0)
    val selectedIndex = tabs.indexOf(selectedTab).coerceIn(0, lastIndex)

    // Core spring animatables
    val lensPos = remember { Animatable(selectedIndex.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    val stretch = remember { Animatable(0f) }
    val jelly = remember { Animatable(0f) }
    val glowAlpha = remember { Animatable(0f) }
    val glowSpread = remember { Animatable(0f) }

    var glowCenter by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var lastLensVelocity by remember { mutableFloatStateOf(0f) }
    var dropPending by remember { mutableStateOf(false) }

    // Single-owner animation jobs so drag events never pile up competing springs
    val lensJobRef = remember { mutableStateOf<Job?>(null) }
    val stretchJobRef = remember { mutableStateOf<Job?>(null) }
    val liftJobRef = remember { mutableStateOf<Job?>(null) }
    val jellyJobRef = remember { mutableStateOf<Job?>(null) }

    // Reusable paths for zero-allocation clipping inside drawWithContent
    val lensClipPath = remember { Path() }
    val outsideClipPath = remember { Path() }

    // Observe lens velocity without restarting on every frame
    LaunchedEffect(Unit) {
        snapshotFlow { lensPos.velocity }
            .collect { v ->
                val accel = (v - lastLensVelocity) * 60f
                lastLensVelocity = v
                val target = SereneDockPhysics.jellyTarget(v, accel)
                if (abs(target - jelly.targetValue) > 0.01f) {
                    jellyJobRef.value?.cancel()
                    jellyJobRef.value = scope.launch {
                        jelly.animateTo(target, SereneDockPhysics.JellySpring)
                    }
                }
            }
    }

    // Keep lens aligned when selectedTab changes externally (e.g. tapping Home server card)
    LaunchedEffect(selectedIndex) {
        if (!isPressed && !isDragging) {
            hoveredIndex = selectedIndex
            lensJobRef.value?.cancel()
            lensJobRef.value = scope.launch {
                lensPos.animateTo(selectedIndex.toFloat(), SereneDockPhysics.TravelSpring)
            }
        }
    }

    // Snap-latch: a quick tap still lifts the lens all the way before dropping smoothly
    LaunchedEffect(Unit) {
        snapshotFlow {
            Triple(dropPending && !isPressed, lift.value, abs(lensPos.targetValue - lensPos.value))
        }.collectLatest { (readyToDrop, currentLift, distance) ->
            if (readyToDrop &&
                currentLift >= SereneDockPhysics.LiftSnapThreshold &&
                distance <= SereneDockPhysics.LiftReleaseTolerance
            ) {
                dropPending = false
                liftJobRef.value?.cancel()
                liftJobRef.value = scope.launch {
                    lift.animateTo(0f, SereneDockPhysics.LiftSpring)
                }
            }
        }
    }

    val dragSlopPx = with(density) { 6.dp.toPx() }
    val glowReachPx = with(density) { SereneDockPhysics.GlowReachDp.dp.toPx() }
    val lensGrowthPx = with(density) { SereneDockPhysics.LensGrowthDp.dp.toPx() }
    val rimWidthPx = with(density) { 0.8.dp.toPx() }
    val shadowOffsetPx = with(density) { 4.dp.toPx() }

    // Resting platter matches iOS/glass tab bar: subtle recessed neutral pill
    val restingPlatterColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.13f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val glassShadowColor = if (palette.isDark) {
        Color.Black.copy(alpha = 0.44f)
    } else {
        Color.Black.copy(alpha = 0.12f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = SereneTokens.BottomBarMarginH,
                vertical = SereneTokens.BottomBarMarginV,
            )
            .graphicsLayer {
                val growth = SereneDockPhysics.pressGrowth(size.width) * swell.value
                val stretchPx = stretch.value
                scaleX = (1f + growth) * (1f + abs(stretchPx) / max(size.width, 1f) * SereneDockPhysics.PullStretchFactor)
                scaleY = 1f + growth * 0.92f
                translationX = stretchPx
            }
            .shadow(
                elevation = if (palette.isDark) 18.dp else 14.dp,
                shape = SereneShapes.Capsule,
                ambientColor = glassShadowColor,
                spotColor = glassShadowColor,
            )
            .height(SereneTokens.BottomBarHeight)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceGlass,
                rimTop = if (palette.isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.85f),
                rimBottom = if (palette.isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.10f),
                rimWidth = 0.8.dp,
                specularTopAlpha = if (palette.isDark) 0.06f else 0.10f,
                drawTopHairline = false,
            )
            .drawBehind {
                val g = glowAlpha.value
                if (g > 0.004f) {
                    val reach = glowReachPx * (1f + SereneDockPhysics.GlowSpreadGrowth * glowSpread.value)
                    val peak = SereneDockPhysics.GlowPeakAlpha * g * g
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = peak),
                                Color.White.copy(alpha = peak * SereneDockPhysics.GlowWashShare),
                                Color.Transparent,
                            ),
                            center = glowCenter,
                            radius = reach,
                        ),
                    )
                }
            }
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
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)

                        var moved = false
                        var releasedNormally = false
                        val initIdx = (startX / slot).toInt().coerceIn(0, lastIndex)

                        isPressed = true
                        dropPending = false
                        hoveredIndex = initIdx
                        glowCenter = down.position

                        scope.launch { swell.animateTo(1f, SereneDockPhysics.PressSpring) }
                        liftJobRef.value?.cancel()
                        liftJobRef.value = scope.launch { lift.animateTo(1f, SereneDockPhysics.LiftSpring) }
                        scope.launch { glowSpread.snapTo(0f) }
                        scope.launch { glowAlpha.animateTo(1f, SereneDockPhysics.GlowInSpring) }
                        lensJobRef.value?.cancel()
                        lensJobRef.value = scope.launch {
                            lensPos.animateTo(initIdx.toFloat(), SereneDockPhysics.TravelSpring)
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(change.uptimeMillis, change.position)

                                if (!change.pressed) {
                                    releasedNormally = true
                                    break
                                }

                                glowCenter = change.position

                                if (!moved && abs(change.position.x - startX) > dragSlopPx) {
                                    moved = true
                                    isDragging = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }

                                if (moved) {
                                    // Rubber-band overdrag past left / right edges
                                    val overshoot = change.position.x - change.position.x.coerceIn(0f, width)
                                    val maxPull = size.height * SereneDockPhysics.PullLimitRatio
                                    val rubberX = SereneDockPhysics.rubberBand(overshoot, maxPull)
                                    stretchJobRef.value?.cancel()
                                    stretchJobRef.value = scope.launch {
                                        stretch.animateTo(rubberX, SereneDockPhysics.TrackSpring)
                                    }

                                    val rawPos = (change.position.x / slot) - 0.5f
                                    val boundedPos = when {
                                        rawPos < 0f -> SereneDockPhysics.rubberBand(rawPos, SereneDockPhysics.OverdragLimit)
                                        rawPos > lastIndex -> lastIndex + SereneDockPhysics.rubberBand(
                                            rawPos - lastIndex,
                                            SereneDockPhysics.OverdragLimit,
                                        )
                                        else -> rawPos
                                    }
                                    lensJobRef.value?.cancel()
                                    lensJobRef.value = scope.launch {
                                        lensPos.animateTo(boundedPos, SereneDockPhysics.FollowSpring)
                                    }

                                    val nextIdx = (change.position.x / slot).toInt().coerceIn(0, lastIndex)
                                    if (nextIdx != hoveredIndex) {
                                        hoveredIndex = nextIdx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            isPressed = false
                            val vx = tracker.calculateVelocity().x
                            val targetIdx = if (releasedNormally && moved) {
                                SereneDockPhysics.projectFlingIndex(
                                    targetPos = lensPos.targetValue,
                                    velocityPxPerSec = vx,
                                    slotWidthPx = slot,
                                    currentIndex = hoveredIndex,
                                    lastIndex = lastIndex,
                                )
                            } else if (releasedNormally) {
                                hoveredIndex.coerceIn(0, lastIndex)
                            } else {
                                tabs.indexOf(currentTab).coerceIn(0, lastIndex)
                            }

                            if (targetIdx != hoveredIndex && releasedNormally) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }

                            isDragging = false
                            dropPending = true

                            lensJobRef.value?.cancel()
                            lensJobRef.value = scope.launch {
                                lensPos.animateTo(targetIdx.toFloat(), SereneDockPhysics.TravelSpring)
                            }
                            scope.launch { swell.animateTo(0f, SereneDockPhysics.PressSpring) }
                            stretchJobRef.value?.cancel()
                            stretchJobRef.value = scope.launch {
                                stretch.animateTo(0f, SereneDockPhysics.PressSpring)
                            }
                            scope.launch { glowAlpha.animateTo(0f, SereneDockPhysics.GlowOutSpring) }
                            scope.launch { glowSpread.animateTo(1f, SereneDockPhysics.GlowOutSpring) }

                            if (releasedNormally) {
                                val targetTab = tabs[targetIdx]
                                if (targetTab != currentTab) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    currentOnSelect(targetTab)
                                }
                            }
                        }
                    }
                }
                .drawBehind {
                    val slotW = size.width / count
                    val l = lift.value.coerceIn(0f, 1.2f)
                    val liftedClamped = l.coerceIn(0f, 1f)
                    val j = jelly.value
                    val pos = lensPos.value

                    val growth = lensGrowthPx * l * 0.55f
                    val lensW = (slotW + growth) * (1f + j)
                    val lensH = (size.height + growth * 0.65f) * (1f - j * SereneDockPhysics.JellyAspectRatio * 0.45f)
                    val centerX = (pos + 0.5f) * slotW
                    val left = centerX - lensW / 2f
                    val top = (size.height - lensH) / 2f
                    val cr = CornerRadius(lensH / 2f, lensH / 2f)
                    val topLeft = Offset(left, top)
                    val pillSize = Size(lensW, lensH)

                    // Soft drop shadow when lens lifts off the dock
                    if (liftedClamped > 0.02f) {
                        drawRoundRect(
                            color = Color.Black.copy(
                                alpha = (if (palette.isDark) 0.30f else 0.11f) * liftedClamped,
                            ),
                            topLeft = Offset(left, top + shadowOffsetPx * liftedClamped),
                            size = pillSize,
                            cornerRadius = cr,
                        )
                    }

                    // 1) Resting neutral platter — clears cleanly as the lens lifts
                    val platterAlpha = restingPlatterColor.alpha * (1f - liftedClamped)
                    if (platterAlpha > 0.005f) {
                        drawRoundRect(
                            color = restingPlatterColor.copy(alpha = platterAlpha),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                    }

                    // 2) Clear lifted glass droplet fill + subtle vertical sheen
                    if (liftedClamped > 0.01f) {
                        drawRoundRect(
                            color = if (palette.isDark) {
                                Color.White.copy(alpha = 0.07f * liftedClamped)
                            } else {
                                Color.White.copy(alpha = 0.68f * liftedClamped)
                            },
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = (if (palette.isDark) 0.18f else 0.34f) * liftedClamped),
                                0.42f to Color.Transparent,
                                1f to Color.White.copy(alpha = (if (palette.isDark) 0.08f else 0.12f) * liftedClamped),
                                startY = top,
                                endY = top + lensH,
                            ),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (if (palette.isDark) 0.42f else 0.90f) * liftedClamped),
                                    Color.White.copy(alpha = (if (palette.isDark) 0.12f else 0.32f) * liftedClamped),
                                ),
                                startY = top,
                                endY = top + lensH,
                            ),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                            style = Stroke(width = rimWidthPx),
                        )
                    }
                },
        ) {
            // 1) OUTSIDE layer: muted icons/labels clipped with EvenOdd *outside* the pill.
            //    This completely prevents double-drawing / ghosted labels under the glass lens.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val slotW = size.width / count
                        val l = lift.value.coerceIn(0f, 1.2f)
                        val j = jelly.value
                        val pos = lensPos.value

                        val growth = lensGrowthPx * l * 0.55f
                        val lensW = (slotW + growth) * (1f + j)
                        val lensH = (size.height + growth * 0.65f) * (1f - j * SereneDockPhysics.JellyAspectRatio * 0.45f)
                        val centerX = (pos + 0.5f) * slotW
                        val left = centerX - lensW / 2f
                        val top = (size.height - lensH) / 2f
                        val cr = CornerRadius(lensH / 2f, lensH / 2f)

                        outsideClipPath.reset()
                        outsideClipPath.fillType = PathFillType.EvenOdd
                        outsideClipPath.addRect(Rect(0f, 0f, size.width, size.height))
                        outsideClipPath.addRoundRect(
                            RoundRect(
                                rect = Rect(left, top, left + lensW, top + lensH),
                                cornerRadius = cr,
                            ),
                        )

                        clipPath(outsideClipPath) {
                            this@drawWithContent.drawContent()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    NavDockItem(
                        tab = tab,
                        tint = palette.textSecondary,
                        selected = false,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }

            // 2) INSIDE layer: accent icons/labels clipped strictly *inside* the pill contour
            //    and magnified by `1 + 0.16 * lift`.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val slotW = size.width / count
                        val l = lift.value.coerceIn(0f, 1.2f)
                        val j = jelly.value
                        val pos = lensPos.value

                        val growth = lensGrowthPx * l * 0.55f
                        val lensW = (slotW + growth) * (1f + j)
                        val lensH = (size.height + growth * 0.65f) * (1f - j * SereneDockPhysics.JellyAspectRatio * 0.45f)
                        val centerX = (pos + 0.5f) * slotW
                        val left = centerX - lensW / 2f
                        val top = (size.height - lensH) / 2f
                        val cr = CornerRadius(lensH / 2f, lensH / 2f)

                        lensClipPath.reset()
                        lensClipPath.addRoundRect(
                            RoundRect(
                                rect = Rect(left, top, left + lensW, top + lensH),
                                cornerRadius = cr,
                            ),
                        )

                        val magnify = 1f + SereneDockPhysics.LensMagnify * l.coerceIn(0f, 1f)
                        clipPath(lensClipPath) {
                            withTransform({
                                scale(
                                    scaleX = magnify,
                                    scaleY = magnify,
                                    pivot = Offset(centerX, size.height / 2f),
                                )
                            }) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    NavDockItem(
                        tab = tab,
                        tint = palette.accent,
                        selected = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun NavDockItem(
    tab: SereneTab,
    tint: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(bottom = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SereneDockPhysics.LabelGap, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = if (selected) stringResource(tab.labelRes) else null,
            tint = tint,
            modifier = Modifier.size(SereneDockPhysics.IconSize),
        )
        Text(
            text = stringResource(tab.labelRes).lowercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = SereneDockPhysics.LabelSize,
                lineHeight = SereneDockPhysics.LabelLineHeight,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
