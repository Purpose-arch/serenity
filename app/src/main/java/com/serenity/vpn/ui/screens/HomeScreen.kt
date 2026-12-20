package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.serenity.vpn.R
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.CountryFlagBadge
import com.serenity.vpn.ui.components.LiveTrafficSparkline
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneMacOsVpnToggle
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.SmoothRollingText
import com.serenity.vpn.ui.components.localizedCountryName
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.components.sereneTactileCapsule
import com.serenity.vpn.ui.components.stripFlagEmojis
import com.serenity.vpn.ui.icons.SereneIcons
import java.util.Locale
import kotlinx.coroutines.delay

private val TRAILING_LATENCY_REGEX = Regex("""\s*[·•]\s*\d+\s*ms\s*$""", RegexOption.IGNORE_CASE)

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
    modifier: Modifier = Modifier,
    onCardClick: () -> Unit = {},
    selectionMode: SelectionMode = SelectionMode.AUTO_URLTEST,
    pinnedGroupName: String? = null,
    activeProtocol: String? = null,
    showSpeedGraph: Boolean = false,
    hasSubscriptions: Boolean = true,
    isActiveTab: Boolean = true,
) {
    val palette = LocalSerenePalette.current
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING

    // Coalesce rapid auto-select country switches so Home never flickers during ping sweeps
    var stableCountryCode by remember { mutableStateOf(activeCountryCode) }
    LaunchedEffect(activeCountryCode) {
        if (activeCountryCode != stableCountryCode) {
            delay(180L)
            stableCountryCode = activeCountryCode
        }
    }

    val cleanedActiveLabel = remember(activeLabel) {
        stripFlagEmojis(activeLabel)
            .replace(TRAILING_LATENCY_REGEX, "")
            .trim()
            .lowercase()
    }
    val displayCountryName = localizedCountryName(stableCountryCode)
        ?: cleanedActiveLabel.ifBlank { activeLabel.lowercase() }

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
        label = "HomeAccentColor",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = SereneTokens.ScreenPaddingH, vertical = SereneTokens.ScreenPaddingTop),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.HeaderTitleInset),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.app_name).lowercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.textPrimary,
            )
        }

        Spacer(modifier = Modifier.weight(0.95f))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
        ) {
            SereneMacOsVpnToggle(
                vpnState = vpnState,
                accentColor = accentColor,
                statusText = statusText,
                isActiveTab = isActiveTab,
                onToggleConnection = onToggleConnection,
            )

            // Only show error/status banners when present (connected/disconnected label removed by request)
            if (!statusBanner.isNullOrBlank()) {
                SereneFadingText(
                    text = statusBanner.lowercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (vpnState == VpnState.ERROR) palette.warning else palette.textSecondary,
                    maxLines = 2,
                )
            }
        }

        Spacer(modifier = Modifier.weight(1.05f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = SereneTokens.BottomBarHeight + SereneTokens.BottomBarMarginV * 2 + SereneTokens.Space4)
                .semantics(mergeDescendants = true) {}
                .sereneTactileCapsule(
                    shape = SereneShapes.Outer,
                    pressScale = 1.02f,
                    maxDragDp = 4f,
                    glowColor = accentColor,
                    glowAlpha = 0.14f,
                )
                .sereneRowSurface(
                    shape = SereneShapes.Outer,
                    fillColor = palette.surfaceRow,
                    borderColor = if (isConnected) accentColor.copy(alpha = 0.34f) else palette.rimTop,
                )
                .sereneClickable(onClick = onCardClick)
                .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                .padding(SereneTokens.CardPadding),
            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space12),
        ) {
            // Top row: flag + country name on left, uptime + ping badge on right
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
                            cornerRadius = SereneTokens.concentric(
                                outer = SereneShapes.OuterRadius,
                                padding = SereneTokens.CardPadding,
                                minRadius = 6.dp,
                            ),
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isConnected && connectedSinceMs != null) {
                        Box(
                            modifier = Modifier
                                .background(palette.surfaceSubtle, SereneShapes.Capsule)
                                .padding(horizontal = SereneTokens.BadgePaddingH, vertical = SereneTokens.BadgePaddingV),
                        ) {
                            UptimeText(
                                connectedSinceMs = connectedSinceMs,
                                isActiveTab = isActiveTab,
                                color = palette.textSecondary,
                            )
                        }
                    }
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
                }
            }

            // Subtitle row: protocol capsule + mode + GB summary + chevron
            val modeTag = buildString {
                val baseMode = stringResource(
                    if (selectionMode == SelectionMode.MANUAL) R.string.mode_manual else R.string.mode_auto,
                ).lowercase()
                if (!pinnedGroupName.isNullOrBlank()) {
                    append(pinnedGroupName.lowercase())
                    append(" · ")
                }
                append(baseMode)
            }
            val cardSubtitle = when {
                !hasSubscriptions -> stringResource(R.string.home_add_sub_hint)
                trafficSummary != null -> "$modeTag · $trafficSummary"
                else -> modeTag
            }.lowercase()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!activeProtocol.isNullOrBlank() && hasSubscriptions) {
                        Box(
                            modifier = Modifier
                                .background(palette.surfaceSubtle, SereneShapes.Capsule)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = activeProtocol.lowercase(),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                    SmoothRollingText(
                        text = cardSubtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (!hasSubscriptions) palette.accent else palette.textSecondary,
                        coalesceMs = 60L,
                        modifier = Modifier.weight(1f),
                    )
                }
                Icon(
                    imageVector = SereneIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (!hasSubscriptions) palette.accent else palette.textSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(SereneTokens.IconInline),
                )
            }

            // Traffic GB bar placed cleanly above the speed graph (never hugging the bottom edge)
            if (trafficFraction != null) {
                val animatedFraction by animateFloatAsState(
                    targetValue = trafficFraction.coerceIn(0.02f, 1f),
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 260f),
                    label = "TrafficBarFill",
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (isConnected && showSpeedGraph) 0.dp else 4.dp)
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

            if (isConnected && showSpeedGraph) {
                LiveTrafficSparkline(
                    isActiveTab = isActiveTab,
                    accentColor = accentColor,
                    textColor = palette.textSecondary,
                    surfaceColor = palette.surfaceSubtle,
                    height = 54.dp,
                )
            }
        }
    }
}

@Composable
private fun UptimeText(
    connectedSinceMs: Long,
    isActiveTab: Boolean,
    color: Color,
) {
    val anchorElapsedMs = remember(connectedSinceMs) {
        android.os.SystemClock.elapsedRealtime()
    }
    val initialOffsetMs = remember(connectedSinceMs) {
        (System.currentTimeMillis() - connectedSinceMs).coerceAtLeast(0L)
    }
    var elapsedMs by remember(connectedSinceMs) { mutableLongStateOf(initialOffsetMs) }
    LaunchedEffect(connectedSinceMs, isActiveTab) {
        if (!isActiveTab) return@LaunchedEffect
        while (true) {
            elapsedMs = initialOffsetMs + (android.os.SystemClock.elapsedRealtime() - anchorElapsedMs).coerceAtLeast(0L)
            delay(1000L)
        }
    }
    SmoothOdometerText(
        text = formatDuration(elapsedMs),
        style = MaterialTheme.typography.labelMedium,
        color = color,
    )
}

private fun formatDuration(millis: Long): String {
    val totalSec = millis / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) {
        String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", m, s)
    }
}

fun formatBytesCompact(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.ROOT, "%.1f gb", gb)
    } else {
        val mb = bytes / (1024.0 * 1024.0)
        String.format(Locale.ROOT, "%.0f mb", mb)
    }
}
