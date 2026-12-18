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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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

/**
 * Draggable Liquid Glass segmented control.
 * Uses [rememberUpdatedState] so tapping/dragging back to the first option (e.g. "auto")
 * always resolves the live [selected] value and never gets stuck on a stale closure.
 */
@Composable
fun <T> SereneLiquidSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = SereneTokens.SegmentedHeight,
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

    var isDragging by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    val animFraction = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
            dragIndex = selectedIndex
            animFraction.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.66f, stiffness = 380f),
            )
        }
    }

    val visualFraction = if (isDragging) dragFraction else animFraction.value
    val activeIdx = if (isDragging) dragIndex else selectedIndex
    val velocityStretch = abs(visualFraction - selectedIndex.toFloat()).coerceIn(0f, 0.35f)
    val pressScale by animateFloatAsState(
        targetValue = if (isDragging) 1.05f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "SegmentScale",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .sereneRowSurface(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceSubtle,
                borderColor = palette.rimTop.copy(alpha = 0.45f),
                borderWidth = 0.6.dp,
            )
            .padding(4.dp),
    ) {
        val count = items.size
        val slotWidthPx = with(density) { (maxWidth.toPx() / count).coerceAtLeast(1f) }
        val dragSlopPx = with(density) { 6.dp.toPx() }
        val slotWidthDp = maxWidth / count

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(count, slotWidthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        var moved = false
                        var releasedNormally = false
                        val initIdx = (down.position.x / slotWidthPx).toInt().coerceIn(0, count - 1)
                        dragIndex = initIdx
                        dragFraction = animFraction.value
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                }
                                if (moved) {
                                    val f = ((change.position.x / slotWidthPx) - 0.5f)
                                        .coerceIn(0f, (count - 1).toFloat())
                                    dragFraction = f
                                    val nextIdx = (change.position.x / slotWidthPx).toInt().coerceIn(0, count - 1)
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
                            isDragging = false
                            if (releasedNormally) {
                                scope.launch {
                                    if (wasDragging) {
                                        animFraction.snapTo(releaseFrac)
                                    }
                                    animFraction.animateTo(
                                        targetValue = finalIdx.toFloat(),
                                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 390f),
                                    )
                                }
                                val liveItems = currentItems
                                if (finalIdx < liveItems.size) {
                                    val chosen = liveItems[finalIdx].first
                                    if (chosen != currentSelected) {
                                        currentOnSelect(chosen)
                                    }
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
                        scaleX = pressScale + velocityStretch * 0.40f
                        scaleY = pressScale - velocityStretch * 0.12f
                    }
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = if (palette.isDark) Color(0x36FFFFFF) else Color(0xFFFFFFFF),
                        rimTop = if (palette.isDark) Color(0x38FFFFFF) else Color(0x18000000),
                        rimBottom = if (palette.isDark) Color(0x10FFFFFF) else Color(0x10000000),
                        rimWidth = 0.7.dp,
                        specularTopAlpha = if (palette.isDark) 0.10f else 0.04f,
                    ),
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, (_, label) ->
                    val isActive = index == activeIdx
                    val textColor by animateColorAsState(
                        targetValue = if (isActive) palette.textPrimary else palette.textSecondary,
                        animationSpec = tween(160),
                        label = "SegmentText",
                    )
                    val textScale by animateFloatAsState(
                        targetValue = if (isActive) 1.03f else 0.98f,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                        label = "SegmentTextScale",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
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

    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.accent else palette.surfaceSubtle,
        animationSpec = tween(220),
        label = "SwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 440f),
        label = "SwitchThumbOffset",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (pressed) 29.dp else 24.dp,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
        label = "SwitchThumbWidth",
    )
    val effectiveOffset = if (pressed && checked) thumbOffset - 5.dp else thumbOffset

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 30.dp)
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
                                releasedNormally = true
                                break
                            }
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
                .sereneGlass(
                    shape = SereneShapes.Capsule,
                    fillColor = Color.White,
                    rimTop = Color.White,
                    rimBottom = Color(0x22000000),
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
    val fill by animateColorAsState(
        targetValue = if (checked) palette.accent else Color.Transparent,
        animationSpec = tween(180),
        label = "CheckFill",
    )
    val progress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "CheckDraw",
    )
    val scale by animateFloatAsState(
        targetValue = if (checked) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 440f),
        label = "CheckScale",
    )

    Box(
        modifier = modifier
            .size(24.dp)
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
                drawTopHairline = false,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (progress > 0.01f) {
            Canvas(modifier = Modifier.size(13.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.16f, size.height * 0.52f)
                    lineTo(size.width * 0.41f, size.height * 0.78f)
                    lineTo(size.width * 0.85f, size.height * 0.24f)
                }
                val pm = PathMeasure()
                pm.setPath(path, false)
                val out = Path()
                pm.getSegment(0f, pm.length * progress, out, true)
                drawPath(
                    path = out,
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
    containerColor: Color = LocalSerenePalette.current.accent,
    contentColor: Color = Color.White,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(SereneTokens.IconButtonSize)
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.07f,
                maxDragDp = 7f,
                glowColor = Color.White,
                glowAlpha = 0.24f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = containerColor,
                rimTop = Color(0x66FFFFFF),
                rimBottom = Color(0x18000000),
                rimWidth = 0.7.dp,
                specularTopAlpha = 0.16f,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp),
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
    accentColor: Color = LocalSerenePalette.current.accent,
) {
    val palette = LocalSerenePalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.22f) else palette.surfaceRow,
        animationSpec = tween(160),
        label = "ChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) accentColor else palette.textPrimary.copy(alpha = 0.85f),
        animationSpec = tween(160),
        label = "ChipFg",
    )
    val border by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.60f) else palette.rimTop,
        animationSpec = tween(160),
        label = "ChipBorder",
    )
    Row(
        modifier = modifier
            .sereneTactileCapsule(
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
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
