package com.serenity.vpn.vpn

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.serenity.vpn.R
import com.serenity.vpn.data.ActiveTunnelMeta
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.ui.i18n.localizedFor
import com.serenity.vpn.vpn.plugin.HevSocks5TunnelBridge
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.Json
import org.json.JSONObject

/**
 * Background `:bg` VpnService (`specialUse`):
 * - Immediate `startForeground()` (<5s OS deadline) with persistent ongoing notification
 * - Clean stop-before-start lifecycle to avoid hot-reload TUN fd races
 * - `START_STICKY` + `onTaskRemoved()` AlarmManager restart + [VpnWatchdogReceiver] heartbeat
 * - Timed `PARTIAL_WAKE_LOCK` during tunnel handshake / reconnect
 * - In-service [ConnectivityManager.NetworkCallback] for network changes when UI is closed
 * - [CrashLoopBreaker] (3 failures / 60s) and [VpnLifecycleLog] ring buffer
 */
class SereneVpnService : VpnService() {
    private val lifecycleLog by lazy {
        VpnLifecycleLog(backingFile = File(filesDir, VpnLifecycleLog.DEFAULT_FILE_NAME))
    }
    private val crashBreaker by lazy {
        CrashLoopBreaker(storageFile = File(filesDir, "crash_breaker.txt"))
    }
    private val coreBridgeLazy = lazy {
        LibboxBridgeLoader.createServiceBridge(
            vpnService = this,
            bypassPackagesProvider = { currentBypassPackages },
            onOutboundStatusUpdated = ::onLibboxOutboundStatus,
        )
    }
    private val coreBridge: VpnCoreBridge get() = coreBridgeLazy.value

    private val vpnExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "serenity-vpn-svc").apply { isDaemon = true }
    }
    private val startGeneration = AtomicInteger(0)
    private val lastDelaysBroadcastElapsedMs = AtomicLong(0L)
    private val lastBroadcastSelectedTag = java.util.concurrent.atomic.AtomicReference<String?>(null)

    @Volatile
    private var currentBypassPackages: List<String> = emptyList()

    @Volatile
    private var cachedNodeIdByTag: Map<String, String> = emptyMap()
    private val pendingOutboundStatus = java.util.concurrent.atomic.AtomicReference<Pair<String?, Map<String, Int>>?>(null)
    private val hevBridge by lazy { HevSocks5TunnelBridge() }
    @Volatile
    private var hevActive: Boolean = false
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var isRunning: Boolean = false
    private var screenReceiverRegistered: Boolean = false
    private var netCallbackRegistered: Boolean = false

    @Volatile
    private var lastPingCheckElapsedMs: Long = 0L

    @Volatile
    private var connectedSinceMs: Long = 0L

    @Volatile
    private var activeLabel: String = ""
    private var wakeLock: PowerManager.WakeLock? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    (coreBridge as? LibboxVpnCoreBridge)?.onScreenStateChanged(false)
                    lifecycleLog.record("SCREEN_OFF", "pause_urltest")
                }
                Intent.ACTION_SCREEN_ON -> {
                    (coreBridge as? LibboxVpnCoreBridge)?.onScreenStateChanged(true)
                    val now = SystemClock.elapsedRealtime()
                    val stale = now - lastPingCheckElapsedMs >= PING_STALE_MS
                    lifecycleLog.record("SCREEN_ON", if (stale) "resume_urltest" else "skip_fresh_cache")
                    if (stale) lastPingCheckElapsedMs = now
                }
            }
        }
    }

    private val lastNetworkHandle = AtomicLong(-1L)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return
            val caps = cm.getNetworkCapabilities(network)
            if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
            val best = AndroidNetworkHelper.findUnderlyingNetwork(cm) ?: network
            val handle = best.networkHandle
            val prev = lastNetworkHandle.getAndSet(handle)
            if (handle == prev) return
            lifecycleLog.record("NET_AVAILABLE")
            if (isRunning && prev != -1L) {
                (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
            }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && isRunning) {
                val cm = getSystemService(ConnectivityManager::class.java) ?: return
                val best = AndroidNetworkHelper.findUnderlyingNetwork(cm) ?: return
                val handle = best.networkHandle
                val prev = lastNetworkHandle.getAndSet(handle)
                if (handle != prev) {
                    lifecycleLog.record("NET_VALIDATED")
                    (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
                }
            }
        }

        override fun onLost(network: Network) {
            val lostHandle = network.networkHandle
            val wasActive = lastNetworkHandle.compareAndSet(lostHandle, -1L)
            lifecycleLog.record("NET_LOST")
            if (isRunning) {
                val cm = getSystemService(ConnectivityManager::class.java)
                val next = cm?.let { AndroidNetworkHelper.findUnderlyingNetwork(it) }
                if (next != null) {
                    val nextHandle = next.networkHandle
                    val prev = lastNetworkHandle.getAndSet(nextHandle)
                    if (nextHandle != prev) {
                        lifecycleLog.record("NET_FALLBACK")
                        (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
                    }
                } else if (wasActive) {
                    // Do not call resetNetwork() while temporarily offline — keep sockets alive
                    // so transient cell/Wi-Fi blips recover without dropping the tunnel.
                    lifecycleLog.record("NET_OFFLINE_HOLD")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerScreenReceiver()
        registerNetworkCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val locCtx = localizedFor()
        intent?.getStringExtra(EXTRA_ACTIVE_LABEL)?.takeIf { it.isNotBlank() }?.let {
            activeLabel = it
        }

        if (intent?.action == ACTION_STOP) {
            val stopGen = startGeneration.incrementAndGet()
            releaseHandshakeWakeLock()
            ensureForeground(locCtx.getString(R.string.status_disconnecting), isConnected = false)
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            vpnExecutor.execute {
                stopTunnel(broadcast = true)
                if (startGeneration.get() == stopGen) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelfResult(startId)
                }
            }
            return START_NOT_STICKY
        }

        ensureForeground(
            text = if (intent?.action == ACTION_RECONNECT) {
                locCtx.getString(R.string.vpn_notif_reconnecting)
            } else {
                locCtx.getString(R.string.status_connecting)
            },
            isConnected = false,
        )

        if (!coreBridge.isAvailable) {
            startGeneration.incrementAndGet()
            releaseHandshakeWakeLock()
            val msg = locCtx.getString(R.string.vpn_core_missing)
            lifecycleLog.record("CORE_MISSING", "libbox.aar not bundled")
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            VpnNotificationBuilder.showErrorNotification(this, locCtx, msg)
            broadcastState(STATE_ERROR, error = msg)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (crashBreaker.isTripped()) {
            startGeneration.incrementAndGet()
            releaseHandshakeWakeLock()
            val msg = locCtx.getString(R.string.vpn_notif_error)
            lifecycleLog.record("CRASH_BREAKER_OPEN")
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            VpnNotificationBuilder.showErrorNotification(this, locCtx, msg)
            broadcastState(STATE_ERROR, error = locCtx.getString(R.string.vpn_error_too_many_failures))
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val gen = startGeneration.incrementAndGet()
        val intentBypass = intent?.getStringArrayListExtra(EXTRA_BYPASS_PACKAGES).orEmpty()

        acquireHandshakeWakeLock()
        vpnExecutor.execute {
            runStartSequence(gen, startId, locCtx, intentBypass)
        }
        return START_STICKY
    }

    private fun runStartSequence(gen: Int, startId: Int, locCtx: Context, intentBypass: List<String>) {
        try {
            if (startGeneration.get() != gen) return
            val activeBundle = VpnConfigHelper.readActiveBundle(filesDir)
            val persistedMeta = activeBundle?.meta ?: readActiveTunnelMeta()
            cachedNodeIdByTag = persistedMeta?.nodeIdByTag.orEmpty()
            val bypass = when {
                persistedMeta != null -> persistedMeta.bypassPackages
                else -> readPersistedBypassPackages().takeIf { it.isNotEmpty() } ?: intentBypass
            }
            val metaLabel = persistedMeta?.activeLabel
            if (!metaLabel.isNullOrBlank()) {
                activeLabel = metaLabel
            }
            currentBypassPackages = bypass
            val configJson = activeBundle?.configJson ?: run {
                val configFile = File(filesDir, VpnConfigHelper.ACTIVE_CONFIG_FILE)
                runCatching {
                    if (configFile.exists()) configFile.readText(Charsets.UTF_8) else ""
                }.getOrDefault("")
            }
            val configSummary = inspectConfig(configJson)
            if (configJson.isBlank() || !configSummary.hasProxyOutbounds) {
                lifecycleLog.record("CONFIG_EMPTY")
                if (isRunning) stopTunnel(broadcast = false)
                VpnKeepAlive.setDesiredConnected(this, false)
                VpnKeepAlive.cancelWatchdog(this)
                VpnNotificationBuilder.showErrorNotification(this, locCtx, locCtx.getString(R.string.status_no_subs))
                broadcastState(STATE_ERROR, error = locCtx.getString(R.string.vpn_error_empty_config))
                if (startGeneration.get() == gen) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelfResult(startId)
                }
                return
            }

            val preflight = coreBridge.checkConfig(configJson)
            if (startGeneration.get() != gen) return
            if (preflight.isFailure) {
                val errMsg = preflight.exceptionOrNull()?.message ?: locCtx.getString(R.string.vpn_error_invalid_config)
                lifecycleLog.record("CONFIG_INVALID", errMsg)
                crashBreaker.recordFailure()
                if (isRunning) stopTunnel(broadcast = false)
                VpnKeepAlive.setDesiredConnected(this, false)
                VpnKeepAlive.cancelWatchdog(this)
                VpnNotificationBuilder.showErrorNotification(this, locCtx, errMsg)
                broadcastState(STATE_ERROR, error = errMsg)
                if (startGeneration.get() == gen) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelfResult(startId)
                }
                return
            }

            if (isRunning) {
                stopTunnel(broadcast = false)
            }

            VpnKeepAlive.setDesiredConnected(this, true)
            VpnKeepAlive.scheduleWatchdog(this)

            tunInterface?.close()
            tunInterface = null
            val useHev = persistedMeta?.hevTunnelEnabled == true && hevBridge.isAvailable
            val effectiveMtu = persistedMeta?.mtu?.takeIf { it in 1280..9000 } ?: configSummary.mtu
            val runtimeConfigJson = injectStrictPrivateDnsBypass(configJson)
            val startResult = coreBridge.start(runtimeConfigJson, -1)
            if (startResult.isFailure &&
                (runtimeConfigJson.contains("\"stack\":\"mixed\"") || runtimeConfigJson.contains("\"stack\":\"system\""))
            ) {
                val gvisorConfig = runtimeConfigJson
                    .replace("\"stack\":\"mixed\"", "\"stack\":\"gvisor\"")
                    .replace("\"stack\":\"system\"", "\"stack\":\"gvisor\"")
                lifecycleLog.record("TUN_FALLBACK_GVISOR", startResult.exceptionOrNull()?.message.orEmpty())
                coreBridge.start(gvisorConfig, -1).getOrThrow()
            } else {
                startResult.getOrThrow()
            }

            if (startGeneration.get() != gen) {
                stopTunnel(broadcast = false)
                return
            }

            if (useHev) {
                startHevTun(
                    mtu = effectiveMtu,
                    ipv6Enabled = persistedMeta?.ipv6Enabled == true,
                    bypass = bypass,
                )
            }

            if (startGeneration.get() != gen) {
                stopTunnel(broadcast = false)
                return
            }

            // Override any stale selection restored from cache.db so AUTO/MANUAL mode always matches the UI.
            val desiredProxyDefault = configSummary.proxyDefaultTag
            if (!desiredProxyDefault.isNullOrBlank()) {
                LibboxCommandHelper.selectOutboundSilent("proxy", desiredProxyDefault)
                    .onFailure { Log.w(LOG_TAG, "initial selector sync failed for $desiredProxyDefault: ${it.message}") }
            }

            isRunning = true
            connectedSinceMs = System.currentTimeMillis()
            lastPingCheckElapsedMs = SystemClock.elapsedRealtime()
            crashBreaker.reset()
            lifecycleLog.record(
                "TUN_STARTED",
                "mode=${if (useHev) "hev" else "libbox"} mtu=$effectiveMtu bypass=${bypass.size}",
            )

            val label = activeLabel.ifBlank { locCtx.getString(R.string.mode_auto) }
            ensureForeground(
                text = locCtx.getString(R.string.vpn_notif_connected, label),
                isConnected = true,
            )
            broadcastState(STATE_CONNECTED)
            pendingOutboundStatus.getAndSet(null)?.let { (sel, delays) ->
                onLibboxOutboundStatus(sel, delays)
            }
        } catch (t: Throwable) {
            if (t is Error) throw t
            if (startGeneration.get() != gen) return
            val errMsg = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            lifecycleLog.record("TUN_FAIL", errMsg)
            val tripped = crashBreaker.recordFailure()
            stopTunnel(broadcast = false)
            VpnNotificationBuilder.showErrorNotification(this, locCtx, errMsg)
            broadcastState(STATE_ERROR, error = errMsg)
            if (!tripped) {
                VpnKeepAlive.scheduleQuickRestart(this, delayMs = 5_000L)
            } else {
                VpnKeepAlive.setDesiredConnected(this, false)
                VpnKeepAlive.cancelWatchdog(this)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        } finally {
            if (startGeneration.get() == gen) {
                releaseHandshakeWakeLock()
            }
        }
    }

    private data class ConfigSummary(
        val hasProxyOutbounds: Boolean,
        val mtu: Int,
        val proxyDefaultTag: String? = null,
    )

    private fun injectStrictPrivateDnsBypass(configJson: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return configJson
        return runCatching {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return configJson
            val physical = AndroidNetworkHelper.findUnderlyingNetwork(cm) ?: return configJson
            val dnsHost = cm.getLinkProperties(physical)?.privateDnsServerName?.trim()?.takeIf { it.isNotEmpty() }
                ?: return configJson
            val root = JSONObject(configJson)
            val dnsObj = root.optJSONObject("dns")
            val dnsRules = dnsObj?.optJSONArray("rules")
            if (dnsRules != null) {
                val bypassDns = JSONObject()
                    .put("domain", org.json.JSONArray().put(dnsHost))
                    .put("server", "local-dns")
                val nextDnsRules = org.json.JSONArray().put(bypassDns)
                for (i in 0 until dnsRules.length()) nextDnsRules.put(dnsRules.get(i))
                dnsObj.put("rules", nextDnsRules)
            }
            val routeObj = root.optJSONObject("route")
            val routeRules = routeObj?.optJSONArray("rules")
            if (routeRules != null) {
                val dotRule = JSONObject()
                    .put("port", 853)
                    .put("domain", org.json.JSONArray().put(dnsHost))
                    .put("outbound", "direct")
                val nextRouteRules = org.json.JSONArray()
                var inserted = false
                for (i in 0 until routeRules.length()) {
                    val item = routeRules.get(i)
                    nextRouteRules.put(item)
                    if (!inserted && item is JSONObject && item.optInt("port") == 53 && item.optString("action") == "hijack-dns") {
                        nextRouteRules.put(dotRule)
                        inserted = true
                    }
                }
                if (!inserted) nextRouteRules.put(dotRule)
                routeObj.put("rules", nextRouteRules)
            }
            lifecycleLog.record("STRICT_PDNS_BYPASS", dnsHost)
            root.toString()
        }.getOrDefault(configJson)
    }

    private fun inspectConfig(configJson: String): ConfigSummary {
        if (configJson.isBlank()) return ConfigSummary(hasProxyOutbounds = false, mtu = 1400)
        return runCatching {
            val root = JSONObject(configJson)
            var hasProxy = false
            var proxyDefaultTag: String? = null
            val outbounds = root.optJSONArray("outbounds")
            if (outbounds != null) {
                for (i in 0 until outbounds.length()) {
                    val ob = outbounds.optJSONObject(i) ?: continue
                    val type = ob.optString("type")
                    if (type == "selector" && ob.optString("tag") == "proxy") {
                        proxyDefaultTag = ob.optString("default").takeIf { it.isNotBlank() }
                    }
                    if (type !in NON_PROXY_OUTBOUND_TYPES) {
                        hasProxy = true
                    }
                }
            }
            var mtu = 1400
            val inbounds = root.optJSONArray("inbounds")
            if (inbounds != null) {
                for (i in 0 until inbounds.length()) {
                    val ib = inbounds.optJSONObject(i) ?: continue
                    if (ib.optString("type") == "tun") {
                        mtu = ib.optInt("mtu", 1400)
                        break
                    }
                }
            }
            ConfigSummary(hasProxyOutbounds = hasProxy, mtu = mtu, proxyDefaultTag = proxyDefaultTag)
        }.getOrDefault(ConfigSummary(hasProxyOutbounds = false, mtu = 1400))
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        lifecycleLog.record("TASK_REMOVED")
        if (VpnKeepAlive.isDesiredConnected(this)) {
            VpnKeepAlive.scheduleQuickRestart(this, delayMs = 1_500L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            coreBridge.freeOsMemory()
            lifecycleLog.record("TRIM_MEMORY", "level=$level")
        }
    }

    override fun onRevoke() {
        lifecycleLog.record("SVC_REVOKED")
        startGeneration.incrementAndGet()
        releaseHandshakeWakeLock()
        VpnKeepAlive.setDesiredConnected(this, false)
        VpnKeepAlive.cancelWatchdog(this)
        stopTunnel(broadcast = true)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        startGeneration.incrementAndGet()
        unregisterScreenReceiver()
        unregisterNetworkCallback()
        releaseHandshakeWakeLock()
        val shouldRestart = VpnKeepAlive.isDesiredConnected(this) && !crashBreaker.isTripped()
        vpnExecutor.shutdown()
        runCatching { vpnExecutor.awaitTermination(2_500L, TimeUnit.MILLISECONDS) }
        if (isRunning || hevActive || tunInterface != null) stopTunnel(broadcast = true)
        if (coreBridgeLazy.isInitialized()) (coreBridge as? LibboxVpnCoreBridge)?.destroy()
        if (shouldRestart) VpnKeepAlive.scheduleQuickRestart(this, delayMs = 2_000L)
        super.onDestroy()
    }

    private fun acquireHandshakeWakeLock() {
        runCatching {
            val pm = getSystemService(PowerManager::class.java) ?: return
            if (wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "serenity:vpn_handshake").apply {
                    setReferenceCounted(false)
                }
            }
            wakeLock?.acquire(30_000L)
        }.onFailure { Log.w(LOG_TAG, "acquireHandshakeWakeLock failed: ${it.message}") }
    }

    private fun releaseHandshakeWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
            .onFailure { Log.w(LOG_TAG, "releaseHandshakeWakeLock failed: ${it.message}") }
    }

    private fun registerNetworkCallback() {
        if (netCallbackRegistered) return
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java) ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
            netCallbackRegistered = true
        }.onFailure { Log.w(LOG_TAG, "registerNetworkCallback failed: ${it.message}") }
    }

    private fun unregisterNetworkCallback() {
        if (!netCallbackRegistered) return
        runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback) }
            .onFailure { Log.w(LOG_TAG, "unregisterNetworkCallback failed: ${it.message}") }
        netCallbackRegistered = false
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
    }

    private fun readActiveTunnelMeta(): ActiveTunnelMeta? = runCatching {
        val file = File(filesDir, SerenityStore.ACTIVE_META_FILE)
        if (!file.exists()) return@runCatching null
        META_JSON.decodeFromString(ActiveTunnelMeta.serializer(), file.readText(Charsets.UTF_8))
    }.getOrNull()

    private fun readPersistedBypassPackages(): List<String> = runCatching {
        val file = File(filesDir, BYPASS_PACKAGES_FILE)
        if (!file.exists()) return@runCatching emptyList()
        file.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() }
    }.getOrDefault(emptyList())

    private fun onLibboxOutboundStatus(selectedTag: String?, delaysByTag: Map<String, Int>) {
        if (!isRunning) {
            pendingOutboundStatus.set(selectedTag to delaysByTag)
            return
        }
        val selectionChanged = !selectedTag.isNullOrBlank() && selectedTag != lastBroadcastSelectedTag.get()
        val now = SystemClock.elapsedRealtime()
        val prev = lastDelaysBroadcastElapsedMs.get()
        if (!selectionChanged && prev > 0L && now - prev < 2_000L) return
        if (!selectionChanged && !lastDelaysBroadcastElapsedMs.compareAndSet(prev, now)) return
        if (selectionChanged) {
            lastBroadcastSelectedTag.set(selectedTag)
            lastDelaysBroadcastElapsedMs.set(now)
        }
        VpnStateBroadcasts.broadcastDelays(this, selectedTag, delaysByTag, cachedNodeIdByTag)
    }

    private fun startHevTun(mtu: Int, ipv6Enabled: Boolean, bypass: List<String>) {
        val builder = Builder()
            .setSession("serenity")
            .setMtu(mtu.coerceIn(1280, 9000))
            .addAddress("198.18.0.1", 30)
            .addDnsServer("198.18.0.2")
            .addRoute("0.0.0.0", 0)
        if (ipv6Enabled) {
            runCatching {
                builder.addAddress("fdfe:dcba:9876::1", 126)
                builder.addRoute("::", 0)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        val excluded = LinkedHashSet<String>().apply {
            add(packageName)
            bypass.filter { it.isNotBlank() }.forEach(::add)
        }
        for (pkg in excluded) {
            runCatching { builder.addDisallowedApplication(pkg) }
                .onFailure { Log.w(LOG_TAG, "hev addDisallowedApplication($pkg) failed: ${it.message}") }
        }
        val pfd = builder.establish()
            ?: throw IllegalStateException("VpnService.Builder.establish() returned null for hev-socks5-tunnel")
        tunInterface = pfd
        hevBridge.startForVpn(
            filesDir = filesDir,
            tunFd = pfd.fd,
            socks5Port = HevSocks5TunnelBridge.DEFAULT_SOCKS5_PORT,
            mtu = mtu,
            ipv6Address = if (ipv6Enabled) "fdfe:dcba:9876::1" else null,
        ).getOrThrow()
        hevActive = true
    }

    private fun stopTunnel(broadcast: Boolean) {
        isRunning = false
        connectedSinceMs = 0L
        lastNetworkHandle.set(-1L)
        lastBroadcastSelectedTag.set(null)
        lastDelaysBroadcastElapsedMs.set(0L)
        pendingOutboundStatus.set(null)
        lastPingCheckElapsedMs = 0L
        if (hevActive) {
            runCatching { hevBridge.stop() }.onFailure { Log.w(LOG_TAG, "hevBridge.stop failed: ${it.message}") }
            hevActive = false
        }
        runCatching { coreBridge.stop() }.onFailure { Log.w(LOG_TAG, "coreBridge.stop failed: ${it.message}") }
        runCatching { tunInterface?.close() }
        tunInterface = null
        if (broadcast) broadcastState(STATE_DISCONNECTED)
    }

    private fun broadcastState(state: String, error: String? = null) {
        VpnStateBroadcasts.broadcastState(this, filesDir, state, connectedSinceMs, error)
    }

    private fun ensureForeground(text: String, isConnected: Boolean) {
        try {
            val locCtx = localizedFor()
            val manager = getSystemService(NotificationManager::class.java)
            if (manager != null) {
                VpnNotificationBuilder.ensureNotificationChannel(manager, locCtx)
                if (isConnected) manager.cancel(VpnNotificationBuilder.ERROR_NOTIFICATION_ID)
            }
            val lockdown = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isLockdownEnabled
            val notification = VpnNotificationBuilder.buildForegroundNotification(
                context = this,
                locCtx = locCtx,
                text = text,
                isConnected = isConnected,
                connectedSinceMs = connectedSinceMs,
                showStopAction = VpnNotificationBuilder.shouldShowStopAction(lockdown),
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                try {
                    startForeground(
                        VpnNotificationBuilder.NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                    )
                } catch (typeErr: Throwable) {
                    lifecycleLog.record("SVC_FG_TYPE_FALLBACK", typeErr.javaClass.simpleName)
                    startForeground(VpnNotificationBuilder.NOTIFICATION_ID, notification)
                }
            } else {
                startForeground(VpnNotificationBuilder.NOTIFICATION_ID, notification)
            }
            lifecycleLog.record("SVC_FOREGROUND_OK")
        } catch (t: Throwable) {
            lifecycleLog.record("SVC_FOREGROUND_FAIL", t.javaClass.simpleName)
        }
    }

    companion object {
        private const val LOG_TAG = "SereneVpnService"
        private val META_JSON = Json { ignoreUnknownKeys = true }
        private val NON_PROXY_OUTBOUND_TYPES = setOf("selector", "urltest", "direct", "block", "dns", "")
        private const val PING_STALE_MS = 10 * 60 * 1000L
        const val TILE_STATE_FILE = "tile_state.txt"
        const val BYPASS_PACKAGES_FILE = "bypass_packages.txt"
        const val ACTION_STOP = "com.serenity.vpn.action.STOP"
        const val ACTION_RECONNECT = "com.serenity.vpn.action.RECONNECT"
        const val ACTION_STATE_CHANGED = "com.serenity.vpn.action.STATE_CHANGED"
        const val ACTION_DELAYS_UPDATED = "com.serenity.vpn.action.DELAYS_UPDATED"
        const val EXTRA_STATE = "state"
        const val EXTRA_ERROR = "error"
        const val EXTRA_CONNECTED_SINCE = "connected_since"
        const val EXTRA_ACTIVE_LABEL = "active_label"
        const val EXTRA_BYPASS_PACKAGES = "bypass_packages"
        const val EXTRA_SELECTED_NODE_ID = "selected_node_id"
        const val EXTRA_DELAYS_JSON = "delays_json"
        const val STATE_CONNECTED = "CONNECTED"
        const val STATE_DISCONNECTED = "DISCONNECTED"
        const val STATE_ERROR = "ERROR"

        /** Returns true if both `:bg` is alive and Android reports an active VPN transport. */
        @Suppress("DEPRECATION")
        fun isTunnelProcessAlive(context: Context): Boolean = runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return@runCatching false
            val bgName = "${context.packageName}:bg"
            val processAlive = am.runningAppProcesses?.any { it.processName == bgName } == true
            if (!processAlive) return@runCatching false
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching processAlive
            cm.allNetworks.any { net ->
                runCatching {
                    cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }.getOrDefault(false)
            }
        }.getOrDefault(false)
    }
}
