package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.CountryFlagBadge
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.stripFlagEmojis
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.localizedCountryName
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneStaggerEnter
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    vpnState: VpnState,
    activeCountryCode: String?,
    activeLatencyMs: Int?,
    activeLabel: String,
    trafficSummary: String?,
    trafficFraction: Float?,
    statusBanner: String?,
    connectedSinceMs: Long?,
    onToggleConnection: () -> Unit,
    onCardClick: () -> Unit = {},
    hasSubscriptions: Boolean = true,
    modifier: Modifier = Modifier,
    isActiveTab: Boolean = true,
) {
    val palette = LocalSerenePalette.current
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING
    val isBusyState = isConnecting || vpnState == VpnState.DISCONNECTING

    // Coalesce rapid auto-select country switches so Home never flickers during ping sweeps
    var stableCountryCode by remember { mutableStateOf(activeCountryCode) }
    LaunchedEffect(activeCountryCode) {
        if (activeCountryCode != stableCountryCode) {
            delay(180L)
            stableCountryCode = activeCountryCode
        }
    }

    val displayCountryName = localizedCountryName(stableCountryCode) ?: stripFlagEmojis(activeLabel).lowercase().ifBlank { activeLabel.lowercase() }

    val statusText = when (vpnState) {
        VpnState.CONNECTED -> stringResource(R.string.status_connected)
        VpnState.CONNECTING -> stringResource(R.string.status_connecting)
        VpnState.DISCONNECTING -> stringResource(R.string.status_disconnecting)
        VpnState.ERROR -> stringResource(R.string.status_error)
        VpnState.DISCONNECTED -> stringResource(R.string.status_disconnected)
    }.lowercase()

    val accentColor by animateColorAsState(
        targetValue = when {
            isConnected -> palette.connected
            isConnecting -> palette.accent
            vpnState == VpnState.ERROR -> palette.warning
            else -> palette.accent
        },
        animationSpec = tween(380, easing = SereneMotion.ButterEase),
        label = "OrbAccent",
    )

    val orbIdleScale by animateFloatAsState(
        targetValue = when {
            isConnected -> 1.035f
            isBusyState -> 0.985f
            else -> 1f
        },
        animationSpec = SereneMotion.ElasticSpring,
        label = "OrbIdleScale",
    )

    val powerIconScale by animateFloatAsState(
        targetValue = when {
            isConnected -> 1.08f
            isBusyState -> 0.92f
            else -> 1f
        },
        animationSpec = SereneMotion.ElasticSpring,
        label = "PowerIconScale",
    )

    val powerIconTilt by animateFloatAsState(
        targetValue = if (isConnected) 0f else if (isConnecting) 12f else 0f,
        animationSpec = SereneMotion.ElasticSpring,
        label = "PowerIconTilt",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = SereneTokens.ScreenPaddingH, vertical = SereneTokens.ScreenPaddingTop),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.HeaderTitleInset)
                .sereneStaggerEnter(0, active = isActiveTab, offsetYPx = 14f),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space20),
            modifier = Modifier.sereneStaggerEnter(1, active = isActiveTab, offsetYPx = 24f),
        ) {
            Box(
                modifier = Modifier.size(SereneTokens.OrbStageSize),
                contentAlignment = Alignment.Center,
            ) {
                if (isActiveTab && (isConnected || isConnecting)) {
                    OrbPulseRings(
                        accentColor = accentColor,
                        isConnecting = isConnecting,
                    )
                }

                val glowAlpha by animateFloatAsState(
                    targetValue = if (isConnected) 0.34f else if (isConnecting) 0.26f else 0.10f,
                    animationSpec = tween(460, easing = SereneMotion.ButterEase),
                    label = "OrbGlowAlpha",
                )
                val breathTransition = rememberInfiniteTransition(label = "OrbBreath")
                val breathScale by breathTransition.animateFloat(
                    initialValue = 0.94f,
                    targetValue = 1.07f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(if (isConnected) 2600 else 3800, easing = SereneMotion.ButterEase),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "OrbBreathScale",
                )
                Box(
                    modifier = Modifier
                        .size(SereneTokens.OrbGlowSize)
                        .graphicsLayer {
                            val s = if (isActiveTab) breathScale else 1f
                            scaleX = s
                            scaleY = s
                        }
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = glowAlpha),
                                    accentColor.copy(alpha = glowAlpha * 0.25f),
                                    Color.Transparent,
                                ),
                            ),
                            SereneShapes.Capsule,
                        ),
                )

                val interaction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(SereneTokens.OrbButtonSize)
                        .graphicsLayer {
                            scaleX = orbIdleScale
                            scaleY = orbIdleScale
                        }
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.095f,
                            maxDragDp = 10f,
                            glowColor = accentColor,
                            glowAlpha = 0.36f,
                        )
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = if (isConnected) {
                                accentColor.copy(alpha = if (palette.isDark) 0.24f else 0.16f)
                            } else {
                                palette.surfaceGlass
                            },
                            rimTop = if (isConnected || isConnecting) accentColor.copy(alpha = 0.82f) else palette.specularLine,
                            rimBottom = if (isConnected) accentColor.copy(alpha = 0.24f) else palette.rimBottom,
                            rimWidth = 1.15.dp,
                            specularTopAlpha = 0.22f,
                            drawTopHairline = true,
                        )
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onToggleConnection,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = SereneIcons.Power,
                        contentDescription = statusText,
                        tint = if (isConnected || isConnecting) accentColor else palette.textPrimary,
                        modifier = Modifier
                            .size(SereneTokens.OrbIconSize)
                            .graphicsLayer {
                                scaleX = powerIconScale
                                scaleY = powerIconScale
                                rotationZ = powerIconTilt
                            },
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4 + 2.dp),
                modifier = Modifier.animateContentSize(animationSpec = SereneMotion.ResizeSpring),
            ) {
                AnimatedContent(
                    targetState = statusText,
                    transitionSpec = {
                        (fadeIn(tween(240, easing = SereneMotion.ButterEase)) +
                            slideInVertically(tween(260, easing = SereneMotion.ButterEase)) { it / 3 } +
                            scaleIn(spring(dampingRatio = 0.82f, stiffness = 420f), initialScale = 0.94f)) togetherWith
                            (fadeOut(tween(150, easing = SereneMotion.ButterEase)) +
                                slideOutVertically(tween(180, easing = SereneMotion.ButterEase)) { -it / 3 } +
                                scaleOut(tween(150), targetScale = 0.96f))
                    },
                    label = "StatusTextAnim",
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.displaySmall,
                        color = if (isConnected || isConnecting || vpnState == VpnState.ERROR) {
                            accentColor
                        } else {
                            palette.textPrimary
                        },
                    )
                }

                AnimatedContent(
                    targetState = when {
                        isConnected && connectedSinceMs != null && isActiveTab -> "uptime"
                        !statusBanner.isNullOrBlank() -> "banner:$statusBanner"
                        else -> "empty"
                    },
                    transitionSpec = {
                        fadeIn(tween(220, easing = SereneMotion.ButterEase)) togetherWith
                            fadeOut(tween(140))
                    },
                    label = "SubStatusAnim",
                ) { stateKey ->
                    when {
                        stateKey == "uptime" && connectedSinceMs != null -> UptimeText(
                            connectedSinceMs = connectedSinceMs,
                            color = palette.textSecondary,
                        )
                        stateKey.startsWith("banner:") && !statusBanner.isNullOrBlank() -> SereneFadingText(
                            text = statusBanner.lowercase(),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (vpnState == VpnState.ERROR) palette.warning else palette.textSecondary,
                            maxLines = 2,
                        )
                        else -> Box(modifier = Modifier.height(18.dp))
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = SereneTokens.BottomBarClearance)
                .sereneStaggerEnter(2, active = isActiveTab, offsetYPx = 28f)
                .sereneTactileCapsule(
                    shape = SereneShapes.Outer,
                    pressScale = 1.022f,
                    maxDragDp = 4f,
                    glowColor = accentColor,
                    glowAlpha = 0.14f,
                )
                .sereneRowSurface(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceRow,
                    borderColor = if (isConnected) accentColor.copy(alpha = 0.34f) else palette.rimTop,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCardClick,
                )
                .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                .padding(SereneTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = SereneTokens.Space8),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = stableCountryCode,
                        transitionSpec = {
                            (fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                                scaleIn(spring(dampingRatio = 0.78f, stiffness = 420f), initialScale = 0.78f)) togetherWith
                                (fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.82f)) using
                                SizeTransform(clip = false)
                        },
                        label = "HomeFlagAnim",
                    ) { code ->
                        CountryFlagBadge(
                            countryCode = code,
                            height = 20.dp,
                            cornerRadius = 5.dp,
                        )
                    }
                    SmoothRollingText(
                        text = displayCountryName,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        coalesceMs = 60L,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (activeLatencyMs != null && activeLatencyMs > 0 && activeLatencyMs != NodeLatencyTester.TIMEOUT_MS) {
                        val msColor by animateColorAsState(
                            targetValue = when {
                                activeLatencyMs < 130 -> palette.connected
                                activeLatencyMs < 280 -> palette.warning
                                else -> palette.danger
                            },
                            animationSpec = SereneMotion.ColorTween,
                            label = "HomeLatencyColor",
                        )
                        Box(
                            modifier = Modifier
                                .background(msColor.copy(alpha = 0.12f), SereneShapes.Capsule)
                                .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                        ) {
                            SmoothOdometerText(
                                text = stringResource(R.string.servers_ms, activeLatencyMs).lowercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = msColor,
                                coalesceMs = 80L,
                            )
                        }
                    }
                    if (isConnected && isActiveTab) {
                        LiveStatusDot(color = palette.connected)
                    }
                    Icon(
                        imageVector = SereneIcons.Shield,
                        contentDescription = null,
                        tint = if (isConnected) palette.connected else palette.textSecondary,
                        modifier = Modifier.size(SereneTokens.IconRow),
                    )
                }
            }
            val cardSubtitle = when {
                !hasSubscriptions -> stringResource(R.string.home_add_sub_hint)
                trafficSummary != null -> trafficSummary
                else -> stringResource(R.string.status_ready)
            }.lowercase()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SmoothRollingText(
                    text = cardSubtitle,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (!hasSubscriptions) palette.accent else palette.textSecondary,
                    coalesceMs = 60L,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = SereneIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (!hasSubscriptions) palette.accent else palette.textSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(SereneTokens.IconInline),
                )
            }
            if (trafficFraction != null) {
                val animatedFraction by animateFloatAsState(
                    targetValue = trafficFraction.coerceIn(0.02f, 1f),
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
                    label = "TrafficBarFill",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(SereneTokens.ProgressBarHeight)
                        .clip(SereneShapes.Capsule)
                        .background(palette.surfaceSubtle),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedFraction)
                            .fillMaxHeight()
                            .background(accentColor, SereneShapes.Capsule),
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveStatusDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "LiveDot")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1300, easing = SereneMotion.ButterEase),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "LiveDotAlpha",
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .graphicsLayer {
                alpha = pulse
                val s = 0.88f + 0.16f * pulse
                scaleX = s
                scaleY = s
            }
            .background(color, SereneShapes.Capsule),
    )
}

@Composable
private fun OrbPulseRings(
    accentColor: Color,
    isConnecting: Boolean,
) {
    val pulseTransition = rememberInfiniteTransition(label = "OrbPulse")
    val ring1 by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 1400 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Ring1",
    )
    val ring2 by pulseTransition.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 1400 else 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "Ring2",
    )
    val orbitAngle by pulseTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 1250 else 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "OrbitAngle",
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val baseR = size.minDimension * 0.36f
        val maxExpand = size.minDimension * 0.15f
        listOf(ring1, ring2 % 1f).forEach { p ->
            val r = baseR + p * maxExpand
            val alpha = (1f - p) * if (isConnecting) 0.40f else 0.24f
            drawCircle(
                color = accentColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                radius = r,
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }

        val arcRadius = baseR * 0.96f
        val topLeft = Offset(center.x - arcRadius, center.y - arcRadius)
        val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
        drawArc(
            brush = Brush.sweepGradient(
                0f to Color.Transparent,
                0.6f to accentColor.copy(alpha = if (isConnecting) 0.85f else 0.32f),
                1f to Color.Transparent,
                center = center,
            ),
            startAngle = orbitAngle,
            sweepAngle = if (isConnecting) 140f else 90f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun UptimeText(
    connectedSinceMs: Long,
    color: Color,
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectedSinceMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    SmoothOdometerText(
        text = formatDuration((nowMs - connectedSinceMs).coerceAtLeast(0L)),
        style = MaterialTheme.typography.labelLarge,
        color = color,
    )
}

private fun formatDuration(millis: Long): String {
    val totalSec = millis / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

fun formatBytesCompact(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.1f gb", gb)
    } else {
        val mb = bytes / (1024.0 * 1024.0)
        String.format(Locale.US, "%.0f mb", mb)
    }
}
