package com.serenity.vpn.ui.components

import java.util.Locale

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.serenity.vpn.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.lerp
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import kotlinx.coroutines.launch

/**
 * Hero VPN toggle modeled directly after Kyant0/AndroidLiquidGlass `LiquidToggle`
 * (`64:28` track, `40:24` capsule thumb, `2dp` inset, progress-locked `lerp` color,
 * velocity-based liquid squash/stretch, and press-to-glass translucency).
 *
 * Scaled up cleanly for primary hero interaction with embedded "on" / "off" labels:
 * - OFF (`fraction = 0f`): thumb sits left, revealing "off" on the right.
 * - ON (`fraction = 1f`): thumb slides right, revealing "on" on the left as track
 *   color interpolates smoothly in exact lockstep with thumb position.
 */
@Composable
fun SereneMacOsVpnToggle(
    vpnState: VpnState,
    accentColor: Color,
    statusText: String,
    isActiveTab: Boolean,
    onToggleConnection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalSerenePalette.current
    val glassOn = SereneGlassState.enabled
    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val scope = rememberCoroutineScope()

    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING
    val isDisconnecting = vpnState == VpnState.DISCONNECTING
    val isBusy = isConnecting || isDisconnecting
    val isError = vpnState == VpnState.ERROR
    val targetOn = isConnected || isConnecting
    val currentTargetOn by rememberUpdatedState(targetOn)
    val currentOnToggle by rememberUpdatedState(onToggleConnection)

    // Proportions from Kyant0/AndroidLiquidGlass LiquidToggle (track 64x28, thumb 40x24, inset 2dp)
    // Widened slightly so "on" / "off" labels sit symmetrically with generous breathing room.
    val trackWidth = 236.dp
    val trackHeight = 96.dp
    val trackPadding = 7.dp
    val thumbHeight = trackHeight - trackPadding * 2 // 82.dp
    val thumbWidth = 132.dp // ~1.61 ratio (matches LiquidToggle's 40/24 = 1.66)
    val dragWidthDp = trackWidth - thumbWidth - trackPadding * 2 // 90.dp
    val dragWidthPx = with(density) { dragWidthDp.toPx() }
    val paddingPx = with(density) { trackPadding.toPx() }

    val fractionAnim = remember { Animatable(if (targetOn) 1f else 0f) }
    val pressAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val reducedMotion = rememberPrefersReducedMotion()

    // Synchronize toggle position whenever VpnState changes externally
    LaunchedEffect(targetOn, isDragging, reducedMotion) {
        if (!isDragging) {
            val target = if (targetOn) 1f else 0f
            if (reducedMotion) {
                fractionAnim.snapTo(target)
            } else if (fractionAnim.targetValue != target) {
                fractionAnim.animateTo(
                    targetValue = target,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = 300f,
                        visibilityThreshold = 0.001f,
                    ),
                )
            }
        }
    }

    // Track colors derived from Kyant0/AndroidLiquidGlass LiquidToggle
    val offTrackColor = if (!palette.isDark) {
        Color(0xFF787878).copy(alpha = 0.22f)
    } else {
        Color(0xFF787880).copy(alpha = 0.36f)
    }
    val onTrackColor = when {
        isError -> palette.warning
        isConnecting -> accentColor.copy(alpha = 0.88f)
        else -> accentColor
    }

    // Subtle breathing shimmer while connecting/disconnecting instead of a cheap spinning arc
    val busyPulse by if (isBusy && isActiveTab && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "LiquidToggleBusyPulse")
        transition.animateFloat(
            initialValue = 0.84f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 820, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "BusyAlpha",
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        // Soft ambient glow behind track when connected (Liquid Glass only)
        if (glassOn) {
            Box(
                modifier = Modifier
                    .width(trackWidth + 36.dp)
                    .height(trackHeight + 36.dp)
                    .graphicsLayer {
                        val f = fractionAnim.value
                        alpha = f * 0.26f * busyPulse
                    }
                    .background(
                        Brush.radialGradient(
                            colors = listOf(onTrackColor, Color.Transparent),
                        ),
                        CircleShape,
                    ),
            )
        }

        // PulsingBorder sweep strictly while connecting (zero cost at idle or connected)
        SerenePulsingBorderHalo(
            active = isConnecting && isActiveTab,
            accentColor = accentColor,
            strokeWidth = 2.dp,
            cornerRadius = (trackHeight + 8.dp) / 2f,
            modifier = Modifier
                .width(trackWidth + 8.dp)
                .height(trackHeight + 8.dp),
        )

        // Track capsule
        Box(
            modifier = Modifier
                .width(trackWidth)
                .height(trackHeight)
                .sereneFocusable(shape = CircleShape)
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.Spacebar)
                    ) {
                        currentOnToggle()
                        true
                    } else {
                        false
                    }
                }
                .semantics {
                    role = Role.Switch
                    contentDescription = statusText
                }
                .clip(CircleShape)
                .drawBehind {
                    val f = fractionAnim.value.fastCoerceIn(0f, 1f)
                    val base = lerp(offTrackColor, onTrackColor, f)
                    drawRect(base.copy(alpha = base.alpha * (if (isBusy) busyPulse else 1f)))
                }
                .then(
                    if (glassOn) {
                        Modifier.border(
                            width = 1.dp,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (palette.isDark) 0.20f else 0.55f),
                                    Color.Black.copy(alpha = if (palette.isDark) 0.24f else 0.08f),
                                ),
                            ),
                            shape = CircleShape,
                        )
                    } else {
                        Modifier.border(
                            width = 0.8.dp,
                            color = palette.rimTop.copy(alpha = 0.30f),
                            shape = CircleShape,
                        )
                    },
                )
                .pointerInput(isLtr) {
                    detectTapGestures(
                        onPress = {
                            scope.launch {
                                pressAnim.animateTo(
                                    1f,
                                    spring(dampingRatio = 0.72f, stiffness = 460f),
                                )
                            }
                            tryAwaitRelease()
                            scope.launch {
                                pressAnim.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.68f, stiffness = 360f),
                                )
                            }
                        },
                        onTap = { currentOnToggle() },
                    )
                }
                .pointerInput(isLtr, dragWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            isDragging = true
                            scope.launch {
                                pressAnim.animateTo(
                                    1f,
                                    spring(dampingRatio = 0.72f, stiffness = 460f),
                                )
                            }
                        },
                        onDragEnd = {
                            val shouldBeOn = fractionAnim.value >= 0.5f
                            val liveTargetOn = currentTargetOn
                            isDragging = false
                            dragVelocity = 0f
                            scope.launch {
                                pressAnim.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.68f, stiffness = 360f),
                                )
                            }
                            if (shouldBeOn != liveTargetOn) {
                                currentOnToggle()
                            } else {
                                scope.launch {
                                    fractionAnim.animateTo(
                                        targetValue = if (liveTargetOn) 1f else 0f,
                                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 300f),
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            val liveTargetOn = currentTargetOn
                            isDragging = false
                            dragVelocity = 0f
                            scope.launch {
                                pressAnim.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 380f))
                                fractionAnim.animateTo(
                                    targetValue = if (liveTargetOn) 1f else 0f,
                                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 300f),
                                )
                            }
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val delta = (if (isLtr) dragAmount else -dragAmount) / dragWidthPx
                            dragVelocity = dragAmount
                            scope.launch {
                                fractionAnim.snapTo((fractionAnim.value + delta).fastCoerceIn(0f, 1f))
                            }
                        },
                    )
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Subtle upper specular highlight inside track (glass mode only)
            if (glassOn) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.16f),
                                0.45f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.08f),
                            ),
                        ),
                )
            }

            // "on" label embedded on the left, revealed in lockstep with thumb fraction
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(dragWidthDp + trackPadding)
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .graphicsLayer {
                        val f = fractionAnim.value
                        alpha = ((f - 0.18f) / 0.62f).fastCoerceIn(0f, 1f)
                        translationX = lerp(-10f, 0f, f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.toggle_on).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                    ),
                    color = Color.White,
                )
            }

            // "off" label embedded on the right, visible when thumb sits left
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(dragWidthDp + trackPadding)
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp)
                    .graphicsLayer {
                        val f = fractionAnim.value
                        alpha = ((0.82f - f) / 0.62f).fastCoerceIn(0f, 1f)
                        translationX = lerp(0f, 10f, f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.toggle_off).lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                    ),
                    color = if (palette.isDark) {
                        Color.White.copy(alpha = 0.56f)
                    } else {
                        Color(0xFF3C3C43).copy(alpha = 0.60f)
                    },
                )
            }

            // Liquid glass capsule thumb (exact motion & press physics from Kyant0/AndroidLiquidGlass)
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        val f = fractionAnim.value
                        val p = pressAnim.value
                        val baseTx = lerp(paddingPx, paddingPx + dragWidthPx, f)
                        translationX = if (isLtr) baseTx else -baseTx

                        // Subtle swell on press + liquid velocity squash/stretch
                        val pressScale = lerp(1f, if (glassOn) 1.09f else 1.04f, p)
                        val v = (dragVelocity / 40f).fastCoerceIn(-0.18f, 0.18f)
                        scaleX = pressScale / (1f - v * 0.55f)
                        scaleY = pressScale * (1f - v * 0.25f)
                    }
                    .width(thumbWidth)
                    .height(thumbHeight)
                    .shadow(
                        elevation = if (glassOn) 10.dp else 4.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.18f),
                        spotColor = Color.Black.copy(alpha = 0.20f),
                    )
                    .clip(CircleShape)
                    .drawBehind {
                        val p = pressAnim.value
                        val surfaceAlpha = if (glassOn) {
                            lerp(1f, 0.62f, p)
                        } else {
                            1f
                        }
                        val pulse = if (isBusy) lerp(0.90f, 1f, (busyPulse - 0.84f) / 0.16f) else 1f
                        drawRect(Color.White.copy(alpha = surfaceAlpha * pulse))
                    }
                    .then(
                        if (glassOn) {
                            Modifier.border(
                                width = 1.dp,
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.95f),
                                        Color.Black.copy(alpha = 0.08f),
                                    ),
                                ),
                                shape = CircleShape,
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                // Soft inner glass sheen when pressed (mirrors LiquidToggle's ambient highlight)
                if (glassOn) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = lerp(0.28f, 0.72f, pressAnim.value) }
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.85f),
                                    0.5f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.06f),
                                ),
                            ),
                    )
                }
            }
        }
    }
}
