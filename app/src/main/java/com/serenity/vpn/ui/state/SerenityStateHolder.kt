package com.serenity.vpn.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import com.serenity.vpn.R
import com.serenity.vpn.core.config.SingBoxConfigGenerator
import com.serenity.vpn.core.model.AppLanguage
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.model.ThemeMode
import com.serenity.vpn.core.model.VpnState
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.GroupEvaluationResult
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.data.RussianBypassPresets
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.NodeLatencyCache
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.data.StorePersistError
import com.serenity.vpn.ui.i18n.localizedFor
import com.serenity.vpn.ui.i18n.persistAppLanguage
import com.serenity.vpn.vpn.LibboxBridgeLoader
import com.serenity.vpn.vpn.SereneVpnService
import com.serenity.vpn.vpn.VpnCoreBridge
import com.serenity.vpn.vpn.VpnLifecycleLog
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@Stable
class SerenityStateHolder(
    private val context: Context,
    private val scope: CoroutineScope,
    val store: SerenityStore = SerenityStore(context.filesDir),
    private val coreBridge: VpnCoreBridge = LibboxBridgeLoader.createDefaultBridge(),
) {
    val snapshot: StateFlow<SerenitySnapshot> = store.snapshot
    val persistError: StateFlow<StorePersistError?> = store.persistError
    val latencyCache: NodeLatencyCache = NodeLatencyCache(context.filesDir)
    val lifecycleLog: VpnLifecycleLog = VpnLifecycleLog(
        backingFile = File(context.filesDir, VpnLifecycleLog.DEFAULT_FILE_NAME),
    )

    private val _vpnState = MutableStateFlow(VpnState.DISCONNECTED)
    val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

    private val _connectedSinceMs = MutableStateFlow<Long?>(null)
    val connectedSinceMs: StateFlow<Long?> = _connectedSinceMs.asStateFlow()

    private val _privateDnsConflict = MutableStateFlow(false)
    val privateDnsConflict: StateFlow<Boolean> = _privateDnsConflict.asStateFlow()

    private val _networkKind = MutableStateFlow(NetworkKind.OTHER)
    val networkKind: StateFlow<NetworkKind> = _networkKind.asStateFlow()

    private val busyCount = AtomicInteger(0)
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isTestingLatency = MutableStateFlow(false)
    val isTestingLatency: StateFlow<Boolean> = _isTestingLatency.asStateFlow()

    private val _liveLatencies = MutableStateFlow<Map<String, Int>>(emptyMap())
    val liveLatencies: StateFlow<Map<String, Int>> = _liveLatencies.asStateFlow()

    private val _coreSelectedNodeId = MutableStateFlow<String?>(null)
    val coreSelectedNodeId: StateFlow<String?> = _coreSelectedNodeId.asStateFlow()

    private val _pingProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val pingProgress: StateFlow<Pair<Int, Int>?> = _pingProgress.asStateFlow()

    private var latencyJob: Job? = null
    private var networkRuleSwitchJob: Job? = null
    @Volatile
    private var startVpnJob: Job? = null
    private var rulesRefreshJob: Job? = null
    private var tunnelRestartJob: Job? = null
    private var selectionActionJob: Job? = null

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val backupController = BackupController(
        store = store,
        lifecycleLog = lifecycleLog,
        isConnected = { _vpnState.value == VpnState.CONNECTED },
        restartTunnel = ::startVpnService,
    )

    private val groupController = GroupController(
        scope = scope,
        store = store,
        networkKind = { _networkKind.value },
        isConnected = { _vpnState.value == VpnState.CONNECTED || _vpnState.value == VpnState.CONNECTING },
        restartTunnel = ::startVpnService,
        scheduleTunnelRestart = ::scheduleDebouncedTunnelRestart,
        setStatusBanner = { _statusBanner.value = it },
        presetAddedMessage = { loc().getString(R.string.banner_preset_added) },
    )

    private val subscriptionController = SubscriptionController(
        context = context,
        scope = scope,
        store = store,
        lifecycleLog = lifecycleLog,
        isBusy = { _isBusy.value },
        beginBusy = ::beginBusy,
        endBusy = ::endBusy,
        setStatusBanner = { _statusBanner.value = it },
        onNodesUpdated = { pingNodes() },
        onAllNodesRemoved = {
            latencyJob?.cancel()
            _isTestingLatency.value = false
            _pingProgress.value = null
            _liveLatencies.value = emptyMap()
            if (_vpnState.value == VpnState.CONNECTED || _vpnState.value == VpnState.CONNECTING) {
                stopVpnService()
            }
        },
        onRetainNodeIds = { validIds ->
            latencyCache.retainOnly(validIds)
        },
    )

    private fun loc() = context.localizedFor(snapshot.value.settings.language)

    private fun beginBusy() {
        if (busyCount.incrementAndGet() > 0) {
            _isBusy.value = true
        }
    }

    private fun endBusy() {
        if (busyCount.decrementAndGet() <= 0) {
            busyCount.set(0)
            _isBusy.value = false
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun reloadLogs() {
        lifecycleLog.reloadFromDisk()
    }

    fun updatePrivateDnsConflict(hasConflict: Boolean) {
        _privateDnsConflict.value = hasConflict
    }

    fun updateNetworkKind(kind: NetworkKind) {
        val prev = _networkKind.value
        val prevRuleId = activeRule(snapshot.value)?.id
        _networkKind.value = kind
        if (prev != kind && _vpnState.value == VpnState.CONNECTED) {
            lifecycleLog.record("net_kind", "${prev.name}->${kind.name}")
            val nextRuleId = activeRule(snapshot.value)?.id
            val s = snapshot.value.settings
            val mtuChanged = com.serenity.vpn.core.network.AutoMtuPolicy.shouldRestartTunnel(
                previousNetwork = prev,
                newNetwork = kind,
                baseMtu = s.tunMtu,
                autoCellularMtuEnabled = s.autoCellularMtuEnabled,
            )
            if ((prevRuleId != nextRuleId && snapshot.value.pinnedGroupId == null) || mtuChanged) {
                networkRuleSwitchJob?.cancel()
                networkRuleSwitchJob = scope.launch {
                    delay(2_500L)
                    val currentKind = _networkKind.value
                    if (currentKind != kind || _vpnState.value != VpnState.CONNECTED) return@launch
                    val curSettings = snapshot.value.settings
                    val stillNeedsMtuRestart = com.serenity.vpn.core.network.AutoMtuPolicy.shouldRestartTunnel(
                        previousNetwork = prev,
                        newNetwork = currentKind,
                        baseMtu = curSettings.tunMtu,
                        autoCellularMtuEnabled = curSettings.autoCellularMtuEnabled,
                    )
                    val stillNeedsRuleSwitch = activeRule(snapshot.value)?.id == nextRuleId &&
                        prevRuleId != nextRuleId &&
                        snapshot.value.pinnedGroupId == null
                    if (stillNeedsRuleSwitch || stillNeedsMtuRestart) {
                        lifecycleLog.record("rule_auto_switch", "${prevRuleId ?: "all"}->${nextRuleId ?: "all"} mtu=$stillNeedsMtuRestart")
                        startVpnService()
                    }
                }
            }
        }
    }

    @Volatile
    private var lastCoreDelayPersistElapsedMs: Long = 0L

    /** Applies real end-to-end delays and the active selected node reported by `libbox` `CommandGroup`. */
    fun applyLibboxOutboundStatus(
        selectedNodeId: String?,
        delaysByNodeId: Map<String, Int>,
    ) {
        if (_vpnState.value == VpnState.DISCONNECTED || _vpnState.value == VpnState.DISCONNECTING) {
            return
        }
        if (!selectedNodeId.isNullOrBlank()) {
            _coreSelectedNodeId.value = selectedNodeId
        }
        if (delaysByNodeId.isNotEmpty()) {
            val currentNodes = snapshot.value.nodes
            val cachedDelays = latencyCache.latencies.value
            val hasMissingLatency = currentNodes.any { node ->
                val realMs = delaysByNodeId[node.nodeId] ?: return@any false
                val prev = cachedDelays[node.nodeId] ?: node.latencyMs
                realMs > 0 && (prev == null || prev <= 0)
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (!hasMissingLatency &&
                lastCoreDelayPersistElapsedMs > 0L &&
                now - lastCoreDelayPersistElapsedMs < CORE_DELAY_PERSIST_COOLDOWN_MS
            ) {
                return
            }
            val hasMeaningfulChange = hasMissingLatency || currentNodes.any { node ->
                val realMs = delaysByNodeId[node.nodeId] ?: return@any false
                if (realMs <= 0) return@any false
                val prev = cachedDelays[node.nodeId] ?: node.latencyMs
                prev == null || prev <= 0 || kotlin.math.abs(realMs - prev) >= maxOf(15, prev / 10)
            }
            if (!hasMeaningfulChange) return
            lastCoreDelayPersistElapsedMs = now
            // Persist real libbox delays into the lightweight unencrypted sidecar cache
            // so we never trigger Keystore AES-GCM encryption or Compose root recomposition.
            latencyCache.updateAll(delaysByNodeId)
        }
    }

    fun updateVpnState(
        state: VpnState,
        connectedSince: Long? = null,
        errorMessage: String? = null,
    ) {
        _vpnState.value = state
        _connectedSinceMs.value = when (state) {
            VpnState.CONNECTED -> connectedSince?.takeIf { it > 0L } ?: _connectedSinceMs.value ?: System.currentTimeMillis()
            else -> null
        }
        if (state == VpnState.DISCONNECTED || state == VpnState.ERROR) {
            _coreSelectedNodeId.value = null
        }
        lifecycleLog.record("vpn_state", "${state.name}${errorMessage?.let { ": $it" }.orEmpty()}")
        when {
            state == VpnState.ERROR && !errorMessage.isNullOrBlank() -> _statusBanner.value = errorMessage
            state == VpnState.CONNECTED -> _statusBanner.value = null
            state == VpnState.DISCONNECTED -> _statusBanner.value = null
        }
    }

    fun syncPersistedVpnState() {
        lifecycleLog.reloadFromDisk()
        val stateFile = File(context.filesDir, SereneVpnService.TILE_STATE_FILE)
        if (!stateFile.exists()) return
        val raw = runCatching { stateFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
        when {
            raw == SereneVpnService.STATE_CONNECTED && SereneVpnService.isTunnelProcessAlive(context) ->
                updateVpnState(VpnState.CONNECTED)
            raw == SereneVpnService.STATE_ERROR ->
                updateVpnState(VpnState.ERROR)
            else ->
                updateVpnState(VpnState.DISCONNECTED)
        }
    }

    fun activeRule(snap: SerenitySnapshot = snapshot.value): NodeGroupRule? =
        groupController.activeRule(snap)

    fun evaluateRule(rule: NodeGroupRule, snap: SerenitySnapshot = snapshot.value): GroupEvaluationResult =
        groupController.evaluateRule(rule, snap)

    fun activeGroupNodes(snap: SerenitySnapshot = snapshot.value): List<Node> =
        groupController.activeGroupNodes(snap)

    fun effectiveLatency(node: Node, live: Map<String, Int> = _liveLatencies.value): Int? =
        live[node.nodeId] ?: latencyCache.latencies.value[node.nodeId] ?: node.latencyMs

    fun activeNode(
        snap: SerenitySnapshot = snapshot.value,
        live: Map<String, Int> = _liveLatencies.value,
        currentNodeId: String? = _coreSelectedNodeId.value,
        cached: Map<String, Int> = latencyCache.latencies.value,
    ): Node? {
        if (snap.nodes.isEmpty()) return null
        if (snap.globalSelectionMode == SelectionMode.MANUAL && snap.manualNodeId != null) {
            snap.nodes.firstOrNull { it.nodeId == snap.manualNodeId }?.let { return it }
        }
        val pool = activeGroupNodes(snap)
        if (pool.isEmpty()) return null
        if (!currentNodeId.isNullOrBlank()) {
            pool.firstOrNull { it.nodeId == currentNodeId }?.let { return it }
        }
        return com.serenity.vpn.data.LibboxRealDelayTester.selectWithTolerance(
            currentNodeId = currentNodeId,
            candidates = pool,
            latencyProvider = { live[it.nodeId] ?: cached[it.nodeId] ?: it.latencyMs },
        )
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        scope.launch {
            store.update { it.copy(settings = transform(it.settings)) }
        }
    }

    fun setRouteMode(mode: RouteMode) = updateTunnelSetting { it.copy(routeMode = mode) }
    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }
    fun setThemePreset(preset: com.serenity.vpn.core.model.ThemePreset) = updateSettings { it.copy(themePreset = preset) }
    fun setLanguage(lang: AppLanguage) {
        scope.launch(Dispatchers.IO) {
            persistAppLanguage(context, lang)
        }
        updateSettings { it.copy(language = lang) }
    }
    fun setIpv6Mode(mode: Ipv6Mode) = updateTunnelSetting { it.copy(ipv6Mode = mode) }
    fun setTunMtu(mtu: Int) = updateTunnelSetting { it.copy(tunMtu = mtu) }
    fun toggleFakeIp() = updateTunnelSetting { it.copy(fakeIpEnabled = !it.fakeIpEnabled) }
    fun toggleLiquidGlass() = updateTunnelSetting { it.copy(liquidGlassEnabled = !it.liquidGlassEnabled) }
    fun toggleAntiQuic() = updateTunnelSetting { it.copy(antiQuicEnabled = !it.antiQuicEnabled) }
    fun toggleTlsFragment() = updateTunnelSetting { it.copy(tlsFragmentEnabled = !it.tlsFragmentEnabled) }
    fun setTunStack(stack: com.serenity.vpn.core.model.TunStack) = updateTunnelSetting { it.copy(tunStack = stack) }
    fun toggleEndpointIndependentNat() = updateTunnelSetting { it.copy(endpointIndependentNat = !it.endpointIndependentNat) }
    fun toggleStrictRoute() = updateTunnelSetting { it.copy(strictRouteEnabled = !it.strictRouteEnabled) }
    fun toggleAutoCellularMtu() = updateTunnelSetting { it.copy(autoCellularMtuEnabled = !it.autoCellularMtuEnabled) }
    fun toggleDiagnosticsApi() = updateTunnelSetting { it.copy(diagnosticsApiEnabled = !it.diagnosticsApiEnabled) }
    fun toggleHevTunnel() = updateTunnelSetting { it.copy(hevTunnelEnabled = !it.hevTunnelEnabled) }
    fun setPerAppMode(mode: com.serenity.vpn.core.model.PerAppMode) = updateTunnelSetting { it.copy(perAppMode = mode) }
    fun setCustomRouteRules(rules: List<com.serenity.vpn.core.model.CustomRouteRule>) =
        updateTunnelSetting { it.copy(customRouteRules = rules) }
    fun toggleLanSharing() = updateTunnelSetting { s ->
        val nextEnabled = !s.lanSharingEnabled
        val nextUser = s.lanSharingUser.ifBlank { com.serenity.vpn.core.config.LanSharingHelper.DEFAULT_USER }
        val nextPassword = s.lanSharingPassword.ifBlank {
            com.serenity.vpn.core.config.LanSharingHelper.generatePassword()
        }
        s.copy(
            lanSharingEnabled = nextEnabled,
            lanSharingUser = nextUser,
            lanSharingPassword = nextPassword,
        )
    }
    fun regenerateLanSharingPassword() = updateTunnelSetting { s ->
        s.copy(
            lanSharingUser = s.lanSharingUser.ifBlank { com.serenity.vpn.core.config.LanSharingHelper.DEFAULT_USER },
            lanSharingPassword = com.serenity.vpn.core.config.LanSharingHelper.generatePassword(),
        )
    }
    fun importBypassPackages(packages: Set<String>) = groupController.importBypassPackages(packages)
    fun exportFullBackupJson(): String = backupController.exportFullBackupJson()
    fun importFullBackupJson(rawJson: String): Result<SerenitySnapshot> = backupController.importFullBackupJson(rawJson)
    fun toggleAutoConnect() = updateSettings { it.copy(autoConnectOnLaunch = !it.autoConnectOnLaunch) }
    fun setAutoLatencyCheckMinutes(minutes: Int) = updateSettings { it.copy(autoLatencyCheckMinutes = minutes.coerceAtLeast(0)) }
    fun updateDisplaySettings(display: com.serenity.vpn.core.model.NodeDisplaySettings) =
        updateSettings { it.copy(display = display) }
    fun updateUiSettings(ui: com.serenity.vpn.core.model.UiCustomizationSettings) =
        updateSettings { it.copy(ui = ui) }

    private fun scheduleDebouncedTunnelRestart() {
        tunnelRestartJob?.cancel()
        tunnelRestartJob = scope.launch {
            delay(TUNNEL_SETTING_DEBOUNCE_MS)
            if (_vpnState.value == VpnState.CONNECTED) {
                startVpnService()
            }
        }
    }

    private fun updateTunnelSetting(transform: (AppSettings) -> AppSettings) {
        scope.launch {
            store.update { it.copy(settings = transform(it.settings)) }
            if (_vpnState.value == VpnState.CONNECTED) {
                scheduleDebouncedTunnelRestart()
            }
        }
    }

    private fun buildConfigNodes(snap: SerenitySnapshot, evalNodes: List<Node>): List<Node> =
        SerenityVpnLauncher.buildConfigNodes(snap, evalNodes)

    private fun resolveRunningTag(
        nodeId: String,
        snap: SerenitySnapshot,
        evalNodes: List<Node>,
        activeTag: String,
    ): String? = SerenityVpnLauncher.resolveRunningTag(context.filesDir, nodeId, snap, evalNodes, activeTag)

    fun setSelectionMode(mode: SelectionMode) {
        selectionActionJob?.cancel()
        selectionActionJob = scope.launch {
            val prevSnap = snapshot.value
            val fallbackManualId = if (mode == SelectionMode.MANUAL && prevSnap.manualNodeId == null) {
                _coreSelectedNodeId.value ?: activeNode(prevSnap)?.nodeId
            } else {
                prevSnap.manualNodeId
            }
            store.update {
                it.copy(
                    globalSelectionMode = mode,
                    manualNodeId = if (mode == SelectionMode.MANUAL) fallbackManualId else it.manualNodeId,
                )
            }
            if (mode == SelectionMode.AUTO_URLTEST) {
                _coreSelectedNodeId.value = null
            }
            if (_vpnState.value == VpnState.CONNECTED) {
                val snap = snapshot.value
                val rule = activeRule(snap)
                val activeTag = rule?.id ?: "auto_all"
                val evalNodes = if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
                val effectiveManualId = snap.manualNodeId ?: fallbackManualId
                val targetTag = if (mode == SelectionMode.MANUAL) {
                    effectiveManualId?.let { id ->
                        resolveRunningTag(id, snap, evalNodes, activeTag)
                    }
                } else {
                    activeTag
                }
                if (!targetTag.isNullOrBlank()) {
                    val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        coreBridge.selectOutbound("proxy", targetTag)
                    }
                    if (snapshot.value.globalSelectionMode != mode) return@launch
                    if (result.isFailure) {
                        lifecycleLog.record("mode_fallback", "restart_for:$targetTag")
                        startVpnService()
                    } else if (mode == SelectionMode.MANUAL && effectiveManualId != null) {
                        _coreSelectedNodeId.value = effectiveManualId
                    } else if (mode == SelectionMode.AUTO_URLTEST) {
                        val ok = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            com.serenity.vpn.data.LibboxRealDelayTester.testActiveGroupIfConnected(activeTag)
                        }
                        lifecycleLog.record("auto_mode_urltest", "$activeTag:${if (ok) "ok" else "skip"}")
                    }
                } else {
                    startVpnService()
                }
            }
        }
    }

    fun selectManualNode(nodeId: String) {
        selectionActionJob?.cancel()
        selectionActionJob = scope.launch {
            val snap = snapshot.value
            val rule = activeRule(snap)
            val activeTag = rule?.id ?: "auto_all"
            val evalNodes = if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
            val safeTag = resolveRunningTag(nodeId, snap, evalNodes, activeTag)
            store.update { it.copy(globalSelectionMode = SelectionMode.MANUAL, manualNodeId = nodeId) }
            if (_vpnState.value == VpnState.CONNECTED) {
                if (!safeTag.isNullOrBlank()) {
                    val res = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        coreBridge.selectOutbound("proxy", safeTag)
                    }
                    if (snapshot.value.manualNodeId != nodeId || snapshot.value.globalSelectionMode != SelectionMode.MANUAL) {
                        return@launch
                    }
                    if (res.isSuccess) {
                        _coreSelectedNodeId.value = nodeId
                        lifecycleLog.record("manual_select", safeTag)
                    } else {
                        lifecycleLog.record("select_fallback", "restart_for:$safeTag")
                        startVpnService()
                    }
                } else {
                    lifecycleLog.record("select_fallback", "missing_tag:$nodeId")
                    startVpnService()
                }
            }
        }
    }

    fun pinGroup(groupId: String?) = groupController.pinGroup(groupId)
    fun saveGroup(rule: NodeGroupRule) = groupController.saveGroup(rule)
    fun deleteGroup(groupId: String) = groupController.deleteGroup(groupId)
    fun toggleBypassPackage(pkg: String) = groupController.toggleBypassPackage(pkg)
    fun applyRussianBypassPreset() = groupController.applyRussianBypassPreset()

    fun importSubscription(titleInput: String, urlOrPayload: String) =
        subscriptionController.importSubscription(titleInput, urlOrPayload)

    fun refreshSubscription(sub: Subscription) =
        subscriptionController.refreshSubscription(sub)

    fun pingActiveGroupNodes() {
        pingNodes(activeGroupNodes(snapshot.value))
    }

    /**
     * Battery- and DPI-friendly periodic probe: refreshes only the top fastest alive
     * (plus untested) nodes instead of sweeping the entire pool.
     */
    fun pingSmartKeepTop() {
        val snap = snapshot.value
        val pool = activeGroupNodes(snap)
        val targets = NodeLatencyTester.selectSmartKeepTopNodes(
            nodes = pool,
            latencyProvider = { effectiveLatency(it) },
        )
        if (targets.isNotEmpty()) {
            pingNodes(targets)
        }
    }

    fun pingNodes(targetNodes: List<Node>? = null) {
        val currentNodes = (targetNodes ?: activeGroupNodes(snapshot.value)).distinctBy { it.nodeId }
        if (currentNodes.isEmpty()) return
        latencyJob?.cancel()
        val total = currentNodes.size
        var currentJob: Job? = null
        currentJob = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            _isTestingLatency.value = true
            _pingProgress.value = 0 to total
            _liveLatencies.value = emptyMap()
            try {
                var lastEmitNs = 0L
                val results = NodeLatencyTester.measureAll(
                    context = context,
                    nodes = currentNodes,
                    onProgress = { partial ->
                        if (latencyJob === currentJob) {
                            val nowNs = System.nanoTime()
                            if (partial.size >= total || lastEmitNs == 0L || (nowNs - lastEmitNs) >= PING_PROGRESS_THROTTLE_NS) {
                                lastEmitNs = nowNs
                                _liveLatencies.value = partial
                                _pingProgress.value = partial.size to total
                            }
                        }
                    },
                )
                // Tier 2: When tunnel is active, trigger real in-tunnel urlTest via libbox
                // and verify sustained live download speed (no throttling/drop) on the active node.
                var activeSpeedVerdict: Pair<String, com.serenity.vpn.data.DynamicTopValidator.SpeedVerdict>? = null
                if (_vpnState.value == VpnState.CONNECTED) {
                    val activeTag = activeRule(snapshot.value)?.id ?: "auto_all"
                    val ok = com.serenity.vpn.data.LibboxRealDelayTester.testActiveGroupIfConnected(activeTag)
                    lifecycleLog.record("urltest", "$activeTag:${if (ok) "ok" else "skip"}")
                    val targetId = _coreSelectedNodeId.value ?: activeNode(snapshot.value)?.nodeId
                    if (targetId != null) {
                        val verdict = com.serenity.vpn.data.DynamicTopValidator.probeActiveTunnelSpeed()
                        if (verdict != null) {
                            activeSpeedVerdict = targetId to verdict
                            lifecycleLog.record(
                                "speed_probe",
                                "kbps=${verdict.throughputKbps} ok=${verdict.stabilityPassed} drop=${verdict.dropDetected}",
                            )
                        }
                    }
                }
                val freshPositive = LinkedHashMap<String, Int>()
                val deadOrMissing = HashSet<String>()
                for ((id, ms) in results) {
                    if (ms > 0) freshPositive[id] = ms else deadOrMissing.add(id)
                }
                if (activeSpeedVerdict?.second?.stabilityPassed == true) {
                    deadOrMissing.remove(activeSpeedVerdict.first)
                }
                if (deadOrMissing.isNotEmpty()) latencyCache.removeKeys(deadOrMissing)
                if (freshPositive.isNotEmpty()) latencyCache.updateAll(freshPositive)
                store.update { snap ->
                    val withLatencies = snap.copy(
                        nodes = snap.nodes.map { node ->
                            val nextLatency = if (results.containsKey(node.nodeId)) {
                                results[node.nodeId]
                            } else {
                                node.latencyMs
                            }
                            if (activeSpeedVerdict?.first == node.nodeId) {
                                val v = activeSpeedVerdict.second
                                val resolvedLatency = if (v.stabilityPassed && (nextLatency == null || nextLatency <= 0)) {
                                    node.latencyMs?.takeIf { it > 0 } ?: nextLatency
                                } else {
                                    nextLatency
                                }
                                node.copy(
                                    latencyMs = resolvedLatency,
                                    throughputKbps = v.throughputKbps,
                                    stabilityPassed = v.stabilityPassed,
                                )
                            } else if (nextLatency != node.latencyMs) {
                                node.copy(latencyMs = nextLatency)
                            } else {
                                node
                            }
                        },
                    )
                    val (rebuiltSnap, rebuiltCount) = DynamicGroupRefresher.rebuildDueInSnapshot(withLatencies)
                    if (rebuiltCount > 0) {
                        lifecycleLog.record("dynamic_rebuild", "count=$rebuiltCount")
                    }
                    rebuiltSnap
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _statusBanner.value = t.message?.takeIf { it.isNotBlank() }
            } finally {
                if (latencyJob === currentJob) {
                    _isTestingLatency.value = false
                    _pingProgress.value = null
                    _liveLatencies.value = emptyMap()
                }
            }
        }
        latencyJob = currentJob
        currentJob.start()
    }

    fun toggleSubHwid(subId: String) {
        scope.launch {
            store.update { snap ->
                snap.copy(
                    subscriptions = snap.subscriptions.map {
                        if (it.id == subId) it.copy(sendHwidEnabled = !it.sendHwidEnabled) else it
                    },
                )
            }
        }
    }

    fun toggleSubRouting(subId: String) {
        scope.launch {
            store.update { snap ->
                snap.copy(
                    subscriptions = snap.subscriptions.map {
                        if (it.id == subId) it.copy(useProviderRouting = !it.useProviderRouting) else it
                    },
                )
            }
        }
    }

    fun updateSubscription(subId: String, title: String, url: String) {
        val cleanTitle = title.trim()
        val cleanUrl = url.trim()
        if (cleanTitle.isEmpty()) return
        val hasValidUrl = cleanUrl.isNotBlank() && (
            cleanUrl.startsWith("http://", ignoreCase = true) ||
                cleanUrl.startsWith("https://", ignoreCase = true)
            )
        scope.launch {
            store.update { snap ->
                snap.copy(
                    subscriptions = snap.subscriptions.map { sub ->
                        if (sub.id == subId) {
                            sub.copy(
                                title = cleanTitle,
                                url = if (sub.url.isNotBlank() && hasValidUrl) cleanUrl else sub.url,
                            )
                        } else {
                            sub
                        }
                    },
                )
            }
            lifecycleLog.record("sub_edited", cleanTitle)
        }
    }

    fun refreshAllSubscriptions() =
        subscriptionController.refreshAllSubscriptions(snapshot.value)

    fun deleteSubscription(subId: String) =
        subscriptionController.deleteSubscription(subId)

    fun startVpnService() {
        val snap = snapshot.value
        if (snap.nodes.isEmpty()) {
            _statusBanner.value = loc().getString(R.string.status_no_subs)
            return
        }
        if (!coreBridge.isAvailable) {
            _vpnState.value = VpnState.ERROR
            _statusBanner.value = loc().getString(R.string.vpn_core_missing)
            return
        }
        startVpnJob?.cancel()
        rulesRefreshJob?.cancel()
        selectionActionJob?.cancel()
        tunnelRestartJob?.cancel()
        networkRuleSwitchJob?.cancel()
        startVpnJob = scope.launch {
            val currentSnap = snapshot.value
            val rule = activeRule(currentSnap)
            val evalNodes = if (rule != null) evaluateRule(rule, currentSnap).matched else currentSnap.nodes
            if (currentSnap.globalSelectionMode == SelectionMode.AUTO_URLTEST) {
                _coreSelectedNodeId.value = null
            }
            _vpnState.value = VpnState.CONNECTING
            val started = SerenityVpnLauncher.prepareAndStart(
                context = context,
                store = store,
                snap = currentSnap,
                rule = rule,
                evalNodes = evalNodes,
                label = notificationNodeLabel(currentSnap),
                networkKind = _networkKind.value,
                cachedLatencies = latencyCache.latencies.value,
            )
            if (started.isFailure) {
                _vpnState.value = VpnState.ERROR
                _statusBanner.value = started.exceptionOrNull()?.message
                return@launch
            }
            val launchedJob = startVpnJob
            rulesRefreshJob = scope.launch(Dispatchers.IO) {
                val updatedCount = SerenityVpnLauncher.refreshRulesInBackground(context.filesDir, context)
                if (updatedCount > 0) {
                    lifecycleLog.record("rules_updated", "count=$updatedCount")
                    scope.launch {
                        if (startVpnJob === launchedJob && _vpnState.value == VpnState.CONNECTED) {
                            lifecycleLog.record("rules_hot_reload", "reloading_tunnel")
                            startVpnService()
                        }
                    }
                }
            }
        }
    }

    fun stopVpnService() {
        startVpnJob?.cancel()
        rulesRefreshJob?.cancel()
        selectionActionJob?.cancel()
        tunnelRestartJob?.cancel()
        networkRuleSwitchJob?.cancel()
        _vpnState.value = VpnState.DISCONNECTING
        if (SerenityVpnLauncher.sendStopIntent(context).isFailure) {
            _vpnState.value = VpnState.DISCONNECTED
        }
    }

    /**
     * Builds the foreground VPN notification subtitle using the server's country flag emoji
     * and the display-filtered title from [NodeDisplayFormatter] (never the raw unfiltered name).
     */
    fun notificationNodeLabel(
        snap: SerenitySnapshot = snapshot.value,
        live: Map<String, Int> = _liveLatencies.value,
        currentNodeId: String? = _coreSelectedNodeId.value,
    ): String {
        val chosen = activeNode(snap, live, currentNodeId = currentNodeId)
        return SerenityVpnLauncher.formatNotificationNodeLabel(loc(), snap, chosen, chosen?.let { effectiveLatency(it, live) })
    }

    fun activeNodeLabel(
        snap: SerenitySnapshot = snapshot.value,
        live: Map<String, Int> = _liveLatencies.value,
        currentNodeId: String? = _coreSelectedNodeId.value,
    ): String {
        val chosen = activeNode(snap, live, currentNodeId = currentNodeId)
        return SerenityVpnLauncher.formatActiveNodeLabel(loc(), snap, activeRule(snap)?.name, chosen, chosen?.let { effectiveLatency(it, live) })
    }

    companion object {
        private const val TUNNEL_SETTING_DEBOUNCE_MS = 450L
        private const val CORE_DELAY_PERSIST_COOLDOWN_MS = 30_000L
        // 320ms keeps the spring-interpolated progress pill fluid at 120fps while
        // cutting full-tree recompositions during ping sweeps in half.
        private const val PING_PROGRESS_THROTTLE_NS = 320_000_000L
    }
}
