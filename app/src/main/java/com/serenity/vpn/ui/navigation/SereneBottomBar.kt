package com.serenity.vpn.ui.navigation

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.sereneFocusable
import com.serenity.vpn.ui.components.sereneGlass
import kotlin.math.abs
import kotlin.math.max

/**
 * Floating Liquid Glass bottom navigation dock driven by a single continuous
 * `withFrameNanos` spring simulation loop:
 *
 * - **Zero drag lag**: pointer move events update [DockSpring] targets in place
 *   with zero coroutine cancellation or velocity reset.
 * - **Exact dual-clip magnification**: base muted icons/labels are clipped *outside*
 *   the pill using `PathFillType.EvenOdd`, while accented icons/labels are clipped
 *   *inside* and magnified by `1 + 0.16 * lift` — zero double text.
 * - **Complete motion suite**: elastic press swell, horizontal rubber-band overdrag,
 *   snap-latch lift, velocity/braking jelly squash & stretch, and touch glow wash.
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

    val currentTab by rememberUpdatedState(selectedTab)
    val currentOnSelect by rememberUpdatedState(onSelectTab)

    val tabs = SereneTab.entries
    val count = tabs.size
    val lastIndex = (count - 1).coerceAtLeast(0)
    val selectedIndex = tabs.indexOf(selectedTab).coerceIn(0, lastIndex)

    // Analytic continuous springs updated on a single frame clock (zero cancellation lag)
    val lens = remember { DockSpring(selectedIndex.toFloat()) }
    val lift = remember { DockSpring(0f) }
    val swell = remember { DockSpring(0f) }
    val stretch = remember { DockSpring(0f) }
    val jelly = remember { DockSpring(0f) }
    val glow = remember { DockSpring(0f) }
    val glowSpread = remember { DockSpring(0f) }

    var glowCenter by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var dropPending by remember { mutableStateOf(false) }

    // Dedicated clip paths so sibling drawWithContent blocks never mutate the same Path
    val outsideLensPath = remember { Path() }
    val insideLensPath = remember { Path() }

    // Wake signal so the frame loop uses 0% CPU when all dock springs are at rest
    val wakeChannel = remember { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }

    // Single unified 60/120Hz frame loop driving all springs, jelly wobble, and snap-latch lift drop
    LaunchedEffect(Unit) {
        while (true) {
            val anyActive = isPressed || isDragging || dropPending ||
                lens.isRunning || lift.isRunning || swell.isRunning ||
                stretch.isRunning || glow.isRunning || glowSpread.isRunning || jelly.isRunning
            if (!anyActive) {
                wakeChannel.receive()
            }
            var lastNs = 0L
            while (true) {
                val nowNs = withFrameNanos { it }
                val dt = if (lastNs == 0L) 1f / 60f else ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = nowNs

                lens.step(dt)
                lift.step(dt)
                swell.step(dt)
                stretch.step(dt)
                glow.step(dt)
                glowSpread.step(dt)

                // Drive jelly oscillator directly from real lens velocity & deceleration
                val jellyTarget = SereneDockPhysics.jellyTarget(lens.velocity, lens.acceleration)
                if (abs(jellyTarget - jelly.target) > 0.001f || !lens.isRunning && abs(jelly.target) > 0.001f) {
                    jelly.springTo(if (lens.isRunning) jellyTarget else 0f, SereneDockPhysics.JellySpring)
                }
                jelly.step(dt)

                // Snap-latch: a quick tap still rises all the way to full lift before settling down
                if (dropPending && !isPressed && lift.value >= SereneDockPhysics.LiftSnapThreshold) {
                    if (abs(lens.target - lens.value) <= SereneDockPhysics.LiftReleaseTolerance) {
                        dropPending = false
                        lift.springTo(0f, SereneDockPhysics.LiftSpring)
                    }
                }

                val stillActive = isPressed || isDragging || dropPending ||
                    lens.isRunning || lift.isRunning || swell.isRunning ||
                    stretch.isRunning || glow.isRunning || glowSpread.isRunning || jelly.isRunning
                if (!stillActive) break
            }
        }
    }

    // Keep lens aligned when selectedTab changes externally (e.g. tapping Home server card)
    LaunchedEffect(selectedIndex) {
        if (!isPressed && !isDragging) {
            hoveredIndex = selectedIndex
            lens.springTo(selectedIndex.toFloat(), SereneDockPhysics.TravelSpring)
            wakeChannel.trySend(Unit)
        }
    }

    val dragSlopPx = with(density) { 6.dp.toPx() }
    val glowReachPx = with(density) { SereneDockPhysics.GlowReachDp.dp.toPx() }
    val lensGrowthPx = with(density) { SereneDockPhysics.LensGrowthDp.dp.toPx() }
    val rimWidthPx = with(density) { 0.85.dp.toPx() }
    val shadowOffsetPx = with(density) { 4.dp.toPx() }

    val restingPlatterColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.13f)
    } else {
        Color.Black.copy(alpha = 0.055f)
    }
    val glassShadowColor = if (palette.isDark) {
        Color.Black.copy(alpha = 0.44f)
    } else {
        Color.Black.copy(alpha = 0.14f)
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
            )
            .drawBehind {
                val g = glow.value
                if (g > 0.004f) {
                    val reach = glowReachPx * (1f + SereneDockPhysics.GlowSpreadGrowth * glowSpread.value)
                    val glowTint = if (palette.isDark) Color.White else palette.accent
                    val peak = SereneDockPhysics.GlowPeakAlpha * g * g
                    val glowR = (size.height * 0.49f).coerceAtLeast(0f)
                    val cr = CornerRadius(glowR, glowR)
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowTint.copy(alpha = peak),
                                glowTint.copy(alpha = peak * SereneDockPhysics.GlowWashShare),
                                Color.Transparent,
                            ),
                            center = glowCenter,
                            radius = reach,
                        ),
                        cornerRadius = cr,
                    )
                }
            }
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
                        val slopY = 28.dp.toPx()
                        val barHeight = size.height.toFloat().coerceAtLeast(1f)

                        isPressed = true
                        dropPending = false
                        hoveredIndex = initIdx
                        glowCenter = down.position

                        swell.springTo(1f, SereneDockPhysics.PressSpring)
                        lift.springTo(1f, SereneDockPhysics.LiftSpring)
                        glowSpread.jumpTo(0f)
                        glow.springTo(1f, SereneDockPhysics.GlowInSpring)
                        lens.springTo(initIdx.toFloat(), SereneDockPhysics.TravelSpring)
                        wakeChannel.trySend(Unit)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                tracker.addPosition(change.uptimeMillis, change.position)

                                if (!change.pressed) {
                                    releasedNormally = change.position.y in -slopY..(barHeight + slopY)
                                    break
                                }

                                glowCenter = change.position

                                if (!moved && abs(change.position.x - startX) > dragSlopPx) {
                                    moved = true
                                    isDragging = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }

                                if (moved) {
                                    // Rubber-band overdrag past left / right edges (instant target update, zero lag)
                                    val overshoot = change.position.x - change.position.x.coerceIn(0f, width)
                                    val maxPull = size.height * SereneDockPhysics.PullLimitRatio
                                    stretch.springTo(
                                        SereneDockPhysics.rubberBand(overshoot, maxPull),
                                        SereneDockPhysics.TrackSpring,
                                    )

                                    val rawPos = (change.position.x / slot) - 0.5f
                                    val boundedPos = when {
                                        rawPos < 0f -> SereneDockPhysics.rubberBand(rawPos, SereneDockPhysics.OverdragLimit)
                                        rawPos > lastIndex -> lastIndex + SereneDockPhysics.rubberBand(
                                            rawPos - lastIndex,
                                            SereneDockPhysics.OverdragLimit,
                                        )
                                        else -> rawPos
                                    }
                                    lens.springTo(boundedPos, SereneDockPhysics.FollowSpring)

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
                                    targetPos = lens.target,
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
                            if (releasedNormally) {
                                dropPending = true
                            } else {
                                dropPending = false
                                lift.springTo(0f, SereneDockPhysics.LiftSpring)
                            }

                            lens.springTo(targetIdx.toFloat(), SereneDockPhysics.TravelSpring)
                            swell.springTo(0f, SereneDockPhysics.PressSpring)
                            stretch.springTo(0f, SereneDockPhysics.PressSpring)
                            glow.springTo(0f, SereneDockPhysics.GlowOutSpring)
                            glowSpread.springTo(1f, SereneDockPhysics.GlowOutSpring)
                            wakeChannel.trySend(Unit)

                            if (releasedNormally) {
                                val targetTab = tabs[targetIdx]
                                if (targetTab != currentTab) {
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
                    val pos = lens.value

                    val growth = lensGrowthPx * l * 0.55f
                    val lensW = (slotW + growth) * (1f + j)
                    val lensH = (size.height * (1f - abs(j) * SereneDockPhysics.JellyAspectRatio * 0.14f))
                        .coerceIn(size.height * 0.72f, size.height)
                    val centerX = (pos + 0.5f) * slotW
                    val left = centerX - lensW / 2f
                    val top = (size.height - lensH) / 2f
                    // Keep corner radius strictly below half-height to avoid Skia/HWUI
                    // horizontal seam artifacts at y = top + lensH / 2f on press.
                    val pillR = (lensH * 0.49f).coerceAtLeast(0f)
                    val cr = CornerRadius(pillR, pillR)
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

                    // 1) Resting neutral platter — clears cleanly into glass as lens lifts
                    val platterAlpha = restingPlatterColor.alpha * (1f - liftedClamped)
                    if (platterAlpha > 0.005f) {
                        drawRoundRect(
                            color = restingPlatterColor.copy(alpha = platterAlpha),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                    }

                    // 2) Single-pass lifted glass fill + inset rim (zero verticalGradient seam,
                    //    zero per-frame Brush allocation).
                    if (liftedClamped > 0.01f) {
                        drawRoundRect(
                            color = if (palette.isDark) {
                                Color.White.copy(alpha = 0.16f * liftedClamped)
                            } else {
                                Color.White.copy(alpha = 0.92f * liftedClamped)
                            },
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                        val halfStroke = rimWidthPx * 0.5f
                        val rimW = (lensW - rimWidthPx).coerceAtLeast(0f)
                        val rimH = (lensH - rimWidthPx).coerceAtLeast(0f)
                        val rimR = (rimH * 0.49f).coerceAtLeast(0f)
                        drawRoundRect(
                            color = if (palette.isDark) {
                                Color.White.copy(alpha = 0.28f * liftedClamped)
                            } else {
                                Color.Black.copy(alpha = 0.09f * liftedClamped)
                            },
                            topLeft = Offset(left + halfStroke, top + halfStroke),
                            size = Size(rimW, rimH),
                            cornerRadius = CornerRadius(rimR, rimR),
                            style = Stroke(width = rimWidthPx),
                        )
                    }
                },
        ) {
            // 1) OUTSIDE layer: muted icons/labels clipped outside the pill via its own Path
            //    (no Offscreen FBO allocation, no shared Path mutation).
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val slotW = size.width / count
                        val l = lift.value.coerceIn(0f, 1.2f)
                        val j = jelly.value
                        val pos = lens.value

                        val growth = lensGrowthPx * l * 0.55f
                        val lensW = (slotW + growth) * (1f + j)
                        val lensH = (size.height * (1f - abs(j) * SereneDockPhysics.JellyAspectRatio * 0.14f))
                            .coerceIn(size.height * 0.72f, size.height)
                        val centerX = (pos + 0.5f) * slotW
                        val left = centerX - lensW / 2f
                        val top = (size.height - lensH) / 2f
                        val pillR = (lensH * 0.49f).coerceAtLeast(0f)
                        val cr = CornerRadius(pillR, pillR)

                        outsideLensPath.reset()
                        outsideLensPath.addRoundRect(
                            RoundRect(
                                rect = Rect(left, top, left + lensW, top + lensH),
                                cornerRadius = cr,
                            ),
                        )

                        clipPath(outsideLensPath, clipOp = ClipOp.Difference) {
                            this@drawWithContent.drawContent()
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    NavDockItem(
                        tab = tab,
                        tint = palette.textPrimary.copy(alpha = 0.42f),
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
                        val pos = lens.value

                        val growth = lensGrowthPx * l * 0.55f
                        val lensW = (slotW + growth) * (1f + j)
                        val lensH = (size.height * (1f - abs(j) * SereneDockPhysics.JellyAspectRatio * 0.14f))
                            .coerceIn(size.height * 0.72f, size.height)
                        val centerX = (pos + 0.5f) * slotW
                        val left = centerX - lensW / 2f
                        val top = (size.height - lensH) / 2f
                        val pillR = (lensH * 0.49f).coerceAtLeast(0f)
                        val cr = CornerRadius(pillR, pillR)

                        insideLensPath.reset()
                        insideLensPath.addRoundRect(
                            RoundRect(
                                rect = Rect(left, top, left + lensW, top + lensH),
                                cornerRadius = cr,
                            ),
                        )

                        val magnify = 1f + SereneDockPhysics.LensMagnify * l.coerceIn(0f, 1f)
                        clipPath(insideLensPath) {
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
                    val isCurrentTab = tab == selectedTab
                    NavDockItem(
                        tab = tab,
                        tint = palette.accent,
                        selected = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .sereneFocusable(shape = SereneShapes.Capsule)
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyUp &&
                                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.Spacebar)
                                ) {
                                    if (tab != currentTab) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(tab)
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                            .semantics {
                                role = Role.Tab
                                this.selected = isCurrentTab
                                onClick {
                                    if (tab != currentTab) {
                                        currentOnSelect(tab)
                                    }
                                    true
                                }
                            },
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
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = if (selected) stringResource(tab.labelRes) else null,
            tint = tint,
            modifier = Modifier.size(SereneDockPhysics.IconSize),
        )
    }
}
