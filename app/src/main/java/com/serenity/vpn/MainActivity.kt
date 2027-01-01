package com.serenity.vpn

import java.util.Locale

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.theme.LocalSerenePalette
import com.serenity.vpn.theme.SerenityTheme
import com.serenity.vpn.ui.i18n.ProvideSereneLocale
import com.serenity.vpn.ui.i18n.persistAppLanguage
import com.serenity.vpn.ui.navigation.SereneBottomBar
import com.serenity.vpn.ui.navigation.SereneTab
import com.serenity.vpn.ui.screens.HomeScreen
import com.serenity.vpn.ui.screens.ServersScreen
import com.serenity.vpn.ui.screens.SettingsScreen
import com.serenity.vpn.ui.screens.SubscriptionsScreen
import com.serenity.vpn.ui.state.SerenityStateHolder
import com.serenity.vpn.vpn.DefaultNetworkMonitor
import com.serenity.vpn.vpn.SereneVpnService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var stateHolder: SerenityStateHolder
    private lateinit var networkMonitor: DefaultNetworkMonitor
    private var pendingDeepLink by mutableStateOf<com.serenity.vpn.core.backup.DeepLinkAction?>(null)

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            stateHolder.startVpnService()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Persistent notification works best when granted; VPN still runs either way. */ }

    private val delaysBroadcastSeq = java.util.concurrent.atomic.AtomicLong(0L)

    private val vpnStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                SereneVpnService.ACTION_DELAYS_UPDATED -> {
                    val seq = delaysBroadcastSeq.incrementAndGet()
                    val selectedNodeId = intent.getStringExtra(SereneVpnService.EXTRA_SELECTED_NODE_ID)
                    val delaysJson = intent.getStringExtra(SereneVpnService.EXTRA_DELAYS_JSON)
                    if (!delaysJson.isNullOrBlank()) {
                        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.Default) {
                            val parsedDelays = runCatching {
                                val obj = org.json.JSONObject(delaysJson)
                                val map = LinkedHashMap<String, Int>(obj.length())
                                val keys = obj.keys()
                                while (keys.hasNext()) {
                                    val k = keys.next()
                                    val v = obj.optInt(k, -1)
                                    if (v > 0) map[k] = v
                                }
                                map
                            }.getOrDefault(emptyMap())
                            val effectiveSelected = if (delaysBroadcastSeq.get() == seq) selectedNodeId else null
                            stateHolder.applyLibboxOutboundStatus(effectiveSelected, parsedDelays)
                        }
                    } else {
                        stateHolder.applyLibboxOutboundStatus(selectedNodeId, emptyMap())
                    }
                }
                else -> {
                    val raw = intent?.getStringExtra(SereneVpnService.EXTRA_STATE) ?: return
                    val since = intent.getLongExtra(SereneVpnService.EXTRA_CONNECTED_SINCE, 0L)
                        .takeIf { it > 0L }
                    val err = intent.getStringExtra(SereneVpnService.EXTRA_ERROR)
                    val next = when (raw) {
                        SereneVpnService.STATE_CONNECTED -> VpnState.CONNECTED
                        SereneVpnService.STATE_ERROR -> VpnState.ERROR
                        else -> VpnState.DISCONNECTED
                    }
                    stateHolder.updateVpnState(next, connectedSince = since, errorMessage = err)
                }
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.serenity.vpn.ui.i18n.wrapActivityBaseContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as SerenityApp
        stateHolder = app.stateHolder
        networkMonitor = DefaultNetworkMonitor(applicationContext, lifecycleScope)
        stateHolder.syncPersistedVpnState()
        window.decorView.post {
            com.serenity.vpn.data.RuleSetUpdateJobService.schedule(applicationContext)
        }
        requestNotificationPermissionIfNeeded()
        handleIncomingDeepLink(intent)

        lifecycleScope.launch {
            networkMonitor.privateDnsConflict.collectLatest { conflict ->
                stateHolder.updatePrivateDnsConflict(conflict)
            }
        }
        lifecycleScope.launch {
            networkMonitor.networkKind.collectLatest { kind ->
                stateHolder.updateNetworkKind(kind)
            }
        }

        // Honor auto-connect on launch once per process lifetime when permission is granted and nodes exist
        val initialSnap = stateHolder.snapshot.value
        val vpnPrepared = runCatching { VpnService.prepare(this) == null }.getOrDefault(false)
        if (app.tryClaimAutoConnect() &&
            initialSnap.settings.autoConnectOnLaunch &&
            initialSnap.nodes.isNotEmpty() &&
            stateHolder.vpnState.value == VpnState.DISCONNECTED &&
            vpnPrepared
        ) {
            stateHolder.startVpnService()
        }

        val initialAppearance = initialSnap.settings.let { s ->
            RootUiAppearance(
                language = s.language,
                themeMode = s.themeMode,
                themePreset = s.themePreset,
                liquidGlassEnabled = s.liquidGlassEnabled,
            )
        }

        setContent {
            val appearanceFlow = remember(stateHolder) {
                stateHolder.snapshot
                    .map { snap ->
                        RootUiAppearance(
                            language = snap.settings.language,
                            themeMode = snap.settings.themeMode,
                            themePreset = snap.settings.themePreset,
                            liquidGlassEnabled = snap.settings.liquidGlassEnabled,
                        )
                    }
                    .distinctUntilChanged()
            }
            val appearance by appearanceFlow.collectAsState(initial = initialAppearance)
            LaunchedEffect(appearance.language) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    persistAppLanguage(applicationContext, appearance.language)
                }
            }
            ProvideSereneLocale(language = appearance.language) {
                SerenityTheme(
                    themeMode = appearance.themeMode,
                    themePreset = appearance.themePreset,
                    liquidGlassEnabled = appearance.liquidGlassEnabled,
                ) {
                    val overlayController = remember { com.serenity.vpn.ui.components.SereneOverlayController() }
                    val noticeController = remember { com.serenity.vpn.ui.components.SereneNoticeController() }
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.serenity.vpn.ui.components.LocalSereneOverlayController provides overlayController,
                        com.serenity.vpn.ui.components.LocalSereneNotice provides noticeController,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            SerenityRoot(
                                stateHolder = stateHolder,
                                onToggleConnection = ::toggleConnection,
                            )
                            com.serenity.vpn.ui.components.SereneOverlayLayer(
                                controller = overlayController,
                            )
                            com.serenity.vpn.ui.components.SereneNoticeHost(
                                controller = noticeController,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .zIndex(50f)
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                            )
                        }
                    }
                    pendingDeepLink?.let { action ->
                        val (title, url) = when (action) {
                            is com.serenity.vpn.core.backup.DeepLinkAction.InstallSubscription ->
                                action.name.orEmpty() to action.url
                            is com.serenity.vpn.core.backup.DeepLinkAction.ImportProxyUri ->
                                "" to action.uri
                        }
                        com.serenity.vpn.ui.components.DeepLinkConfirmDialog(
                            title = title,
                            url = url,
                            onDismiss = { pendingDeepLink = null },
                            onConfirm = {
                                stateHolder.importSubscription(title, url)
                                pendingDeepLink = null
                            },
                        )
                    }
                }
            }
        }
    }

    private var unregisterShizuku: (() -> Unit)? = null

    override fun onStart() {
        super.onStart()
        networkMonitor.start()
        stateHolder.syncPersistedVpnState()
        val filter = IntentFilter().apply {
            addAction(SereneVpnService.ACTION_STATE_CHANGED)
            addAction(SereneVpnService.ACTION_DELAYS_UPDATED)
        }
        ContextCompat.registerReceiver(
            this,
            vpnStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        unregisterShizuku = com.serenity.vpn.vpn.privileged.ShizukuHelper.registerListeners(
            onBinderChanged = { maybeApplyShizukuStability(force = false) },
            onPermissionResult = { _, grantResult ->
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    maybeApplyShizukuStability(force = true)
                }
            },
        )
        maybeApplyShizukuStability(force = false)
    }

    private fun maybeApplyShizukuStability(force: Boolean) {
        val appContext = applicationContext
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val res = com.serenity.vpn.vpn.privileged.ShizukuHelper.applyStabilityIfNeeded(
                context = appContext,
                force = force,
            )
            res.fold(
                onSuccess = { applied ->
                    if (applied) stateHolder.lifecycleLog.record("shizuku_auto_protect", "ok")
                },
                onFailure = { e ->
                    stateHolder.lifecycleLog.record("shizuku_auto_protect", e.message.orEmpty())
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingDeepLink(intent)
    }

    private fun handleIncomingDeepLink(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val action = com.serenity.vpn.core.backup.DeepLinkParser.parse(intent.dataString) ?: return
        pendingDeepLink = action
    }

    override fun onStop() {
        unregisterShizuku?.invoke()
        unregisterShizuku = null
        networkMonitor.stop()
        runCatching { unregisterReceiver(vpnStateReceiver) }
        super.onStop()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun toggleConnection(): Boolean {
        val current = stateHolder.vpnState.value
        if (current == VpnState.CONNECTED || current == VpnState.CONNECTING) {
            stateHolder.stopVpnService()
            return true
        }
        if (stateHolder.snapshot.value.nodes.isEmpty()) {
            return false
        }
        val prepare = runCatching { VpnService.prepare(this) }.getOrElse {
            return false
        }
        if (prepare != null) {
            runCatching { vpnPermissionLauncher.launch(prepare) }.onFailure { return false }
        } else {
            stateHolder.startVpnService()
        }
        return true
    }
}

@Composable
private fun SerenityRoot(
    stateHolder: SerenityStateHolder,
    onToggleConnection: () -> Boolean,
) {
    val palette = LocalSerenePalette.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snapshot by stateHolder.snapshot.collectAsState()
    val vpnState by stateHolder.vpnState.collectAsState()
    val connectedSinceMs by stateHolder.connectedSinceMs.collectAsState()
    val privateDnsConflict by stateHolder.privateDnsConflict.collectAsState()
    val isBusy by stateHolder.isBusy.collectAsState()
    val isTestingLatency by stateHolder.isTestingLatency.collectAsState()
    val coreSelectedNodeId by stateHolder.coreSelectedNodeId.collectAsState()
    val statusBanner by stateHolder.statusBanner.collectAsState()
    val networkKind by stateHolder.networkKind.collectAsState()
    val notice = com.serenity.vpn.ui.components.LocalSereneNotice.current
    LaunchedEffect(statusBanner, vpnState) {
        val msg = statusBanner?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val kind = when {
            vpnState == VpnState.ERROR ||
                msg.contains("error", ignoreCase = true) ||
                msg.contains("ошиб", ignoreCase = true) ||
                msg.contains("failed", ignoreCase = true) -> com.serenity.vpn.ui.components.SereneNoticeKind.ERROR
            msg.contains("missing", ignoreCase = true) ||
                msg.contains("empty", ignoreCase = true) ||
                msg.contains("пуст", ignoreCase = true) ||
                msg.contains("нет ", ignoreCase = true) -> com.serenity.vpn.ui.components.SereneNoticeKind.WARNING
            else -> com.serenity.vpn.ui.components.SereneNoticeKind.INFO
        }
        notice?.show(msg, kind)
    }

    var selectedTab by remember { mutableStateOf(SereneTab.HOME) }
    var visitedTabs by remember { mutableStateOf(setOf(SereneTab.HOME)) }
    val selectTab: (SereneTab) -> Unit = remember {
        { tab ->
            if (tab !in visitedTabs) visitedTabs = visitedTabs + tab
            selectedTab = tab
        }
    }

    val cachedLatencies by stateHolder.latencyCache.latencies.collectAsState()
    val liveLatencies by stateHolder.liveLatencies.collectAsState()
    val activeNode = remember(snapshot, networkKind, coreSelectedNodeId, cachedLatencies, liveLatencies) {
        stateHolder.activeNode(snapshot, live = liveLatencies, currentNodeId = coreSelectedNodeId, cached = cachedLatencies)
    }
    val activeCountryCode = remember(activeNode) {
        activeNode?.let { node ->
            node.countryCode?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                ?: com.serenity.vpn.core.subgroup.CountryDictionary.detectCountryCode(node.name)
        }
    }
    val activeLatencyMs = remember(activeNode, cachedLatencies, liveLatencies) {
        activeNode?.let { liveLatencies[it.nodeId] ?: cachedLatencies[it.nodeId] ?: it.latencyMs }
    }

    // Periodic latency check strictly while lifecycle is STARTED, screen is interactive, and scoped to the selected group.
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(
        lifecycleOwner,
        snapshot.settings.autoLatencyCheckMinutes,
        snapshot.nodes.isNotEmpty(),
        snapshot.pinnedGroupId,
    ) {
        val minutes = snapshot.settings.autoLatencyCheckMinutes
        if (minutes > 0 && snapshot.nodes.isNotEmpty()) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val powerManager = appContext.getSystemService(android.os.PowerManager::class.java)
                while (true) {
                    delay(minutes * 60_000L)
                    val screenOn = powerManager?.isInteractive != false
                    if (screenOn && !stateHolder.isTestingLatency.value && stateHolder.activeGroupNodes().isNotEmpty()) {
                        stateHolder.pingSmartKeepTop()
                    }
                }
            }
        }
    }

    val bgColor by animateColorAsState(
        targetValue = palette.background,
        animationSpec = tween(240, easing = com.serenity.vpn.ui.components.SereneMotion.ButterEase),
        label = "RootBgColor",
    )

    // Horizontal carousel tab transition:
    // solid, full-opacity screens slide side-by-side driven by one shared spring.
    val reducedMotion = com.serenity.vpn.ui.components.rememberPrefersReducedMotion()
    val tabPosition = remember { androidx.compose.animation.core.Animatable(selectedTab.ordinal.toFloat()) }
    LaunchedEffect(selectedTab, reducedMotion) {
        if (reducedMotion) {
            tabPosition.snapTo(selectedTab.ordinal.toFloat())
        } else {
            tabPosition.animateTo(
                targetValue = selectedTab.ordinal.toFloat(),
                animationSpec = com.serenity.vpn.ui.components.SereneMotion.TabSlideSpring,
            )
        }
    }

    val homeAccentColor by animateColorAsState(
        targetValue = when {
            vpnState == VpnState.CONNECTED -> palette.connected
            vpnState == VpnState.CONNECTING -> palette.accent
            vpnState == VpnState.ERROR -> palette.warning
            else -> palette.accent
        },
        animationSpec = tween(380, easing = com.serenity.vpn.ui.components.SereneMotion.ButterEase),
        label = "RootHomeAccentColor",
    )

    val activeNodeLabel = remember(snapshot, networkKind, coreSelectedNodeId, cachedLatencies, liveLatencies) {
        stateHolder.activeNodeLabel(snapshot, live = liveLatencies, currentNodeId = coreSelectedNodeId)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        // Edge-to-edge ambient shader behind status bar & navigation bar (fades out cleanly off Home tab)
        com.serenity.vpn.ui.components.SereneAmbientMeshBackground(
            vpnState = vpnState,
            accentColor = homeAccentColor,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val homeWeight = (1f - kotlin.math.abs(tabPosition.value)).coerceIn(0f, 1f)
                    alpha = homeWeight
                },
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                SereneTab.entries.forEach { tab ->
                    if (tab !in visitedTabs) return@forEach
                    val isSelected = selectedTab == tab

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (isSelected) 1f else 0f)
                            .graphicsLayer {
                                val delta = tab.ordinal.toFloat() - tabPosition.value
                                val absDelta = kotlin.math.abs(delta)
                                // Keep outgoing & incoming tabs solid (alpha = 1f) while gliding side-by-side
                                alpha = if (absDelta >= 1.05f) 0f else 1f
                                translationX = delta * size.width
                            }
                            .then(
                                if (!isSelected) {
                                    Modifier
                                        .focusProperties { canFocus = false }
                                        .clearAndSetSemantics {}
                                        .pointerInput(tab) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        when (tab) {
                            SereneTab.HOME -> HomeScreen(
                                vpnState = vpnState,
                                activeCountryCode = activeCountryCode,
                                activeLatencyMs = activeLatencyMs,
                                connectedSinceMs = connectedSinceMs,
                                onToggleConnection = {
                                    if (!onToggleConnection()) {
                                        selectTab(SereneTab.SUBSCRIPTIONS)
                                    }
                                },
                                onCardClick = {
                                    selectTab(
                                        if (snapshot.subscriptions.isEmpty()) {
                                            SereneTab.SUBSCRIPTIONS
                                        } else {
                                            SereneTab.SERVERS
                                        },
                                    )
                                },
                                isActiveTab = isSelected,
                                activeNodeLabel = activeNodeLabel,
                                activeNode = activeNode,
                                displaySettings = snapshot.settings.display,
                                routeMode = snapshot.settings.routeMode,
                                onSelectRouteMode = stateHolder::setRouteMode,
                                ui = snapshot.settings.ui,
                            )
                            SereneTab.SERVERS -> ServersScreen(
                                nodes = snapshot.nodes,
                                subscriptions = snapshot.subscriptions,
                                groups = snapshot.groups,
                                pinnedGroupId = snapshot.pinnedGroupId,
                                selectionMode = snapshot.globalSelectionMode,
                                manualNodeId = snapshot.manualNodeId,
                                isTestingLatency = isTestingLatency,
                                liveLatenciesFlow = stateHolder.liveLatencies,
                                cachedLatenciesFlow = stateHolder.latencyCache.latencies,
                                pingProgressFlow = stateHolder.pingProgress,
                                displaySettings = snapshot.settings.display,
                                onSetSelectionMode = stateHolder::setSelectionMode,
                                onSelectNode = stateHolder::selectManualNode,
                                onPinGroup = stateHolder::pinGroup,
                                onSaveGroup = stateHolder::saveGroup,
                                onDeleteGroup = stateHolder::deleteGroup,
                                onPingNodes = { target -> stateHolder.pingNodes(target) },
                                coreSelectedNodeId = coreSelectedNodeId,
                                isActiveTab = isSelected,
                                ui = snapshot.settings.ui,
                            )
                            SereneTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                subscriptions = snapshot.subscriptions,
                                isBusy = isBusy,
                                onAddSubscription = stateHolder::importSubscription,
                                onRefreshSubscription = stateHolder::refreshSubscription,
                                onRefreshAll = stateHolder::refreshAllSubscriptions,
                                onUpdateSubscription = stateHolder::updateSubscription,
                                onToggleHwid = stateHolder::toggleSubHwid,
                                onDeleteSubscription = stateHolder::deleteSubscription,
                                ui = snapshot.settings.ui,
                            )
                            SereneTab.SETTINGS -> {
                                SettingsScreen(
                                    settings = snapshot.settings,
                                    sampleNodes = snapshot.nodes,
                                    bypassPackages = snapshot.bypassPackages,
                                    privateDnsConflict = privateDnsConflict,
                                    onSelectRouteMode = stateHolder::setRouteMode,
                                    onSelectThemeMode = stateHolder::setThemeMode,
                                    onSelectThemePreset = stateHolder::setThemePreset,
                                    onToggleLiquidGlass = stateHolder::toggleLiquidGlass,
                                    onSelectLanguage = stateHolder::setLanguage,
                                    onSelectIpv6Mode = stateHolder::setIpv6Mode,
                                    onSelectMtu = stateHolder::setTunMtu,
                                    onSelectTunStack = stateHolder::setTunStack,
                                    onToggleEndpointIndependentNat = stateHolder::toggleEndpointIndependentNat,
                                    onToggleStrictRoute = stateHolder::toggleStrictRoute,
                                    onToggleFakeIp = stateHolder::toggleFakeIp,
                                    onToggleAntiQuic = stateHolder::toggleAntiQuic,
                                    onToggleTlsFragment = stateHolder::toggleTlsFragment,
                                    onToggleAutoConnect = stateHolder::toggleAutoConnect,
                                    onSelectAutoPingMinutes = stateHolder::setAutoLatencyCheckMinutes,
                                    onUpdateDisplaySettings = stateHolder::updateDisplaySettings,
                                    onUpdateUiSettings = stateHolder::updateUiSettings,
                                    onToggleBypassPackage = stateHolder::toggleBypassPackage,
                                    onApplyRussianBypassPreset = stateHolder::applyRussianBypassPreset,
                                    onSelectPerAppMode = stateHolder::setPerAppMode,
                                    onImportBypassPackages = stateHolder::importBypassPackages,
                                    onSaveCustomRouteRules = stateHolder::setCustomRouteRules,
                                    onToggleLanSharing = stateHolder::toggleLanSharing,
                                    onRegenerateLanSharingPassword = stateHolder::regenerateLanSharingPassword,
                                    onToggleAutoCellularMtu = stateHolder::toggleAutoCellularMtu,
                                    onToggleDiagnosticsApi = stateHolder::toggleDiagnosticsApi,
                                    onToggleHevTunnel = stateHolder::toggleHevTunnel,
                                    onExportFullBackup = stateHolder::exportFullBackupJson,
                                    onImportFullBackup = { raw ->
                                        stateHolder.importFullBackupJson(raw).map { it.nodes.size }
                                    },
                                    logEntriesFlow = stateHolder.lifecycleLog.entriesFlow,
                                    onClearLogs = stateHolder.lifecycleLog::clear,
                                )
                            }
                        }
                    }
                }
            }

            // Soft bottom scrim so scrolling content dissolves gracefully behind the floating dock
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(com.serenity.vpn.theme.SereneTokens.BottomBarClearance)
                    .zIndex(9f)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.55f to bgColor.copy(alpha = 0.72f),
                            1f to bgColor,
                        ),
                    ),
            )

            SereneBottomBar(
                selectedTab = selectedTab,
                onSelectTab = selectTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(10f)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            )
        }
    }
}

private data class RootUiAppearance(
    val language: com.serenity.vpn.core.model.AppLanguage,
    val themeMode: com.serenity.vpn.core.model.ThemeMode,
    val themePreset: com.serenity.vpn.core.model.ThemePreset,
    val liquidGlassEnabled: Boolean,
)
