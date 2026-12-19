package com.serenity.vpn.vpn

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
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
import android.service.quicksettings.TileService
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R
import com.serenity.vpn.ui.i18n.localizedFor
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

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
    private val coreBridge: VpnCoreBridge by lazy {
        LibboxBridgeLoader.createServiceBridge(
            vpnService = this,
            bypassPackagesProvider = { currentBypassPackages },
            onOutboundStatusUpdated = ::onLibboxOutboundStatus,
        )
    }

    private val vpnExecutor = Executors.newSingleThreadExecutor()
    private val startGeneration = AtomicInteger(0)

    @Volatile
    private var lastDelaysBroadcastMs: Long = 0L

    @Volatile
    private var currentBypassPackages: List<String> = emptyList()

    @Volatile
    private var cachedNodeIdByTag: Map<String, String> = emptyMap()
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var isRunning: Boolean = false
    private var screenReceiverRegistered: Boolean = false
    private var netCallbackRegistered: Boolean = false
    private var lastPingCheckMs: Long = 0L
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
                    val stale = System.currentTimeMillis() - lastPingCheckMs >= PING_STALE_MS
                    lifecycleLog.record("SCREEN_ON", if (stale) "resume_urltest" else "skip_fresh_cache")
                    if (stale) lastPingCheckMs = System.currentTimeMillis()
                }
            }
        }
    }

    @Volatile
    private var lastNetworkHandle: Long = -1L

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val cm = getSystemService(ConnectivityManager::class.java)
            val caps = cm?.getNetworkCapabilities(network)
            if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
            val handle = network.networkHandle
            if (handle == lastNetworkHandle) return
            val isFirstHandle = lastNetworkHandle == -1L
            lastNetworkHandle = handle
            lifecycleLog.record("NET_AVAILABLE")
            if (isRunning && !isFirstHandle) {
                (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
            }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) && isRunning) {
                lifecycleLog.record("NET_VALIDATED")
            }
        }

        override fun onLost(network: Network) {
            if (network.networkHandle == lastNetworkHandle) {
                lastNetworkHandle = -1L
            }
            lifecycleLog.record("NET_LOST")
            if (isRunning) {
                val cm = getSystemService(ConnectivityManager::class.java)
                val next = cm?.let { AndroidNetworkHelper.findUnderlyingNetwork(it) }
                if (next != null && next.networkHandle != lastNetworkHandle) {
                    lastNetworkHandle = next.networkHandle
                    lifecycleLog.record("NET_FALLBACK")
                    (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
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
            startGeneration.incrementAndGet()
            ensureForeground(locCtx.getString(R.string.status_disconnecting), isConnected = false)
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            vpnExecutor.execute {
                stopTunnel(broadcast = true)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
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
            lifecycleLog.record("CORE_MISSING", "libbox.aar not bundled")
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            ensureForeground(locCtx.getString(R.string.vpn_core_missing), isConnected = false)
            broadcastState(STATE_ERROR)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        if (crashBreaker.isTripped()) {
            lifecycleLog.record("CRASH_BREAKER_OPEN")
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            ensureForeground(locCtx.getString(R.string.vpn_notif_error), isConnected = false)
            broadcastState(STATE_ERROR, error = "too many failures, wait 60s")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val gen = startGeneration.incrementAndGet()
        val persistedMeta = readActiveTunnelMeta()
        cachedNodeIdByTag = persistedMeta?.nodeIdByTag.orEmpty()
        val bypass = persistedMeta?.bypassPackages?.ifEmpty { readPersistedBypassPackages() }
            ?: intent?.getStringArrayListExtra(EXTRA_BYPASS_PACKAGES).orEmpty()
        if (activeLabel.isBlank() && !persistedMeta?.activeLabel.isNullOrBlank()) {
            activeLabel = persistedMeta!!.activeLabel
        }
        currentBypassPackages = bypass

        acquireHandshakeWakeLock()
        vpnExecutor.execute {
            try {
                if (startGeneration.get() != gen) return@execute
                val configFile = File(filesDir, "last_active_config.json")
                val configJson = runCatching {
                    if (configFile.exists()) configFile.readText(Charsets.UTF_8) else ""
                }.getOrDefault("")
                if (configJson.isBlank()) {
                    lifecycleLog.record("CONFIG_EMPTY")
                    VpnKeepAlive.setDesiredConnected(this, false)
                    VpnKeepAlive.cancelWatchdog(this)
                    broadcastState(STATE_ERROR, error = "empty config")
                    if (!isRunning) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    return@execute
                }
                val mtu = persistedMeta?.mtu?.takeIf { it in 1280..1500 }
                    ?: intent?.getIntExtra(EXTRA_MTU, -1)?.takeIf { it in 1280..1500 }
                    ?: 1400

                val preflight = coreBridge.checkConfig(configJson)
                if (startGeneration.get() != gen) return@execute
                if (preflight.isFailure) {
                    val errMsg = preflight.exceptionOrNull()?.message ?: "invalid config"
                    lifecycleLog.record("CONFIG_INVALID", errMsg)
                    crashBreaker.recordFailure()
                    VpnKeepAlive.setDesiredConnected(this, false)
                    VpnKeepAlive.cancelWatchdog(this)
                    ensureForeground(errMsg, isConnected = false)
                    broadcastState(STATE_ERROR, error = errMsg)
                    if (!isRunning) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                    return@execute
                }

                // Always tear down any previous tunnel cleanly before starting a fresh one
                // to prevent hot-reload TUN fd races inside libbox.
                if (isRunning) {
                    stopTunnel(broadcast = false)
                }

                VpnKeepAlive.setDesiredConnected(this, true)
                VpnKeepAlive.scheduleWatchdog(this)

                tunInterface?.close()
                tunInterface = null
                coreBridge.start(configJson, -1).getOrThrow()

                if (startGeneration.get() != gen) {
                    stopTunnel(broadcast = false)
                    return@execute
                }

                isRunning = true
                connectedSinceMs = System.currentTimeMillis()
                lastPingCheckMs = connectedSinceMs
                crashBreaker.reset()
                lifecycleLog.record("TUN_STARTED", "mtu=$mtu bypass=${bypass.size}")

                val label = activeLabel.ifBlank { locCtx.getString(R.string.mode_auto) }
                ensureForeground(
                    text = locCtx.getString(R.string.vpn_notif_connected, label),
                    isConnected = true,
                )
                broadcastState(STATE_CONNECTED)
            } catch (t: Throwable) {
                if (startGeneration.get() != gen) return@execute
                val errMsg = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                lifecycleLog.record("TUN_FAIL", errMsg)
                val tripped = crashBreaker.recordFailure()
                stopTunnel(broadcast = false)
                ensureForeground(errMsg, isConnected = false)
                broadcastState(STATE_ERROR, error = errMsg)
                if (!tripped) {
                    VpnKeepAlive.scheduleQuickRestart(this, delayMs = 5_000L)
                } else {
                    VpnKeepAlive.setDesiredConnected(this, false)
                    VpnKeepAlive.cancelWatchdog(this)
                    stopSelf()
                }
            } finally {
                if (startGeneration.get() == gen) {
                    releaseHandshakeWakeLock()
                }
            }
        }
        return START_STICKY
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
        if (isRunning) {
            stopTunnel(broadcast = true)
        }
        vpnExecutor.shutdownNow()
        if (shouldRestart) {
            VpnKeepAlive.scheduleQuickRestart(this, delayMs = 2_000L)
        }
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
        }
    }

    private fun releaseHandshakeWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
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
        }
    }

    private fun unregisterNetworkCallback() {
        if (!netCallbackRegistered) return
        runCatching {
            getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(networkCallback)
        }
        netCallbackRegistered = false
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        runCatching { unregisterReceiver(screenReceiver) }
        screenReceiverRegistered = false
    }

    private fun readActiveTunnelMeta(): com.serenity.vpn.data.ActiveTunnelMeta? = runCatching {
        val file = File(filesDir, com.serenity.vpn.data.SerenityStore.ACTIVE_META_FILE)
        if (!file.exists()) return@runCatching null
        val raw = file.readText(Charsets.UTF_8)
        META_JSON.decodeFromString(com.serenity.vpn.data.ActiveTunnelMeta.serializer(), raw)
    }.getOrNull()

    private fun readPersistedBypassPackages(): List<String> = runCatching {
        val file = File(filesDir, BYPASS_PACKAGES_FILE)
        if (!file.exists()) return@runCatching emptyList()
        file.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotEmpty() }
    }.getOrDefault(emptyList())

    private fun onLibboxOutboundStatus(selectedTag: String?, delaysByTag: Map<String, Int>) {
        if (!isRunning) return
        val now = System.currentTimeMillis()
        if (now - lastDelaysBroadcastMs < 2_000L) return
        lastDelaysBroadcastMs = now
        val nodeIdByTag = cachedNodeIdByTag
        if (nodeIdByTag.isEmpty()) return
        val jsonDelays = org.json.JSONObject()
        for ((tag, ms) in delaysByTag) {
            val key = nodeIdByTag[tag] ?: continue
            jsonDelays.put(key, ms)
        }
        val selectedNodeId = selectedTag?.let { nodeIdByTag[it] }
        if (selectedNodeId != null || jsonDelays.length() > 0) {
            sendBroadcast(
                Intent(ACTION_DELAYS_UPDATED).apply {
                    setPackage(packageName)
                    if (selectedNodeId != null) putExtra(EXTRA_SELECTED_NODE_ID, selectedNodeId)
                    if (jsonDelays.length() > 0) putExtra(EXTRA_DELAYS_JSON, jsonDelays.toString())
                },
            )
        }
    }

    private fun stopTunnel(broadcast: Boolean) {
        isRunning = false
        connectedSinceMs = 0L
        runCatching { coreBridge.stop() }
        runCatching { tunInterface?.close() }
        tunInterface = null
        if (broadcast) broadcastState(STATE_DISCONNECTED)
    }

    private fun broadcastState(state: String, error: String? = null) {
        runCatching {
            File(filesDir, TILE_STATE_FILE).writeText(state, Charsets.UTF_8)
        }
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED).apply {
                setPackage(packageName)
                putExtra(EXTRA_STATE, state)
                putExtra(EXTRA_CONNECTED_SINCE, connectedSinceMs)
                if (!error.isNullOrBlank()) putExtra(EXTRA_ERROR, error)
            },
        )
        runCatching {
            TileService.requestListeningState(
                this,
                ComponentName(this, SereneTileService::class.java),
            )
        }
    }

    private fun ensureForeground(text: String, isConnected: Boolean) {
        try {
            val locCtx = localizedFor()
            val manager = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager != null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    locCtx.getString(R.string.vpn_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = locCtx.getString(R.string.vpn_channel_desc)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                manager.createNotificationChannel(channel)
            }

            val openAppIntent = PendingIntent.getActivity(
                this,
                1,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val stopIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, SereneVpnService::class.java).apply { action = ACTION_STOP },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val reconnectIntent = PendingIntent.getService(
                this,
                3,
                Intent(this, SereneVpnService::class.java).apply { action = ACTION_RECONNECT },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
                .setContentTitle(locCtx.getString(R.string.app_name))
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_serenity)
                .setContentIntent(openAppIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(
                    Notification.Action.Builder(
                        null,
                        locCtx.getString(R.string.action_reconnect),
                        reconnectIntent,
                    ).build(),
                )
                .addAction(
                    Notification.Action.Builder(
                        null,
                        locCtx.getString(R.string.action_disconnect),
                        stopIntent,
                    ).build(),
                )

            if (isConnected && connectedSinceMs > 0L) {
                builder.setWhen(connectedSinceMs).setUsesChronometer(true).setShowWhen(true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            }

            val notification = builder.build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            lifecycleLog.record("SVC_FOREGROUND_OK")
        } catch (t: Throwable) {
            lifecycleLog.record("SVC_FOREGROUND_FAIL", t.javaClass.simpleName)
        }
    }

    companion object {
        private val META_JSON = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        private const val CHANNEL_ID = "serenity_vpn_status"
        private const val NOTIFICATION_ID = 1001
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
        const val EXTRA_MTU = "mtu"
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
