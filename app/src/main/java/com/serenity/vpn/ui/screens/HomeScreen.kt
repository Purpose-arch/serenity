package com.serenity.vpn.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.serenity.vpn.R
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.UiCustomizationSettings
import com.serenity.vpn.core.subgroup.NodeDisplayFormatter
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SereneMonoFontFamily
import com.serenity.vpn.theme.SereneShapes
import com.serenity.vpn.theme.SereneTokens
import com.serenity.vpn.ui.components.CountryFlagBadge
import com.serenity.vpn.ui.components.SereneFadingText
import com.serenity.vpn.ui.components.SereneHairlineDivider
import com.serenity.vpn.ui.components.SereneLiquidSegmentedControl
import com.serenity.vpn.ui.components.SereneMacOsVpnToggle
import com.serenity.vpn.ui.components.SereneMotion
import com.serenity.vpn.ui.components.SereneSwipeDismissPill
import com.serenity.vpn.ui.components.SmoothOdometerText
import com.serenity.vpn.ui.components.sereneClickable
import com.serenity.vpn.ui.components.sereneRowSurface
import com.serenity.vpn.ui.icons.SereneIcons
import com.serenity.vpn.vpn.ClashApiSocketClient
import com.serenity.vpn.vpn.OemKillDiagnostics
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    vpnState: VpnState,
    activeCountryCode: String?,
    activeLatencyMs: Int?,
    statusBanner: String?,
    connectedSinceMs: Long?,
    onToggleConnection: () -> Unit,
    modifier: Modifier = Modifier,
    onCardClick: () -> Unit = {},
    isActiveTab: Boolean = true,
    activeNodeLabel: String = "",
    activeNode: Node? = null,
    displaySettings: NodeDisplaySettings = NodeDisplaySettings(),
    routeMode: RouteMode = RouteMode.RULE,
    onSelectRouteMode: (RouteMode) -> Unit = {},
    ui: UiCustomizationSettings = UiCustomizationSettings(),
) {
    val palette = LocalSerenePalette.current
    val density = LocalDensity.current
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING

    // Coalesce rapid auto-select country switches when connected so the header flag never flickers;
    // when disconnected, snap immediately so reconnecting shows the right country right away.
    var stableCountryCode by remember { mutableStateOf(activeCountryCode) }
    LaunchedEffect(activeCountryCode, isConnected) {
        if (activeCountryCode != stableCountryCode) {
            if (isConnected) {
                delay(180L)
            }
            stableCountryCode = activeCountryCode
        }
    }

    val statusText = when (vpnState) {
        VpnState.CONNECTED -> stringResource(R.string.status_connected)
        VpnState.CONNECTING -> stringResource(R.string.status_connecting)
        VpnState.DISCONNECTING -> stringResource(R.string.status_disconnecting)
        VpnState.ERROR -> stringResource(R.string.status_error)
        VpnState.DISCONNECTED -> stringResource(R.string.status_disconnected)
    }.lowercase(Locale.ROOT)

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

    // Strip Android font padding so "serenity", the flag, and the right-side pills
    // all share one razor-straight optical horizontal midline.
    val titleStyle = MaterialTheme.typography.headlineSmall.copy(
        lineHeight = MaterialTheme.typography.headlineSmall.fontSize,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val badgeTextStyle = MaterialTheme.typography.labelMedium.copy(
        lineHeight = MaterialTheme.typography.labelMedium.fontSize,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    val letterHeightDp = remember(titleStyle.fontSize, density) {
        with(density) { (titleStyle.fontSize.toDp() * 0.56f).coerceIn(11.dp, 15.dp) }
    }

    val hasValidLatency = (isConnected || isConnecting) &&
        activeLatencyMs != null &&
        activeLatencyMs > 0 &&
        activeLatencyMs != NodeLatencyTester.TIMEOUT_MS

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = SereneTokens.ScreenPaddingH),
    ) {
        // Top header
        Row(
            modifier = Modifier
                .padding(top = SereneTokens.ScreenPaddingTop)
                .fillMaxWidth()
                .height(SereneTokens.HeaderHeight)
                .padding(horizontal = SereneTokens.HeaderTitleInset)
                .sereneClickable(onClick = onCardClick),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name).lowercase(Locale.ROOT),
                    style = titleStyle,
                    color = palette.textPrimary,
                    modifier = Modifier.alignByBaseline(),
                )

                val showHeaderFlag = isConnected && !stableCountryCode.isNullOrBlank() &&
                    !(ui.hideDuplicateHeaderFlag && ui.showHomeNodePill)
                AnimatedVisibility(
                    visible = showHeaderFlag,
                    modifier = Modifier.alignBy { it.measuredHeight },
                    enter = expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                        expandFrom = Alignment.Start,
                    ) + slideInHorizontally(
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                        initialOffsetX = { -it / 2 },
                    ) + fadeIn(tween(240, easing = SereneMotion.ButterEase)),
                    exit = shrinkHorizontally(
                        animationSpec = tween(190, easing = SereneMotion.FluidSheetEase),
                        shrinkTowards = Alignment.Start,
                    ) + slideOutHorizontally(
                        animationSpec = tween(190, easing = SereneMotion.FluidSheetEase),
                        targetOffsetX = { -it / 2 },
                    ) + fadeOut(tween(150, easing = SereneMotion.ButterEase)),
                ) {
                    AnimatedContent(
                        targetState = stableCountryCode,
                        transitionSpec = {
                            (fadeIn(tween(220, easing = SereneMotion.ButterEase)) +
                                scaleIn(
                                    spring(dampingRatio = 0.78f, stiffness = 420f),
                                    initialScale = 0.76f,
                                )) togetherWith
                                (fadeOut(tween(130)) +
                                    scaleOut(tween(130), targetScale = 0.82f)) using
                                SizeTransform(clip = false)
                        },
                        label = "HomeHeaderFlagAnim",
                    ) { code ->
                        CountryFlagBadge(
                            countryCode = code,
                            height = letterHeightDp,
                            cornerRadius = 3.dp,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedVisibility(
                    visible = isConnected && connectedSinceMs != null,
                    enter = expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                        expandFrom = Alignment.End,
                    ) + fadeIn(tween(220, easing = SereneMotion.ButterEase)),
                    exit = shrinkHorizontally(
                        animationSpec = tween(190, easing = SereneMotion.FluidSheetEase),
                        shrinkTowards = Alignment.End,
                    ) + fadeOut(tween(140, easing = SereneMotion.ButterEase)),
                ) {
                    if (connectedSinceMs != null) {
                        Box(
                            modifier = Modifier
                                .height(24.dp)
                                .background(palette.surfaceSubtle.copy(alpha = 0.85f), SereneShapes.Capsule)
                                .padding(horizontal = SereneTokens.BadgePaddingH),
                            contentAlignment = Alignment.Center,
                        ) {
                            UptimeText(
                                connectedSinceMs = connectedSinceMs,
                                isActiveTab = isActiveTab,
                                style = badgeTextStyle,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = hasValidLatency,
                    enter = expandHorizontally(
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f),
                        expandFrom = Alignment.End,
                    ) + fadeIn(tween(220, easing = SereneMotion.ButterEase)),
                    exit = shrinkHorizontally(
                        animationSpec = tween(190, easing = SereneMotion.FluidSheetEase),
                        shrinkTowards = Alignment.End,
                    ) + fadeOut(tween(140, easing = SereneMotion.ButterEase)),
                ) {
                    val ms = activeLatencyMs ?: 0
                    val msColor by animateColorAsState(
                        targetValue = when {
                            ms < 130 -> palette.connected
                            ms < 280 -> palette.warning
                            else -> palette.danger
                        },
                        animationSpec = SereneMotion.ColorTween,
                        label = "HomeHeaderLatencyColor",
                    )
                    Box(
                        modifier = Modifier
                            .height(24.dp)
                            .background(msColor.copy(alpha = 0.13f), SereneShapes.Capsule)
                            .padding(horizontal = SereneTokens.BadgePaddingH),
                        contentAlignment = Alignment.Center,
                    ) {
                        SmoothOdometerText(
                            text = stringResource(R.string.servers_ms, ms).lowercase(Locale.ROOT),
                            style = badgeTextStyle,
                            color = msColor,
                            coalesceMs = 80L,
                        )
                    }
                }
            }
        }

        // Soft zero-blur ambient radial aura behind the hero toggle
        val targetAuraAlpha = when {
            isConnected -> 0.16f
            isConnecting -> 0.16f
            else -> 0f
        }
        val auraAlpha by animateFloatAsState(
            targetValue = targetAuraAlpha,
            animationSpec = tween(420, easing = SereneMotion.ButterEase),
            label = "HomeAuraAlpha",
        )
        val connectingWeight by animateFloatAsState(
            targetValue = if (isConnecting && isActiveTab) 1f else 0f,
            animationSpec = tween(320, easing = SereneMotion.ButterEase),
            label = "HomeAuraConnectingWeight",
        )
        val rawPulse = if (isConnecting && isActiveTab) {
            val inf = rememberInfiniteTransition(label = "HomeAuraPulse")
            inf.animateFloat(
                initialValue = 0.72f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(950, easing = SereneMotion.ButterEase),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "HomeAuraPulseFactor",
            ).value
        } else {
            1f
        }
        val connectingPulse = 1f + (rawPulse - 1f) * connectingWeight
        val auraColor = if (isConnected) palette.connected else palette.accent

        // Honest optical centering in the free vertical space between header and bottom dock
        val hasBottomDock = ui.showHomeRouteCapsule || (ui.showHomeNodePill && activeNodeLabel.isNotBlank())
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(
                    bottom = if (hasBottomDock) 0.dp else (SereneTokens.BottomBarHeight + SereneTokens.BottomBarMarginV * 2),
                )
                .drawBehind {
                    val effectiveAlpha = (auraAlpha * connectingPulse).coerceIn(0f, 0.24f)
                    if (effectiveAlpha > 0.004f) {
                        val radius = size.minDimension * 0.56f
                        drawCircle(
                            brush = Brush.radialGradient(
                                0f to auraColor.copy(alpha = effectiveAlpha),
                                0.55f to auraColor.copy(alpha = effectiveAlpha * 0.35f),
                                1f to Color.Transparent,
                                center = center,
                                radius = radius,
                            ),
                            radius = radius,
                            center = center,
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            SereneMacOsVpnToggle(
                vpnState = vpnState,
                accentColor = accentColor,
                statusText = statusText,
                isActiveTab = isActiveTab,
                onToggleConnection = onToggleConnection,
            )

            // Optional status banner positioned underneath without ever displacing the toggle
            if (!statusBanner.isNullOrBlank()) {
                SereneFadingText(
                    text = statusBanner.lowercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (vpnState == VpnState.ERROR) palette.warning else palette.textSecondary,
                    maxLines = 2,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.92f)
                        .padding(top = 176.dp),
                )
            }
        }

        val context = LocalContext.current
        val homeScope = androidx.compose.runtime.rememberCoroutineScope()
        var oemKillEvent by remember {
            mutableStateOf<OemKillDiagnostics.BgExitEvent?>(null)
        }
        LaunchedEffect(context, isActiveTab) {
            if (!isActiveTab) return@LaunchedEffect
            oemKillEvent = kotlinx.coroutines.withContext(Dispatchers.IO) {
                OemKillDiagnostics.findRecentAbnormalExit(context)
            }
        }
        AnimatedVisibility(
            visible = oemKillEvent != null,
            enter = fadeIn(tween(240, easing = SereneMotion.ButterEase)),
            exit = fadeOut(tween(180, easing = SereneMotion.ButterEase)),
            modifier = Modifier
                .padding(bottom = SereneTokens.BottomBarClearance + SereneTokens.Space12)
                .fillMaxWidth(),
        ) {
            val event = oemKillEvent
            if (event != null) {
                SereneSwipeDismissPill(
                    onDismiss = {
                        val ts = event.timestampMs
                        oemKillEvent = null
                        homeScope.launch(Dispatchers.IO) {
                            OemKillDiagnostics.dismissExit(context, ts)
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sereneRowSurface(
                                shape = SereneShapes.Outer,
                                fillColor = palette.surfaceRow.copy(alpha = 0.94f),
                                borderColor = palette.warning.copy(alpha = 0.32f),
                            )
                            .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.oem_kill_banner_title).lowercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.warning,
                            modifier = Modifier.weight(1f).padding(end = SereneTokens.Space12),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.oem_kill_banner_action).lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.accent,
                                modifier = Modifier
                                    .sereneClickable {
                                        val ts = event.timestampMs
                                        OemKillDiagnostics.openBatteryOptimizationSettings(context)
                                        oemKillEvent = null
                                        homeScope.launch(Dispatchers.IO) {
                                            OemKillDiagnostics.dismissExit(context, ts)
                                        }
                                    }
                                    .padding(horizontal = SereneTokens.Space8, vertical = SereneTokens.Space4),
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .sereneClickable {
                                        val ts = event.timestampMs
                                        oemKillEvent = null
                                        homeScope.launch(Dispatchers.IO) {
                                            OemKillDiagnostics.dismissExit(context, ts)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                androidx.compose.material3.Icon(
                                    imageVector = com.serenity.vpn.ui.icons.SereneIcons.Plus,
                                    contentDescription = stringResource(R.string.action_cancel),
                                    tint = palette.textSecondary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = 45f },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom dock above the tab bar: route capsule + active node pill (with optional live speed)
        val formattedNodeDisplay = remember(activeNode, displaySettings) {
            activeNode?.let { NodeDisplayFormatter.format(it, displaySettings) }
        }
        val pillNodeTitle = remember(formattedNodeDisplay, activeNodeLabel) {
            formattedNodeDisplay?.title ?: activeNodeLabel
        }
        val showNodePill = ui.showHomeNodePill && pillNodeTitle.isNotBlank()
        val showRouteCapsule = ui.showHomeRouteCapsule
        AnimatedVisibility(
            visible = oemKillEvent == null && (showNodePill || showRouteCapsule),
            enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(220, easing = SereneMotion.ButterEase)),
            exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
        ) {
            val routeRuleLabel = stringResource(R.string.settings_route_rule).lowercase(Locale.ROOT)
            val routeGlobalLabel = stringResource(R.string.settings_route_global).lowercase(Locale.ROOT)
            val routeDirectLabel = stringResource(R.string.settings_route_direct).lowercase(Locale.ROOT)
            val routeItems = remember(routeRuleLabel, routeGlobalLabel, routeDirectLabel) {
                listOf(
                    RouteMode.RULE to routeRuleLabel,
                    RouteMode.GLOBAL to routeGlobalLabel,
                    RouteMode.DIRECT to routeDirectLabel,
                )
            }
            var downBps by remember { mutableLongStateOf(0L) }
            var upBps by remember { mutableLongStateOf(0L) }
            val lifecycleOwner = LocalLifecycleOwner.current
            LaunchedEffect(lifecycleOwner, isConnected, isActiveTab, ui.showHomeSpeedStrip, showNodePill) {
                if (!isConnected || !isActiveTab || !ui.showHomeSpeedStrip || !showNodePill) {
                    downBps = 0L
                    upBps = 0L
                    return@LaunchedEffect
                }
                val socketFile = File(context.filesDir, "clash_api.sock")
                lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    var prevDown = -1L
                    var prevUp = -1L
                    var prevAt = 0L
                    var missingRetries = 0
                    while (true) {
                        if (!socketFile.exists()) {
                            missingRetries++
                            if (missingRetries > 10) {
                                downBps = 0L
                                upBps = 0L
                                break
                            }
                            delay(500L)
                            continue
                        }
                        missingRetries = 0
                        val res = ClashApiSocketClient.fetchConnections(socketFile.absolutePath)
                        res.getOrNull()?.let { conns ->
                            val totalDown = conns.sumOf { it.downloadBytes }
                            val totalUp = conns.sumOf { it.uploadBytes }
                            val now = android.os.SystemClock.elapsedRealtime()
                            if (prevAt > 0L && now > prevAt && prevDown >= 0L && prevUp >= 0L) {
                                val sec = (now - prevAt) / 1000.0
                                downBps = ((totalDown - prevDown).coerceAtLeast(0L) / sec).toLong()
                                upBps = ((totalUp - prevUp).coerceAtLeast(0L) / sec).toLong()
                            }
                            prevDown = totalDown
                            prevUp = totalUp
                            prevAt = now
                        }
                        delay(1500L)
                    }
                }
            }

            val unifiedBorderColor by animateColorAsState(
                targetValue = if (isConnected) palette.connected.copy(alpha = 0.22f) else palette.rimTop,
                animationSpec = tween(320, easing = SereneMotion.ButterEase),
                label = "HomeUnifiedIslandBorder",
            )
            Box(
                modifier = Modifier
                    .padding(bottom = SereneTokens.BottomBarClearance + SereneTokens.Space8)
                    .fillMaxWidth(),
            ) {
                if (showNodePill) {
                    // Unified bottom island: routing pills stay pills, merged with node card under one shared rim
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = SereneMotion.ResizeSpring)
                            .sereneRowSurface(
                                shape = SereneShapes.Outer,
                                fillColor = palette.surfaceRow.copy(alpha = 0.94f),
                                borderColor = unifiedBorderColor,
                                borderWidth = 0.8.dp,
                            ),
                    ) {
                        if (showRouteCapsule) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 6.dp,
                                        end = 6.dp,
                                        top = 6.dp,
                                        bottom = 6.dp,
                                    ),
                            ) {
                                SereneLiquidSegmentedControl(
                                    items = routeItems,
                                    selected = routeMode,
                                    onSelect = onSelectRouteMode,
                                    height = SereneTokens.SegmentedCompactHeight,
                                )
                            }
                            SereneHairlineDivider()
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sereneClickable(onClick = onCardClick)
                                .padding(horizontal = SereneTokens.RowPaddingH, vertical = SereneTokens.Space12),
                            verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = SereneTokens.Space8),
                                    horizontalArrangement = Arrangement.spacedBy(SereneTokens.Space8),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!stableCountryCode.isNullOrBlank()) {
                                        CountryFlagBadge(
                                            countryCode = stableCountryCode,
                                            height = 14.dp,
                                            cornerRadius = 3.dp,
                                        )
                                    }
                                    Text(
                                        text = pillNodeTitle.lowercase(Locale.ROOT),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Icon(
                                    imageVector = SereneIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(SereneTokens.IconInline),
                                )
                            }
                            AnimatedVisibility(
                                visible = ui.showHomeSpeedStrip && isConnected,
                                enter = expandVertically(SereneMotion.ResizeSpring) + fadeIn(tween(200, easing = SereneMotion.ButterEase)),
                                exit = shrinkVertically(SereneMotion.CollapseVerticalTween) + fadeOut(SereneMotion.ExitFadeTween),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(SereneTokens.Space8)) {
                                    SereneHairlineDivider()
                                    val kbpsFmt = stringResource(R.string.home_speed_kbps)
                                    val mbpsFmt = stringResource(R.string.home_speed_mbps)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "↓ ${formatSpeedCompact(downBps, kbpsFmt, mbpsFmt)}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = SereneMonoFontFamily,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = palette.connected,
                                        )
                                        Text(
                                            text = "↑ ${formatSpeedCompact(upBps, kbpsFmt, mbpsFmt)}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = SereneMonoFontFamily,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            color = palette.textSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (showRouteCapsule) {
                    // Routing pills alone: no outer container, no green border
                    SereneLiquidSegmentedControl(
                        items = routeItems,
                        selected = routeMode,
                        onSelect = onSelectRouteMode,
                        height = SereneTokens.SegmentedCompactHeight,
                    )
                }
            }
        }
    }
}

private fun formatSpeedCompact(
    bytesPerSec: Long,
    kbpsFormat: String,
    mbpsFormat: String,
): String {
    val kb = bytesPerSec / 1024.0
    return if (kb >= 1024.0) {
        String.format(Locale.ROOT, mbpsFormat, kb / 1024.0)
    } else {
        String.format(Locale.ROOT, kbpsFormat, kb.toInt())
    }
}

@Composable
private fun UptimeText(
    connectedSinceMs: Long,
    isActiveTab: Boolean,
    style: androidx.compose.ui.text.TextStyle,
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
        style = style,
        color = color,
    )
}

private fun formatDuration(millis: Long): String {
    val totalSec = millis / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    val sb = StringBuilder(8)
    if (h > 0) {
        if (h < 10) sb.append('0')
        sb.append(h).append(':')
    }
    if (m < 10) sb.append('0')
    sb.append(m).append(':')
    if (s < 10) sb.append('0')
    sb.append(s)
    return sb.toString()
}

fun formatBytesCompact(
    bytes: Long,
    gbFormat: String = "%.1f gb",
    mbFormat: String = "%.0f mb",
): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.ROOT, gbFormat, gb)
    } else {
        val mb = bytes / (1024.0 * 1024.0)
        String.format(Locale.ROOT, mbFormat, mb)
    }
}
