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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Draggable Liquid Glass segmented control.
 * Supports both tapping AND sliding the finger across segments with real-time elastic droplet stretch.
 */
@Composable
fun <T> SereneLiquidSegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 46.dp,
) {
    val palette = LocalSerenePalette.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    if (items.isEmpty()) return
    val selectedIndex = items.indexOfFirst { it.first == selected }.coerceAtLeast(0)

    var isDragging by remember { mutableStateOf(false) }
    var dragIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }
    val animFraction = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, isDragging) {
        if (!isDragging) {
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
        targetValue = if (isDragging) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "SegmentScale",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = palette.surfaceSubtle,
                rimTop = palette.rimTop.copy(alpha = 0.55f),
                rimBottom = palette.rimBottom,
                specularTopAlpha = 0.08f,
            )
            .padding(4.dp),
    ) {
        val count = items.size
        val slotWidthPx = with(density) { maxWidth.toPx() / count }
        val slotWidthDp = maxWidth / count

        val gestureModifier = Modifier
            .fillMaxSize()
            .pointerInput(items) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDragging = true
                    val initial = (down.position.x / slotWidthPx).coerceIn(0f, (count - 1).toFloat())
                    dragFraction = initial
                    val idx0 = initial.roundToInt().coerceIn(0, count - 1)
                    dragIndex = idx0
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val f = ((change.position.x / slotWidthPx) - 0.5f)
                                .coerceIn(0f, (count - 1).toFloat())
                            dragFraction = f
                            val nextIdx = f.roundToInt().coerceIn(0, count - 1)
                            if (nextIdx != dragIndex) {
                                dragIndex = nextIdx
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            change.consume()
                        }
                    } finally {
                        val finalIdx = dragIndex.coerceIn(0, count - 1)
                        isDragging = false
                        scope.launch {
                            animFraction.snapTo(dragFraction)
                            animFraction.animateTo(
                                targetValue = finalIdx.toFloat(),
                                animationSpec = spring(dampingRatio = 0.66f, stiffness = 380f),
                            )
                        }
                        if (items[finalIdx].first != selected) {
                            onSelect(items[finalIdx].first)
                        }
                    }
                }
            }

        Box(modifier = gestureModifier) {
            Box(
                modifier = Modifier
                    .offset { IntOffset((visualFraction * slotWidthPx).roundToInt(), 0) }
                    .width(slotWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = pressScale + velocityStretch * 0.42f
                        scaleY = pressScale - velocityStretch * 0.14f
                    }
                    .sereneGlass(
                        shape = SereneShapes.Capsule,
                        fillColor = if (palette.isDark) Color(0x3DFFFFFF) else Color(0xFFFFFFFF),
                        rimTop = palette.specularLine,
                        rimBottom = palette.rimBottom,
                        specularTopAlpha = 0.20f,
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
                        targetValue = if (isActive) 1.04f else 0.98f,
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
            .pointerInput(checked) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                        }
                    } finally {
                        pressed = false
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCheckedChange(!checked)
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
                    rimBottom = Color(0x28000000),
                    rimWidth = 0.5.dp,
                    specularTopAlpha = 0.25f,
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
                rimTop = if (checked) palette.specularLine else palette.rimTop,
                rimBottom = if (checked) palette.accent else palette.rimBottom,
                rimWidth = 1.1.dp,
                specularTopAlpha = if (checked) 0.16f else 0f,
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
 * Apple-style pill primary action button with top specular highlight, grow-on-press,
 * moving light glow, and elastic drag stretch.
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
            .height(44.dp)
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.09f,
                maxDragDp = 8f,
                glowColor = Color.White,
                glowAlpha = 0.30f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = containerColor,
                rimTop = Color(0x88D7F0FF),
                rimBottom = Color(0x20000000),
                rimWidth = 0.7.dp,
                specularTopAlpha = 0.22f,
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
        targetValue = if (selected) accentColor.copy(alpha = 0.22f) else palette.surfaceSubtle,
        animationSpec = tween(180),
        label = "ChipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) accentColor else palette.textSecondary,
        animationSpec = tween(180),
        label = "ChipFg",
    )
    Row(
        modifier = modifier
            .sereneTactileCapsule(
                shape = SereneShapes.Capsule,
                pressScale = 1.08f,
                glowColor = accentColor,
                glowAlpha = 0.24f,
            )
            .sereneGlass(
                shape = SereneShapes.Capsule,
                fillColor = bg,
                rimTop = if (selected) accentColor.copy(alpha = 0.65f) else palette.rimTop.copy(alpha = 0.55f),
                rimBottom = palette.rimBottom,
                specularTopAlpha = if (selected) 0.16f else 0.08f,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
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
