package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.sereneGlass
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    vpnState: VpnState,
    networkKind: NetworkKind,
    activeLabel: String,
    trafficSummary: String?,
    trafficFraction: Float?,
    statusBanner: String?,
    connectedSinceMs: Long?,
    onToggleConnection: () -> Unit,
    modifier: Modifier = Modifier,
    isActiveTab: Boolean = true,
) {
    val palette = LocalSerenePalette.current
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING

    val statusText = when (vpnState) {
        VpnState.CONNECTED -> stringResource(R.string.status_connected)
        VpnState.CONNECTING -> stringResource(R.string.status_connecting)
        VpnState.DISCONNECTING -> stringResource(R.string.status_disconnecting)
        VpnState.ERROR -> stringResource(R.string.status_error)
        VpnState.DISCONNECTED -> stringResource(R.string.status_disconnected)
    }.lowercase()

    val (networkIcon, networkLabel) = when (networkKind) {
        NetworkKind.WIFI -> SereneIcons.Wifi to stringResource(R.string.net_wifi)
        NetworkKind.CELLULAR -> SereneIcons.Cellular to stringResource(R.string.net_lte)
        NetworkKind.CAPTIVE_PORTAL -> SereneIcons.Wifi to stringResource(R.string.net_portal)
        NetworkKind.OTHER -> SereneIcons.Servers to stringResource(R.string.net_other)
    }

    val accentColor by animateColorAsState(
        targetValue = when {
            isConnected -> palette.connected
            isConnecting -> palette.accent
            vpnState == VpnState.ERROR -> palette.warning
            else -> palette.accent
        },
        animationSpec = tween(360),
        label = "OrbAccent",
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
                .padding(horizontal = SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
            Row(
                modifier = Modifier
                    .sereneRowSurface(
                        shape = SereneShapes.Capsule,
                        fillColor = palette.surfaceRow,
                        borderColor = palette.rimTop,
                    )
                    .padding(horizontal = SereneTokens.PillPaddingH, vertical = SereneTokens.PillPaddingV),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space4 + 2.dp),
            ) {
                Icon(
                    imageVector = networkIcon,
                    contentDescription = networkLabel,
                    tint = if (networkKind == NetworkKind.CAPTIVE_PORTAL) palette.warning else palette.accent,
                    modifier = Modifier.size(SereneTokens.IconInline),
                )
                Text(
                    text = networkLabel.lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space20),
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

                val glowAlpha by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = if (isConnected) 0.30f else if (isConnecting) 0.24f else 0.08f,
                    animationSpec = tween(420),
                    label = "OrbGlowAlpha",
                )
                Box(
                    modifier = Modifier
                        .size(SereneTokens.OrbGlowSize)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = glowAlpha),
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
                        .sereneTactileCapsule(
                            shape = SereneShapes.Capsule,
                            pressScale = 1.095f,
                            maxDragDp = 10f,
                            glowColor = accentColor,
                            glowAlpha = 0.34f,
                        )
                        .sereneGlass(
                            shape = SereneShapes.Capsule,
                            fillColor = if (isConnected) {
                                accentColor.copy(alpha = if (palette.isDark) 0.24f else 0.16f)
                            } else {
                                palette.surfaceGlass
                            },
                            rimTop = if (isConnected || isConnecting) accentColor.copy(alpha = 0.78f) else palette.specularLine,
                            rimBottom = if (isConnected) accentColor.copy(alpha = 0.22f) else palette.rimBottom,
                            rimWidth = 1.15.dp,
                            specularTopAlpha = 0.20f,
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
                        modifier = Modifier.size(SereneTokens.OrbIconSize),
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SereneTokens.Space4 + 2.dp),
            ) {
                AnimatedContent(
                    targetState = statusText,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInVertically { it / 4 }) togetherWith
                            (fadeOut(tween(140)) + slideOutVertically { -it / 4 })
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

                if (isConnected && connectedSinceMs != null && isActiveTab) {
                    UptimeText(
                        connectedSinceMs = connectedSinceMs,
                        color = palette.textSecondary,
                    )
                } else if (!statusBanner.isNullOrBlank()) {
                    Text(
                        text = statusBanner.lowercase(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (vpnState == VpnState.ERROR) palette.warning else palette.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = SereneTokens.BottomBarClearance)
                .sereneRowSurface(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceRow,
                    borderColor = palette.rimTop,
                )
                .padding(SereneTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = activeLabel.lowercase(),
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = SereneTokens.Space8),
                )
                Icon(
                    imageVector = SereneIcons.Shield,
                    contentDescription = null,
                    tint = if (isConnected) palette.connected else palette.textSecondary,
                    modifier = Modifier.size(SereneTokens.IconRow),
                )
            }
            Text(
                text = (trafficSummary ?: stringResource(R.string.status_ready)).lowercase(),
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textSecondary,
            )
            if (trafficFraction != null) {
                val animatedFraction by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = trafficFraction.coerceIn(0.02f, 1f),
                    animationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = 0.85f,
                        stiffness = 260f,
                    ),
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
    Canvas(modifier = Modifier.fillMaxSize()) {
        val baseR = size.minDimension * 0.36f
        val maxExpand = size.minDimension * 0.15f
        listOf(ring1, ring2 % 1f).forEach { p ->
            val r = baseR + p * maxExpand
            val alpha = (1f - p) * if (isConnecting) 0.38f else 0.24f
            drawCircle(
                color = accentColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                radius = r,
                style = Stroke(width = 1.6.dp.toPx()),
            )
        }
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
    Text(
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
