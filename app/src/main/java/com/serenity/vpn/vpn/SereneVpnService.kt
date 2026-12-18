package com.serenity.vpn.vpn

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
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.service.quicksettings.TileService
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R
import com.serenity.vpn.ui.i18n.localizedFor
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Hardened background `:bg` VpnService (`specialUse`):
 * - Immediate `startForeground()` (<5s OS deadline) with persistent ongoing notification
 *   featuring chronometer uptime and Disconnect / Reconnect actions
 * - `START_STICKY` + `onTaskRemoved()` AlarmManager restart scheduler
 * - Periodic [VpnWatchdogReceiver] heartbeat + [VpnBootReceiver] reboot/update restore
 * - Timed `PARTIAL_WAKE_LOCK` during tunnel handshake / reconnect
 * - In-service [ConnectivityManager.NetworkCallback] to track network switches when UI is closed
 * - [CrashLoopBreaker] (3 failures / 60s) and [VpnLifecycleLog] ring buffer
 * - `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` tracking to avoid draining battery
 */
class SereneVpnService : VpnService() {
    private val lifecycleLog = VpnLifecycleLog()
    private val crashBreaker = CrashLoopBreaker()
    private val coreBridge: VpnCoreBridge by lazy {
        LibboxBridgeLoader.createServiceBridge(this) { currentBypassPackages }
    }

    private var currentBypassPackages: List<String> = emptyList()
    private var currentConfigJson: String = ""
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val healthMonitor by lazy {
        VpnHealthMonitor(
            scope = serviceScope,
            bridge = coreBridge,
            activeConfigProvider = { currentConfigJson },
            fallbackGroupTagProvider = { extractFirstUrlTestTag(currentConfigJson) },
            onEvent = ::handleHealthEvent,
        )
    }
    private var tunInterface: ParcelFileDescriptor? = null
    private var isRunning: Boolean = false
    private var screenReceiverRegistered: Boolean = false
    private var netCallbackRegistered: Boolean = false
    private var lastPingCheckMs: Long = 0L
    private var connectedSinceMs: Long = 0L
    private var activeLabel: String = ""
    private var wakeLock: PowerManager.WakeLock? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    healthMonitor.setScreenOn(false)
                    (coreBridge as? LibboxVpnCoreBridge)?.onScreenStateChanged(false)
                    lifecycleLog.record("SCREEN_OFF", "pause_urltest")
                }
                Intent.ACTION_SCREEN_ON -> {
                    healthMonitor.setScreenOn(true)
                    (coreBridge as? LibboxVpnCoreBridge)?.onScreenStateChanged(true)
                    val stale = System.currentTimeMillis() - lastPingCheckMs >= PING_STALE_MS
                    lifecycleLog.record("SCREEN_ON", if (stale) "resume_urltest" else "skip_fresh_cache")
                    if (stale) {
                        lastPingCheckMs = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            lifecycleLog.record("NET_AVAILABLE")
            if (isRunning) (coreBridge as? LibboxVpnCoreBridge)?.onNetworkChanged()
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validated && isRunning) {
                lifecycleLog.record("NET_VALIDATED")
            }
        }

        override fun onLost(network: Network) {
            lifecycleLog.record("NET_LOST")
            if (isRunning && VpnKeepAlive.isDesiredConnected(this@SereneVpnService) && !crashBreaker.isTripped()) {
                VpnKeepAlive.scheduleQuickRestart(this@SereneVpnService, delayMs = 3_000L)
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
            ensureForeground(locCtx.getString(R.string.status_disconnecting), isConnected = false)
            VpnKeepAlive.setDesiredConnected(this, false)
            VpnKeepAlive.cancelWatchdog(this)
            stopTunnel(broadcast = true)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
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
            ensureForeground(locCtx.getString(R.string.vpn_notif_error), isConnected = false)
            broadcastState(STATE_ERROR, error = "too many failures, wait 60s")
            stopSelf()
            return START_NOT_STICKY
        }

        val configFile = File(filesDir, "last_active_config.json")
        val configJson = runCatching {
            if (configFile.exists()) configFile.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
        val mtu = intent?.getIntExtra(EXTRA_MTU, -1)?.takeIf { it > 0 }
            ?: extractMtuFromConfig(configJson)
            ?: 1400
        val bypass = intent?.getStringArrayListExtra(EXTRA_BYPASS_PACKAGES).orEmpty()
        currentBypassPackages = bypass

        val preflight = coreBridge.checkConfig(configJson)
        if (preflight.isFailure) {
            val errMsg = preflight.exceptionOrNull()?.message ?: "invalid config"
            lifecycleLog.record("CONFIG_INVALID", errMsg)
            crashBreaker.recordFailure()
            ensureForeground(errMsg, isConnected = false)
            broadcastState(STATE_ERROR, error = errMsg)
            if (!isRunning) stopSelf()
            return START_NOT_STICKY
        }

        acquireHandshakeWakeLock()
        return try {
            VpnKeepAlive.setDesiredConnected(this, true)
            VpnKeepAlive.scheduleWatchdog(this)

            if (coreBridge.managesTun) {
                tunInterface?.close()
                tunInterface = null
                coreBridge.start(configJson, -1).getOrThrow()
            } else {
                val newTun = buildTun(mtu, bypass)
                tunInterface?.close()
                tunInterface = newTun
                val fd = newTun?.fd ?: -1
                coreBridge.start(configJson, fd).getOrThrow()
            }

            isRunning = true
            currentConfigJson = configJson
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
            healthMonitor.start()
            START_STICKY
        } catch (t: Throwable) {
            val errMsg = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
            lifecycleLog.record("TUN_FAIL", errMsg)
            val tripped = crashBreaker.recordFailure()
            stopTunnel(broadcast = false)
            ensureForeground(errMsg, isConnected = false)
            broadcastState(STATE_ERROR, error = errMsg)
            if (!tripped) {
                VpnKeepAlive.scheduleQuickRestart(this, delayMs = 5_000L)
                START_STICKY
            } else {
                START_NOT_STICKY
            }
        } finally {
            releaseHandshakeWakeLock()
        }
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
        unregisterScreenReceiver()
        unregisterNetworkCallback()
        releaseHandshakeWakeLock()
        val shouldRestart = VpnKeepAlive.isDesiredConnected(this) && !crashBreaker.isTripped()
        stopTunnel(broadcast = true)
        serviceScope.cancel()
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
            cm.registerDefaultNetworkCallback(networkCallback)
            netCallbackRegistered = true
        }
    }

    private fun unregisterNetworkCallback() {
        if (!netCallbackRegistered) return
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.unregisterNetworkCallback(networkCallback)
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

    private fun extractMtuFromConfig(configJson: String): Int? {
        val match = MTU_REGEX.find(configJson) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 1280..1500 }
    }

    private fun buildTun(mtu: Int, bypassPackages: List<String>): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("serenity")
            .setMtu(mtu)
            .addAddress("172.19.0.1", 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("172.19.0.2")

        runCatching { builder.addDisallowedApplication(packageName) }
        for (pkg in bypassPackages) {
            if (pkg.isNotBlank() && pkg != packageName) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }
        return builder.establish()
    }

    private fun stopTunnel(broadcast: Boolean) {
        healthMonitor.stop()
        isRunning = false
        connectedSinceMs = 0L
        runCatching { coreBridge.stop() }
        runCatching { tunInterface?.close() }
        tunInterface = null
        if (broadcast) broadcastState(STATE_DISCONNECTED)
    }

    private fun handleHealthEvent(event: VpnHealthEvent) {
        val locCtx = localizedFor()
        val label = activeLabel.ifBlank { locCtx.getString(R.string.mode_auto) }
        val healthText = when (event) {
            is VpnHealthEvent.Healthy -> event.report.summaryLabel()
            is VpnHealthEvent.Recovering -> "repair: ${event.step}"
            is VpnHealthEvent.Recovered -> "fixed (${event.strategy}) · ${event.report.summaryLabel()}"
            is VpnHealthEvent.Failed -> "no internet · ${event.report.summaryLabel()}"
        }
        lifecycleLog.record("HEALTH", healthText)
        if (isRunning) {
            ensureForeground(
                text = "$label · $healthText",
                isConnected = true,
            )
            broadcastState(STATE_CONNECTED, health = healthText)
        }
    }

    private fun extractFirstUrlTestTag(configJson: String): String? {
        val match = URLTEST_TAG_REGEX.find(configJson) ?: return null
        return match.groupValues[1].takeIf { it.isNotBlank() }
    }

    private fun broadcastState(state: String, error: String? = null, health: String? = null) {
        runCatching {
            File(filesDir, TILE_STATE_FILE).writeText(state, Charsets.UTF_8)
        }
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED).apply {
                setPackage(packageName)
                putExtra(EXTRA_STATE, state)
                putExtra(EXTRA_CONNECTED_SINCE, connectedSinceMs)
                if (!error.isNullOrBlank()) putExtra(EXTRA_ERROR, error)
                if (!health.isNullOrBlank()) putExtra(EXTRA_HEALTH, health)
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
                .setSmallIcon(android.R.drawable.ic_lock_lock)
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
        private const val CHANNEL_ID = "serenity_vpn_status"
        private const val NOTIFICATION_ID = 1001
        private const val PING_STALE_MS = 10 * 60 * 1000L
        private val MTU_REGEX = Regex("\"mtu\"\\s*:\\s*(\\d+)")
        private val URLTEST_TAG_REGEX = Regex("\"type\"\\s*:\\s*\"urltest\"\\s*,\\s*\"tag\"\\s*:\\s*\"([^\"]+)\"")
        const val TILE_STATE_FILE = "tile_state.txt"
        const val ACTION_STOP = "com.serenity.vpn.action.STOP"
        const val ACTION_RECONNECT = "com.serenity.vpn.action.RECONNECT"
        const val ACTION_STATE_CHANGED = "com.serenity.vpn.action.STATE_CHANGED"
        const val EXTRA_STATE = "state"
        const val EXTRA_ERROR = "error"
        const val EXTRA_HEALTH = "health"
        const val EXTRA_CONNECTED_SINCE = "connected_since"
        const val EXTRA_ACTIVE_LABEL = "active_label"
        const val EXTRA_MTU = "mtu"
        const val EXTRA_BYPASS_PACKAGES = "bypass_packages"
        const val STATE_CONNECTED = "CONNECTED"
        const val STATE_DISCONNECTED = "DISCONNECTED"
        const val STATE_ERROR = "ERROR"
    }
}
