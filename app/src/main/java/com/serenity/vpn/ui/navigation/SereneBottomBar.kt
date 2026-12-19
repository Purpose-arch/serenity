package com.serenity.vpn.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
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
import kotlinx.coroutines.launch

/**
 * Floating Liquid Glass bottom navigation dock ported directly from FlClash v0.9.6
 * (`prism_ui/lib/navigation_dock.dart` & `shaders/liquid_glass.frag`):
 *
 * - **Elastic press swell & rubber-band overdrag** (`_swell`, `_stretch`) across the whole dock.
 * - **Lifted Liquid Glass droplet lens** (`_lift`): even a quick tap latches the lens upward
 *   past `0.975f` before settling back down into the resting tinted platter.
 * - **Velocity-driven jelly squash & stretch** (`_jelly`): fast slides stretch the lens wide and
 *   low; braking squashes it smoothly with exact `tanh` saturation.
 * - **Interactive touch glow** (`_touchGlow`): lights the bar under the finger and spreads out
 *   on release.
 * - **Dual-layer clipped tint & magnification**: icons and labels under the moving lens are
 *   clipped to the exact capsule contour, tinted to the accent color, and magnified by `16% * lift`
 *   so destinations morph pixel-by-pixel along the glass edge.
 * - **Zero top hairline artifact**: clean curved optical rim all the way around.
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

    // Core FlClash spring state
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

    // Reusable path for zero-allocation clipping inside drawWithContent
    val lensClipPath = remember { Path() }

    // Jelly oscillator driven by lens velocity & deceleration
    LaunchedEffect(lensPos.velocity) {
        val v = lensPos.velocity
        val accel = (v - lastLensVelocity) * 60f
        lastLensVelocity = v
        val target = FlClashDockPhysics.jellyTarget(v, accel)
        if (abs(target - jelly.targetValue) > 0.008f) {
            jelly.animateTo(target, FlClashDockPhysics.JellySpring)
        }
    }

    // Keep lens aligned when selectedTab changes externally (e.g. tapping Home server card)
    LaunchedEffect(selectedIndex) {
        if (!isPressed && !isDragging) {
            hoveredIndex = selectedIndex
            lensPos.animateTo(selectedIndex.toFloat(), FlClashDockPhysics.TravelSpring)
        }
    }

    // FlClash snap-latch: a quick tap still lifts the lens all the way before dropping
    LaunchedEffect(lift.value, lensPos.value, dropPending, isPressed) {
        if (dropPending && !isPressed && lift.value >= FlClashDockPhysics.LiftSnapThreshold) {
            if (abs(lensPos.targetValue - lensPos.value) <= FlClashDockPhysics.LiftReleaseTolerance) {
                dropPending = false
                lift.animateTo(0f, FlClashDockPhysics.LiftSpring)
            }
        }
    }

    val dragSlopPx = with(density) { 6.dp.toPx() }
    val glowReachPx = with(density) { FlClashDockPhysics.GlowReachDp.dp.toPx() }
    val lensGrowthPx = with(density) { FlClashDockPhysics.LensGrowthDp.dp.toPx() }
    val rimWidthPx = with(density) { 0.9.dp.toPx() }
    val chromaticPx = with(density) { 1.1.dp.toPx() }

    val restingPlatterColor = if (palette.isDark) {
        Color.White.copy(alpha = 0.11f)
    } else {
        Color.Black.copy(alpha = 0.075f)
    }
    val glassShadowColor = if (palette.isDark) {
        Color.Black.copy(alpha = 0.42f)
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
                val growth = FlClashDockPhysics.pressGrowth(size.width) * swell.value
                val stretchPx = stretch.value
                val scaleX = (1f + growth) * (1f + abs(stretchPx) / max(size.width, 1f) * FlClashDockPhysics.PullStretchFactor)
                val scaleY = 1f + growth * 0.92f
                this.scaleX = scaleX
                this.scaleY = scaleY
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
                // Interactive touch glow lighting the bar under the finger
                val g = glowAlpha.value
                if (g > 0.004f) {
                    val reach = glowReachPx * (1f + FlClashDockPhysics.GlowSpreadGrowth * glowSpread.value)
                    val peak = FlClashDockPhysics.GlowPeakAlpha * g * g
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = peak),
                                Color.White.copy(alpha = peak * FlClashDockPhysics.GlowWashShare),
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

                        scope.launch { swell.animateTo(1f, FlClashDockPhysics.PressSpring) }
                        scope.launch { lift.animateTo(1f, FlClashDockPhysics.LiftSpring) }
                        scope.launch { glowSpread.snapTo(0f) }
                        scope.launch { glowAlpha.animateTo(1f, FlClashDockPhysics.GlowInSpring) }
                        scope.launch { lensPos.animateTo(initIdx.toFloat(), FlClashDockPhysics.TravelSpring) }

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
                                    val maxPull = size.height * FlClashDockPhysics.PullLimitRatio
                                    val rubberX = FlClashDockPhysics.rubberBand(overshoot, maxPull)
                                    scope.launch { stretch.animateTo(rubberX, FlClashDockPhysics.TrackSpring) }

                                    val rawPos = (change.position.x / slot) - 0.5f
                                    val boundedPos = when {
                                        rawPos < 0f -> FlClashDockPhysics.rubberBand(rawPos, FlClashDockPhysics.OverdragLimit)
                                        rawPos > lastIndex -> lastIndex + FlClashDockPhysics.rubberBand(
                                            rawPos - lastIndex,
                                            FlClashDockPhysics.OverdragLimit,
                                        )
                                        else -> rawPos
                                    }
                                    scope.launch { lensPos.animateTo(boundedPos, FlClashDockPhysics.FollowSpring) }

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
                                FlClashDockPhysics.projectFlingIndex(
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

                            scope.launch { lensPos.animateTo(targetIdx.toFloat(), FlClashDockPhysics.TravelSpring) }
                            scope.launch { swell.animateTo(0f, FlClashDockPhysics.PressSpring) }
                            scope.launch { stretch.animateTo(0f, FlClashDockPhysics.PressSpring) }
                            scope.launch { glowAlpha.animateTo(0f, FlClashDockPhysics.GlowOutSpring) }
                            scope.launch { glowSpread.animateTo(1f, FlClashDockPhysics.GlowOutSpring) }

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
                    val l = lift.value.coerceIn(0f, 1.25f)
                    val j = jelly.value
                    val pos = lensPos.value

                    val growth = lensGrowthPx * l * 0.55f
                    val lensW = (slotW + growth) * (1f + j)
                    val lensH = (size.height + growth * 0.65f) * (1f - j * FlClashDockPhysics.JellyAspectRatio * 0.45f)
                    val centerX = (pos + 0.5f) * slotW
                    val left = centerX - lensW / 2f
                    val top = (size.height - lensH) / 2f
                    val cr = CornerRadius(lensH / 2f, lensH / 2f)
                    val topLeft = Offset(left, top)
                    val pillSize = Size(lensW, lensH)

                    // Soft lifted shadow beneath the glass droplet
                    if (l > 0.02f) {
                        drawRoundRect(
                            color = Color.Black.copy(alpha = (if (palette.isDark) 0.28f else 0.12f) * l.coerceIn(0f, 1f)),
                            topLeft = Offset(left, top + 3.dp.toPx() * l),
                            size = pillSize,
                            cornerRadius = cr,
                        )
                    }

                    // 1) Resting platter (soft neutral pill) fades cleanly into raised clear lens
                    val platterAlpha = (1f - l.coerceIn(0f, 1f)) * 1f
                    if (platterAlpha > 0.01f) {
                        drawRoundRect(
                            color = restingPlatterColor.copy(alpha = restingPlatterColor.alpha * platterAlpha),
                            topLeft = topLeft,
                            size = pillSize,
                            cornerRadius = cr,
                        )
                    }

                    // 2) Raised Liquid Glass body fill (clearer in middle, refracting edge glow)
                    val lensFillAlpha = (0.10f + 0.10f * l).coerceIn(0f, 0.28f)
                    drawRoundRect(
                        color = if (palette.isDark) {
                            palette.accent.copy(alpha = lensFillAlpha * (1f - 0.35f * l.coerceIn(0f, 1f)))
                        } else {
                            Color.White.copy(alpha = 0.52f + 0.26f * l.coerceIn(0f, 1f))
                        },
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                    )

                    // 3) Subtle vertical optical curvature sheen (no straight hairline stripe!)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = (if (palette.isDark) 0.16f else 0.36f) * (0.4f + 0.6f * l.coerceIn(0f, 1f))),
                            0.38f to Color.Transparent,
                            0.75f to Color.Transparent,
                            1f to Color.White.copy(alpha = (if (palette.isDark) 0.08f else 0.14f) * l.coerceIn(0f, 1f)),
                            startY = top,
                            endY = top + lensH,
                        ),
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                    )

                    // 4) Chromatic dispersion rim flash when lifted (inspired by prism_ui liquid_glass.frag)
                    if (l > 0.05f) {
                        val dispAlpha = 0.20f * l.coerceIn(0f, 1f)
                        drawRoundRect(
                            color = Color(0xFF4FC3F7).copy(alpha = dispAlpha),
                            topLeft = Offset(left - chromaticPx * 0.45f, top),
                            size = pillSize,
                            cornerRadius = cr,
                            style = Stroke(width = rimWidthPx),
                        )
                        drawRoundRect(
                            color = Color(0xFFFF8A65).copy(alpha = dispAlpha * 0.6f),
                            topLeft = Offset(left + chromaticPx * 0.45f, top),
                            size = pillSize,
                            cornerRadius = cr,
                            style = Stroke(width = rimWidthPx),
                        )
                    }

                    // 5) Crisp curved outer rim following the full rounded capsule
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (palette.isDark) 0.34f + 0.28f * l.coerceIn(0f, 1f) else 0.92f),
                                palette.accent.copy(alpha = 0.22f + 0.22f * l.coerceIn(0f, 1f)),
                            ),
                            startY = top,
                            endY = top + lensH,
                        ),
                        topLeft = topLeft,
                        size = pillSize,
                        cornerRadius = cr,
                        style = Stroke(width = rimWidthPx),
                    )
                },
        ) {
            // Base muted layer (all tabs rendered in textSecondary)
            Row(
                modifier = Modifier.fillMaxSize(),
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

            // Dual-layer Liquid Glass lens overlay: clipped to the exact moving capsule,
            // magnified by 1 + 0.16 * lift, and tinted strictly in accent color.
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val slotW = size.width / count
                        val l = lift.value.coerceIn(0f, 1.25f)
                        val j = jelly.value
                        val pos = lensPos.value

                        val growth = lensGrowthPx * l * 0.55f
                        val lensW = (slotW + growth) * (1f + j)
                        val lensH = (size.height + growth * 0.65f) * (1f - j * FlClashDockPhysics.JellyAspectRatio * 0.45f)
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

                        val magnify = 1f + FlClashDockPhysics.LensMagnify * l.coerceIn(0f, 1f)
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
        verticalArrangement = Arrangement.spacedBy(FlClashDockPhysics.LabelGap, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = if (selected) stringResource(tab.labelRes) else null,
            tint = tint,
            modifier = Modifier.size(FlClashDockPhysics.IconSize),
        )
        Text(
            text = stringResource(tab.labelRes).lowercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = FlClashDockPhysics.LabelSize,
                lineHeight = FlClashDockPhysics.LabelLineHeight,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
