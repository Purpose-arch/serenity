package com.serenity.vpn.ui.state

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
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
import com.serenity.vpn.core.parser.SubscriptionParser
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.GroupEvaluationResult
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.data.NodeLatencyTester
import com.serenity.vpn.data.RussianBypassPresets
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.data.SubscriptionFetcher
import com.serenity.vpn.ui.i18n.localizedFor
import com.serenity.vpn.ui.i18n.persistAppLanguage
import com.serenity.vpn.vpn.LibboxBridgeLoader
import com.serenity.vpn.vpn.SereneVpnService
import com.serenity.vpn.vpn.VpnCoreBridge
import com.serenity.vpn.vpn.VpnLifecycleLog
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private var startVpnJob: Job? = null

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private fun loc() = context.localizedFor(snapshot.value.settings.language)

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
            if (prevRuleId != nextRuleId && snapshot.value.pinnedGroupId == null) {
                networkRuleSwitchJob?.cancel()
                networkRuleSwitchJob = scope.launch {
                    kotlinx.coroutines.delay(2_500L)
                    if (_vpnState.value == VpnState.CONNECTED && activeRule(snapshot.value)?.id == nextRuleId) {
                        lifecycleLog.record("rule_auto_switch", "${prevRuleId ?: "all"}->${nextRuleId ?: "all"}")
                        startVpnService()
                    }
                }
            }
        }
    }

    /** Applies real end-to-end delays and the active selected node reported by `libbox` `CommandGroup`. */
    fun applyLibboxOutboundStatus(
        selectedNodeId: String?,
        delaysByNodeId: Map<String, Int>,
    ) {
        if (!selectedNodeId.isNullOrBlank()) {
            _coreSelectedNodeId.value = selectedNodeId
        }
        if (delaysByNodeId.isNotEmpty()) {
            val currentNodes = snapshot.value.nodes
            val hasMeaningfulChange = currentNodes.any { node ->
                val realMs = delaysByNodeId[node.nodeId] ?: return@any false
                if (realMs <= 0) return@any false
                val prev = node.latencyMs
                prev == null || prev <= 0 || kotlin.math.abs(realMs - prev) >= maxOf(15, prev / 10)
            }
            if (!hasMeaningfulChange) return
            scope.launch {
                store.update { snap ->
                    val updatedNodes = snap.nodes.map { node ->
                        val realMs = delaysByNodeId[node.nodeId]
                        if (realMs != null && realMs > 0) {
                            val prev = node.latencyMs
                            if (prev == null || prev <= 0 || kotlin.math.abs(realMs - prev) >= maxOf(15, prev / 10)) {
                                node.copy(latencyMs = realMs)
                            } else {
                                node
                            }
                        } else {
                            node
                        }
                    }
                    snap.copy(nodes = updatedNodes)
                }
            }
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
        NodeGroupEngine.selectActiveRule(
            rules = snap.groups,
            networkKind = _networkKind.value,
            pinnedRuleId = snap.pinnedGroupId,
        )

    fun evaluateRule(rule: NodeGroupRule, snap: SerenitySnapshot = snapshot.value): GroupEvaluationResult =
        NodeGroupEngine.evaluate(CompiledNodeGroupRule(rule), snap.nodes, enableFallback = true)

    fun activeGroupNodes(snap: SerenitySnapshot = snapshot.value): List<Node> {
        val rule = activeRule(snap)
        return if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
    }

    fun effectiveLatency(node: Node, live: Map<String, Int> = _liveLatencies.value): Int? =
        live[node.nodeId] ?: node.latencyMs

    fun activeNode(
        snap: SerenitySnapshot = snapshot.value,
        live: Map<String, Int> = _liveLatencies.value,
        currentNodeId: String? = null,
    ): Node? {
        if (snap.nodes.isEmpty()) return null
        if (snap.globalSelectionMode == SelectionMode.MANUAL && snap.manualNodeId != null) {
            snap.nodes.firstOrNull { it.nodeId == snap.manualNodeId }?.let { return it }
        }
        val pool = activeGroupNodes(snap)
        if (pool.isEmpty()) return null
        return com.serenity.vpn.data.LibboxRealDelayTester.selectWithTolerance(
            currentNodeId = currentNodeId,
            candidates = pool,
            latencyProvider = { effectiveLatency(it, live) },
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
        persistAppLanguage(context, lang)
        updateSettings { it.copy(language = lang) }
    }
    fun setIpv6Mode(mode: Ipv6Mode) = updateTunnelSetting { it.copy(ipv6Mode = mode) }
    fun setTunMtu(mtu: Int) = updateTunnelSetting { it.copy(tunMtu = mtu) }
    fun toggleFakeIp() = updateTunnelSetting { it.copy(fakeIpEnabled = !it.fakeIpEnabled) }
    fun toggleAntiQuic() = updateTunnelSetting { it.copy(antiQuicEnabled = !it.antiQuicEnabled) }
    fun toggleTlsFragment() = updateTunnelSetting { it.copy(tlsFragmentEnabled = !it.tlsFragmentEnabled) }
    fun toggleAutoConnect() = updateSettings { it.copy(autoConnectOnLaunch = !it.autoConnectOnLaunch) }
    fun setAutoLatencyCheckMinutes(minutes: Int) = updateSettings { it.copy(autoLatencyCheckMinutes = minutes.coerceAtLeast(0)) }
    fun updateDisplaySettings(display: com.serenity.vpn.core.model.NodeDisplaySettings) =
        updateSettings { it.copy(display = display) }

    private fun updateTunnelSetting(transform: (AppSettings) -> AppSettings) {
        scope.launch {
            store.update { it.copy(settings = transform(it.settings)) }
            if (_vpnState.value == VpnState.CONNECTED) {
                startVpnService()
            }
        }
    }

    private fun buildConfigNodes(snap: SerenitySnapshot, evalNodes: List<Node>): List<Node> =
        SerenityVpnLauncher.buildConfigNodes(snap, evalNodes)

    fun setSelectionMode(mode: SelectionMode) {
        scope.launch {
            store.update { it.copy(globalSelectionMode = mode) }
            if (_vpnState.value == VpnState.CONNECTED) {
                val snap = snapshot.value
                val rule = activeRule(snap)
                val activeTag = rule?.id ?: "auto_all"
                val evalNodes = if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
                val targetTag = if (mode == SelectionMode.MANUAL) {
                    snap.manualNodeId?.let { id ->
                        SingBoxConfigGenerator.resolveOutboundTags(buildConfigNodes(snap, evalNodes), activeTag)[id]
                    }
                } else {
                    activeTag
                }
                if (!targetTag.isNullOrBlank()) {
                    launch(Dispatchers.IO) {
                        if (coreBridge.selectOutbound("proxy", targetTag).isFailure) {
                            lifecycleLog.record("mode_fallback", "restart_for:$targetTag")
                            startVpnService()
                        } else if (mode == SelectionMode.AUTO_URLTEST) {
                            val ok = com.serenity.vpn.data.LibboxRealDelayTester.testActiveGroupIfConnected(activeTag)
                            lifecycleLog.record("auto_mode_urltest", "$activeTag:${if (ok) "ok" else "skip"}")
                        }
                    }
                } else {
                    startVpnService()
                }
            }
        }
    }

    fun selectManualNode(nodeId: String) {
        scope.launch {
            val snap = snapshot.value
            val rule = activeRule(snap)
            val activeTag = rule?.id ?: "auto_all"
            val evalNodes = if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
            val safeTag = SingBoxConfigGenerator.resolveOutboundTags(buildConfigNodes(snap, evalNodes), activeTag)[nodeId]
            store.update { it.copy(globalSelectionMode = SelectionMode.MANUAL, manualNodeId = nodeId) }
            if (_vpnState.value == VpnState.CONNECTED) {
                if (!safeTag.isNullOrBlank()) {
                    launch(Dispatchers.IO) {
                        val res = coreBridge.selectOutbound("proxy", safeTag)
                        if (res.isSuccess) {
                            _coreSelectedNodeId.value = nodeId
                            lifecycleLog.record("manual_select", safeTag)
                        } else {
                            lifecycleLog.record("select_fallback", "restart_for:$safeTag")
                            startVpnService()
                        }
                    }
                } else {
                    lifecycleLog.record("select_fallback", "missing_tag:$nodeId")
                    startVpnService()
                }
            }
        }
    }

    fun pinGroup(groupId: String?) {
        scope.launch {
            store.update { it.copy(pinnedGroupId = groupId) }
            if (_vpnState.value == VpnState.CONNECTED) {
                startVpnService()
            }
        }
    }

    fun saveGroup(rule: NodeGroupRule) {
        scope.launch {
            store.update { snap ->
                val resolved = DynamicGroupRefresher.rebuildRule(rule, snap.nodes)
                val exists = snap.groups.any { it.id == resolved.id }
                val updated = if (exists) {
                    snap.groups.map { if (it.id == resolved.id) resolved else it }
                } else {
                    snap.groups + resolved.copy(sortOrder = snap.groups.size)
                }
                snap.copy(groups = updated)
            }
        }
    }

    fun deleteGroup(groupId: String) {
        scope.launch {
            store.update { snap ->
                snap.copy(
                    groups = snap.groups.filterNot { it.id == groupId },
                    pinnedGroupId = snap.pinnedGroupId?.takeIf { it != groupId },
                )
            }
        }
    }

    fun toggleBypassPackage(pkg: String) {
        scope.launch {
            store.update { snap ->
                val next = snap.bypassPackages.toMutableSet()
                if (!next.add(pkg)) next.remove(pkg)
                snap.copy(bypassPackages = next)
            }
            if (_vpnState.value == VpnState.CONNECTED) {
                startVpnService()
            }
        }
    }

    fun applyRussianBypassPreset() {
        scope.launch {
            store.update { snap ->
                snap.copy(bypassPackages = snap.bypassPackages + RussianBypassPresets.DEFAULT_PACKAGES)
            }
            _statusBanner.value = loc().getString(R.string.banner_preset_added)
            if (_vpnState.value == VpnState.CONNECTED) {
                startVpnService()
            }
        }
    }

    fun importSubscription(titleInput: String, urlOrPayload: String) {
        val trimmed = urlOrPayload.trim()
        if (trimmed.isEmpty()) return
        scope.launch {
            _isBusy.value = true
            try {
                val subId = "sub_${UUID.randomUUID().toString().take(8)}"
                val isHttp = trimmed.startsWith("http://") || trimmed.startsWith("https://")
                val (body, headers) = if (isHttp) {
                    val res = SubscriptionFetcher.fetch(trimmed)
                    if (res.isFailure) {
                        val reason = res.exceptionOrNull()?.message ?: loc().getString(R.string.net_other)
                        _statusBanner.value = loc().getString(R.string.banner_fetch_error, reason)
                        return@launch
                    }
                    val ok = res.getOrThrow()
                    ok.body to ok.headers
                } else {
                    trimmed to emptyMap()
                }
                val parsed = SubscriptionParser.parse(body, subId, headers)
                if (parsed.nodes.isEmpty()) {
                    _statusBanner.value = loc().getString(R.string.banner_no_valid_nodes)
                    return@launch
                }
                val sub = Subscription(
                    id = subId,
                    title = titleInput.trim().ifBlank {
                        parsed.metadata.title ?: loc().getString(R.string.tab_subscriptions)
                    },
                    url = if (isHttp) trimmed else "",
                    nodeCount = parsed.nodes.size,
                    usedBytes = parsed.metadata.usedBytes,
                    totalBytes = parsed.metadata.totalBytes,
                    expireTimestampSec = parsed.metadata.expireTimestampSec,
                    updateIntervalHours = parsed.metadata.updateIntervalHours ?: 12,
                    updatedAtMillis = System.currentTimeMillis(),
                    requestsHwid = parsed.metadata.requestsHwid,
                    sendHwidEnabled = false,
                    hasProviderRouting = parsed.metadata.hasProviderRouting,
                    useProviderRouting = false,
                )
                store.update { snap ->
                    val mergedNodes = (snap.nodes + parsed.nodes).distinctBy { it.nodeId }
                    snap.copy(
                        subscriptions = snap.subscriptions + sub,
                        nodes = mergedNodes,
                    )
                }
                _statusBanner.value = if (parsed.skipped.isNotEmpty()) {
                    loc().getString(R.string.banner_nodes_added_skipped, parsed.nodes.size, parsed.skipped.size)
                } else {
                    loc().getString(R.string.banner_nodes_added, parsed.nodes.size)
                }
                pingNodes()
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshSubscription(sub: Subscription) {
        if (sub.url.isBlank()) return
        scope.launch {
            _isBusy.value = true
            try {
                val hwid = if (sub.sendHwidEnabled) {
                    Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                } else null
                val res = SubscriptionFetcher.fetch(sub.url, sub.sendHwidEnabled, hwid)
                if (res.isFailure) {
                    _statusBanner.value = loc().getString(
                        R.string.banner_refresh_error,
                        res.exceptionOrNull()?.message.orEmpty(),
                    )
                    return@launch
                }
                val ok = res.getOrThrow()
                val parsed = SubscriptionParser.parse(ok.body, sub.id, ok.headers)
                if (parsed.nodes.isEmpty()) {
                    _statusBanner.value = loc().getString(R.string.banner_refresh_empty)
                    return@launch
                }
                store.update { snap ->
                    val currentSub = snap.subscriptions.firstOrNull { it.id == sub.id }
                        ?: return@update snap
                    val updatedSub = currentSub.copy(
                        nodeCount = parsed.nodes.size,
                        usedBytes = parsed.metadata.usedBytes ?: currentSub.usedBytes,
                        totalBytes = parsed.metadata.totalBytes ?: currentSub.totalBytes,
                        expireTimestampSec = parsed.metadata.expireTimestampSec ?: currentSub.expireTimestampSec,
                        updatedAtMillis = System.currentTimeMillis(),
                        requestsHwid = parsed.metadata.requestsHwid || currentSub.requestsHwid,
                        hasProviderRouting = parsed.metadata.hasProviderRouting || currentSub.hasProviderRouting,
                    )
                    val mergedNodes = (snap.nodes.filterNot { it.subscriptionId == sub.id } + parsed.nodes)
                        .distinctBy { it.nodeId }
                    snap.copy(
                        subscriptions = snap.subscriptions.map { if (it.id == sub.id) updatedSub else it },
                        nodes = mergedNodes,
                    )
                }
                _statusBanner.value = loc().getString(R.string.banner_refresh_done, parsed.nodes.size)
                pingNodes()
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun pingActiveGroupNodes() {
        pingNodes(activeGroupNodes(snapshot.value))
    }

    fun pingNodes(targetNodes: List<Node>? = null) {
        val currentNodes = (targetNodes ?: activeGroupNodes(snapshot.value)).distinctBy { it.nodeId }
        if (currentNodes.isEmpty()) return
        latencyJob?.cancel()
        val total = currentNodes.size
        var currentJob: Job? = null
        currentJob = scope.launch {
            _isTestingLatency.value = true
            _pingProgress.value = 0 to total
            _liveLatencies.value = emptyMap()
            try {
                val results = NodeLatencyTester.measureAll(
                    context = context,
                    nodes = currentNodes,
                    onProgress = { partial ->
                        if (latencyJob === currentJob) {
                            _liveLatencies.value = partial
                            _pingProgress.value = partial.size to total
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
                                node.copy(
                                    latencyMs = nextLatency,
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
        scope.launch {
            store.update { snap ->
                snap.copy(
                    subscriptions = snap.subscriptions.map { sub ->
                        if (sub.id == subId) {
                            sub.copy(
                                title = cleanTitle,
                                url = if (sub.url.isNotBlank() && cleanUrl.isNotBlank()) cleanUrl else sub.url,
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

    fun refreshAllSubscriptions() {
        val targets = snapshot.value.subscriptions.filter { it.url.isNotBlank() }
        if (targets.isEmpty() || _isBusy.value) return
        scope.launch {
            _isBusy.value = true
            var updatedTotal = 0
            var failedCount = 0
            try {
                val results = coroutineScope {
                    targets.map { sub ->
                        async(Dispatchers.IO) {
                            val hwid = if (sub.sendHwidEnabled) {
                                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                            } else null
                            val res = SubscriptionFetcher.fetch(sub.url, sub.sendHwidEnabled, hwid)
                            if (res.isFailure) {
                                lifecycleLog.record("sub_refresh_err", "${sub.title}: ${res.exceptionOrNull()?.message.orEmpty()}")
                                return@async null
                            }
                            val ok = res.getOrThrow()
                            val parsed = SubscriptionParser.parse(ok.body, sub.id, ok.headers)
                            if (parsed.nodes.isEmpty()) return@async null
                            sub to parsed
                        }
                    }.awaitAll()
                }
                val succeeded = results.filterNotNull()
                failedCount = results.size - succeeded.size
                updatedTotal = succeeded.sumOf { it.second.nodes.size }
                if (succeeded.isNotEmpty()) {
                    val nowMs = System.currentTimeMillis()
                    val parsedById = succeeded.associate { (sub, parsed) -> sub.id to parsed }
                    val refreshedIds = parsedById.keys
                    store.update { snap ->
                        val updatedSubs = snap.subscriptions.map { currentSub ->
                            val parsed = parsedById[currentSub.id] ?: return@map currentSub
                            currentSub.copy(
                                nodeCount = parsed.nodes.size,
                                usedBytes = parsed.metadata.usedBytes ?: currentSub.usedBytes,
                                totalBytes = parsed.metadata.totalBytes ?: currentSub.totalBytes,
                                expireTimestampSec = parsed.metadata.expireTimestampSec ?: currentSub.expireTimestampSec,
                                updatedAtMillis = nowMs,
                                requestsHwid = parsed.metadata.requestsHwid || currentSub.requestsHwid,
                                hasProviderRouting = parsed.metadata.hasProviderRouting || currentSub.hasProviderRouting,
                            )
                        }
                        val retainedNodes = snap.nodes.filterNot { it.subscriptionId in refreshedIds }
                        val incomingNodes = succeeded.flatMap { it.second.nodes }
                        snap.copy(
                            subscriptions = updatedSubs,
                            nodes = (retainedNodes + incomingNodes).distinctBy { it.nodeId },
                        )
                    }
                }
                _statusBanner.value = loc().getString(R.string.banner_refresh_done, updatedTotal)
                lifecycleLog.record("sub_refresh_all", "nodes=$updatedTotal failed=$failedCount")
                if (updatedTotal > 0) pingNodes()
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deleteSubscription(subId: String) {
        scope.launch {
            store.update { snap ->
                val remainingNodes = snap.nodes.filterNot { it.subscriptionId == subId }
                if (remainingNodes.isEmpty()) {
                    latencyJob?.cancel()
                    _isTestingLatency.value = false
                    _pingProgress.value = null
                    _liveLatencies.value = emptyMap()
                }
                val remainingIds = remainingNodes.map { it.nodeId }.toSet()
                val prunedGroups = snap.groups.map { group ->
                    if (group.kind == com.serenity.vpn.core.model.GroupKind.DYNAMIC_TOP) {
                        group.copy(dynamicNodeIds = group.dynamicNodeIds.filter { it in remainingIds })
                    } else {
                        group
                    }
                }
                val keepManual = snap.manualNodeId != null && remainingNodes.any { it.nodeId == snap.manualNodeId }
                snap.copy(
                    subscriptions = snap.subscriptions.filterNot { it.id == subId },
                    nodes = remainingNodes,
                    groups = prunedGroups,
                    manualNodeId = if (keepManual) snap.manualNodeId else null,
                    globalSelectionMode = if (keepManual) snap.globalSelectionMode else SelectionMode.AUTO_URLTEST,
                )
            }
        }
    }

    fun startVpnService() {
        if (!coreBridge.isAvailable) {
            _vpnState.value = VpnState.ERROR
            _statusBanner.value = loc().getString(R.string.vpn_core_missing)
            return
        }
        startVpnJob?.cancel()
        startVpnJob = scope.launch {
            launch(Dispatchers.IO) {
                SerenityVpnLauncher.refreshRulesInBackground(context.filesDir)
            }
            val snap = snapshot.value
            val rule = activeRule(snap)
            val evalNodes = if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
            _vpnState.value = VpnState.CONNECTING
            val started = SerenityVpnLauncher.prepareAndStart(
                context = context,
                store = store,
                snap = snap,
                rule = rule,
                evalNodes = evalNodes,
                label = activeNodeLabel(snap),
            )
            if (started.isFailure) {
                _vpnState.value = VpnState.ERROR
                _statusBanner.value = started.exceptionOrNull()?.message
            }
        }
    }

    fun stopVpnService() {
        startVpnJob?.cancel()
        networkRuleSwitchJob?.cancel()
        _vpnState.value = VpnState.DISCONNECTING
        if (SerenityVpnLauncher.sendStopIntent(context).isFailure) {
            _vpnState.value = VpnState.DISCONNECTED
        }
    }

    fun activeNodeLabel(
        snap: SerenitySnapshot = snapshot.value,
        live: Map<String, Int> = _liveLatencies.value,
    ): String {
        val ctx = loc()
        val chosen = activeNode(snap, live)
        if (chosen != null) {
            val ms = effectiveLatency(chosen, live)
            val prefix = if (snap.globalSelectionMode == SelectionMode.MANUAL) {
                chosen.name
            } else {
                val rule = activeRule(snap)
                if (rule != null) "${rule.name} · ${chosen.name}" else chosen.name
            }
            return if (ms != null && ms > 0) {
                "$prefix · $ms ms"
            } else {
                prefix
            }
        }
        return if (snap.nodes.isNotEmpty()) {
            ctx.getString(R.string.status_auto_count, snap.nodes.size)
        } else {
            ctx.getString(R.string.status_no_subs)
        }
    }
}
