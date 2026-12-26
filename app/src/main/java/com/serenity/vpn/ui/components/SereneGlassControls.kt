package com.serenity.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val GlassPillFillDark = Color(0x3DFFFFFF)
private val GlassPillRimTopDark = Color(0x42FFFFFF)
private val GlassPillRimTopLight = Color(0x18000000)
private val GlassPillRimBottomDark = Color(0x14FFFFFF)
private val GlassPillRimBottomLight = Color(0x14000000)
private val GlassSwitchThumbRimBottom = Color(0x22000000)
private val GlassPrimaryRimTop = Color(0x66FFFFFF)

/**
 * Draggable Liquid Glass segmented control.
 * Uses [onSizeChanged] (zero subcomposition unlike BoxWithConstraints) and [rememberUpdatedState]
 * so tapping/dragging back to the first option (e.g. "auto") always resolves cleanly at 120fps.
 */
@Composable
fun <T> SereneLiquidSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = SereneTokens.SegmentedHeight,
    enabled: Boolean = true,
    progressFraction: Float? = null,
    progressColor: Color = LocalSerenePalette.current.accent,
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    if (items.isEmpty()) return
    val currentItems by rememberUpdatedState(items)
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)

    val selectedIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val count = items.size

    var innerWidthPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    val animFraction = remember { Animatable(selectedIndex.toFloat()) }
    val pillSpring = remember { spring<Float>(dampingRatio = 0.80f, stiffness = 480f) }

    val progressVisible = progressFraction != null
    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction?.coerceIn(0f, 1f) ?: 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 220f),
        label = "SegmentProgressFill",
    )
    val progressAlpha by animateFloatAsState(
        targetValue = if (progressVisible) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (progressVisible) 200 else 420,
            easing = com.serenity.vpn.ui.components.SereneMotion.FluidSheetEase,
        ),
        label = "SegmentProgressAlpha",
    )

    val reducedMotion = rememberPrefersReducedMotion()
    LaunchedEffect(selectedIndex, isDragging, reducedMotion) {
        if (!isDragging) {
            dragIndex = selectedIndex
            if (reducedMotion) {
                animFraction.snapTo(selectedIndex.toFloat())
            } else {
                animFraction.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = pillSpring,
                )
            }
        }
    }

    val activeIdx = if (isDragging) dragIndex else selectedIndex
    val pressScale by animateFloatAsState(
        targetValue = if (isDragging && !reducedMotion) 1.035f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "SegmentScale",
    )
    val dragSlopPx = with(density) { 6.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceSubtle,
                borderColor = palette.rimTop.copy(alpha = 0.45f),
                borderWidth = 0.6.dp,
            )
            .clip(SereneShapes.Capsule),
    ) {
        if (progressAlpha > 0.005f && innerWidthPx > 0) {
            val totalTrackDp = with(density) { (innerWidthPx.toDp() + 8.dp) }
            val minCapsuleDp = height
            val targetFillDp = (totalTrackDp * animatedProgress.coerceIn(0f, 1f))
                .coerceAtLeast(minCapsuleDp)
                .coerceAtMost(totalTrackDp)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = progressAlpha },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(targetFillDp)
                        .fillMaxHeight()
                        .clip(SereneShapes.Capsule)
                        .background(
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to progressColor.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                                0.72f to progressColor.copy(alpha = if (palette.isDark) 0.25f else 0.16f),
                                1f to progressColor.copy(alpha = if (palette.isDark) 0.34f else 0.22f),
                            ),
                            shape = SereneShapes.Capsule,
                        ),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
        ) {
        val slotWidthPx = if (innerWidthPx > 0) (innerWidthPx.toFloat() / count) else 1f
        val slotWidthDp = with(density) { slotWidthPx.toDp() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height((height - 8.dp).coerceAtLeast(32.dp))
                .onSizeChanged { innerWidthPx = it.width }
                .pointerInput(count, enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val slot = width / count
                        val startX = down.position.x
                        var moved = false
                        var releasedNormally = false
                        val initIdx = (down.position.x / slot).toInt().coerceIn(0, count - 1)
                        dragIndex = initIdx
                        dragFraction = animFraction.value
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    val h = size.height.toFloat().coerceAtLeast(1f)
                                    val slopY = 24.dp.toPx()
                                    releasedNormally = change.position.y in -slopY..(h + slopY)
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
                                    dragFraction = f
                                    val nextIdx = (change.position.x / slot).toInt().coerceIn(0, count - 1)
                                    if (nextIdx != dragIndex) {
                                        dragIndex = nextIdx
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    change.consume()
                                }
                            }
                        } finally {
                            val finalIdx = dragIndex.coerceIn(0, count - 1)
                            val wasDragging = moved
                            val releaseFrac = if (wasDragging) dragFraction.coerceIn(0f, (count - 1).toFloat()) else animFraction.value
                            if (wasDragging) {
                                scope.launch { animFraction.snapTo(releaseFrac) }
                            }
                            isDragging = false
                            if (releasedNormally) {
                                val liveItems = currentItems
                                if (finalIdx < liveItems.size) {
                                    val chosen = liveItems[finalIdx].first
                                    if (chosen != currentSelected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(chosen)
                                    }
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
                            val velocityStretch = if (reducedMotion) {
                                0f
                            } else {
                                abs(frac - selectedIndex.toFloat()).coerceIn(0f, 0.25f)
                            }
                            scaleX = pressScale + velocityStretch * 0.14f
                            scaleY = pressScale - velocityStretch * 0.06f
                        }
                        .shadow(
                            elevation = if (palette.isDark) 0.dp else 2.dp,
                            shape = SereneShapes.Capsule,
                            ambientColor = Color.Black.copy(alpha = 0.10f),
                            spotColor = Color.Black.copy(alpha = 0.10f),
                        )
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = if (palette.isDark) GlassPillFillDark else Color(0xFFFFFFFF),
                            rimTop = if (palette.isDark) GlassPillRimTopDark else GlassPillRimTopLight,
                            rimBottom = if (palette.isDark) GlassPillRimBottomDark else GlassPillRimBottomLight,
                            rimWidth = 0.7.dp,
                            specularTopAlpha = if (palette.isDark) 0.10f else 0.04f,
                        ),
                )
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, (_, label) ->
                    val isActive = index == activeIdx
                    val textColor by animateColorAsState(
                        targetValue = if (isActive) palette.textPrimary else palette.textSecondary,
                        animationSpec = SereneMotion.ColorTween,
                        label = "SegmentText",
                    )
                    val textScale by animateFloatAsState(
                        targetValue = if (isActive) 1.03f else 0.98f,
                        animationSpec = SereneMotion.SpatialFast,
                        label = "SegmentTextScale",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .sereneFocusable(shape = SereneShapes.Capsule, enabled = enabled)
                            .onKeyEvent { event ->
                                if (enabled && event.type == KeyEventType.KeyUp &&
                                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.Spacebar)
                                ) {
                                    val liveItems = currentItems
                                    if (index < liveItems.size && liveItems[index].first != currentSelected) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnSelect(liveItems[index].first)
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                            .semantics {
                                role = Role.Tab
                                this.selected = isActive
                                if (enabled) {
                                    onClick {
                                        val liveItems = currentItems
                                        if (index < liveItems.size && liveItems[index].first != currentSelected) {
                                            currentOnSelect(liveItems[index].first)
                                        }
                                        true
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SereneFadingText(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = textColor,
                            maxLines = 1,
                            fadeWidth = 14.dp,
                            modifier = Modifier.graphicsLayer {
                                scaleX = textScale
                                scaleY = textScale
                            },
                        )
                    }
                }
            }
        }
        }
    }
}

/**
 * Custom Liquid Glass toggle switch with spring-animated stretching droplet thumb.
 */
@Composable
fun SereneGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)
    var pressed by remember { mutableStateOf(false) }

    val reducedMotion = rememberPrefersReducedMotion()
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.accent else palette.surfaceSubtle,
        animationSpec = SereneMotion.ColorTween,
        label = "SwitchTrack",
    )
    val checkedProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "SwitchCheckedProgress",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "SwitchThumbOffset",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed && !reducedMotion) 29.dp else 24.dp,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.80f, stiffness = 520f),
        label = "SwitchThumbWidth",
    )
    val effectiveOffset = (thumbOffset - (thumbWidth - 24.dp) * checkedProgress).coerceIn(0.dp, 22.dp)

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 30.dp)
            .sereneFocusable(shape = SereneShapes.Capsule)
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.Spacebar)
                ) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnChange(!currentChecked)
                    true
                } else {
                    false
                }
            }
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
                onClick {
                    currentOnChange(!currentChecked)
                    true
                }
            }
            .clip(SereneShapes.Capsule)
            .background(trackColor, SereneShapes.Capsule)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var releasedNormally = false
                    pressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                val slop = 24.dp.toPx()
                                val inBounds = change.position.x in -slop..(size.width + slop) &&
                                    change.position.y in -slop..(size.height + slop)
                                if (!change.isConsumed && inBounds) {
                                    releasedNormally = true
                                    change.consume()
                                }
                                break
                            }
                            change.consume()
                        }
                    } finally {
                        pressed = false
                        if (releasedNormally) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnChange(!currentChecked)
                        }
                    }
                }
            }
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .offset(x = effectiveOffset)
                .size(width = thumbWidth, height = 24.dp)
                .shadow(
                    elevation = if (palette.isDark) 2.dp else 3.dp,
                    shape = SereneShapes.Capsule,
                    ambientColor = Color.Black.copy(alpha = if (palette.isDark) 0.35f else 0.18f),
                    spotColor = Color.Black.copy(alpha = if (palette.isDark) 0.35f else 0.18f),
                )
                .sereneGlass(
                    shape = SereneShapes.Capsule,
                    fillColor = Color.White,
                    rimTop = Color.White,
                    rimBottom = GlassSwitchThumbRimBottom,
                    rimWidth = 0.5.dp,
                    specularTopAlpha = 0.16f,
                ),
        )
    }
}

/**
 * Circular Liquid Glass checkbox with smooth PathMeasure checkmark draw animation.
 */
@Composable
fun SereneGlassCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val reducedMotion = rememberPrefersReducedMotion()
    val fill by animateColorAsState(
        targetValue = if (checked) palette.accent else Color.Transparent,
        animationSpec = SereneMotion.ColorTween,
        label = "CheckFill",
    )
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else spring(dampingRatio = 0.82f, stiffness = 460f),
        label = "CheckDraw",
    )
    val scale by animateFloatAsState(
        targetValue = if (checked && !reducedMotion) 1.05f else 1f,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.snap() else SereneMotion.SpatialFast,
        label = "CheckScale",
    )

    val checkPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Box(
        modifier = modifier
            .size(24.dp)
            .semantics {
                role = Role.Checkbox
                toggleableState = ToggleableState(checked)
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = fill,
                rimTop = if (checked) palette.specularLine else palette.textSecondary.copy(alpha = 0.45f),
                rimBottom = if (checked) palette.accent else palette.textSecondary.copy(alpha = 0.35f),
                rimWidth = 1.2.dp,
                specularTopAlpha = if (checked) 0.12f else 0f,
            )
            .sereneFocusable(shape = SereneShapes.Capsule)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0.01f) {
            Canvas(modifier = Modifier.size(13.dp)) {
                checkPath.reset()
                checkPath.moveTo(size.width * 0.16f, size.height * 0.52f)
                checkPath.lineTo(size.width * 0.41f, size.height * 0.78f)
                checkPath.lineTo(size.width * 0.85f, size.height * 0.24f)
                pathMeasure.setPath(checkPath, false)
                segmentPath.reset()
                pathMeasure.getSegment(0f, pathMeasure.length * progress, segmentPath, true)
                drawPath(
                    path = segmentPath,
                    color = Color.White,
                    style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }
    }
}

/**
 * Apple-style pill primary action button with grow-on-press and elastic drag stretch.
 */
@Composable
fun SereneGlassPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalSerenePalette.current.accent,
    contentColor: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(SereneTokens.IconButtonSize)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics { role = Role.Button }
            .sereneTactileCapsule(
                enabled = enabled,
                shape = SereneShapes.Capsule,
                pressScale = 1.12f,
                maxDragDp = 8f,
                glowColor = Color.White,
                glowAlpha = 0.25f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = containerColor,
                rimTop = GlassPrimaryRimTop,
                rimBottom = GlassPillRimBottomLight,
                rimWidth = 0.65.dp,
                specularTopAlpha = 0.12f,
            )
            .sereneFocusable(shape = SereneShapes.Capsule, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Crisp matte pill chip with clear contrast inside cards, lists, AND expanded dialog panels.
 */
@Composable
fun SereneGlassPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accentColor: Color = LocalSerenePalette.current.accent,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.22f) else palette.surfaceRow,
        animationSpec = SereneMotion.ColorTween,
        label = "ChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) accentColor else palette.textPrimary.copy(alpha = 0.85f),
        animationSpec = SereneMotion.ColorTween,
        label = "ChipFg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.60f) else palette.rimTop,
        animationSpec = SereneMotion.ColorTween,
        label = "ChipBorder",
    )
    Row(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .semantics { role = Role.Button }
            .sereneTactileCapsule(
                enabled = enabled,
                shape = SereneShapes.Capsule,
                pressScale = 1.06f,
                glowColor = accentColor,
                glowAlpha = 0.18f,
            )
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                borderColor = border,
                borderWidth = 0.75.dp,
            )
            .sereneFocusable(shape = SereneShapes.Capsule, enabled = enabled)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SereneFadingText(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            fadeWidth = 14.dp,
        )
    }
}
