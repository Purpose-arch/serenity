package com.serenity.vpn.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import com.serenity.vpn.R
import java.io.File

/**
 * Background `:bg` VpnService (`specialUse`):
 * - Calls `startForeground()` immediately in `onStartCommand()` (<5s OS deadline)
 * - Uses [CrashLoopBreaker] (3 failures / 60s)
 * - Uses [VpnLifecycleLog] (256 KB ring buffer)
 * - Calls [VpnCoreBridge.checkConfig] pre-flight before tearing down active TUN
 * - Tracks `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON` to pause background urltest pings
 * - Persists lightweight `tile_state.txt` for cross-process `SereneTileService` sync
 */
class SereneVpnService : VpnService() {
    private val lifecycleLog = VpnLifecycleLog()
    private val crashBreaker = CrashLoopBreaker()
    private val coreBridge: VpnCoreBridge = StubVpnCoreBridge()
    private var tunInterface: ParcelFileDescriptor? = null
    private var isRunning: Boolean = false
    private var screenReceiverRegistered: Boolean = false
    private var lastPingCheckMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    lifecycleLog.record("SCREEN_OFF", "pause_urltest")
                }
                Intent.ACTION_SCREEN_ON -> {
                    val stale = System.currentTimeMillis() - lastPingCheckMs >= PING_STALE_MS
                    lifecycleLog.record("SCREEN_ON", if (stale) "resume_urltest" else "skip_fresh_cache")
                    if (stale) {
                        lastPingCheckMs = System.currentTimeMillis()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerScreenReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForeground(getString(R.string.status_connecting))

        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }

        if (crashBreaker.isTripped()) {
            lifecycleLog.record("CRASH_BREAKER_OPEN")
            broadcastState(STATE_ERROR)
            stopSelf()
            return START_NOT_STICKY
        }

        val configFile = File(filesDir, "last_active_config.json")
        val configJson = if (configFile.exists()) configFile.readText(Charsets.UTF_8) else ""
        val mtu = intent?.getIntExtra(EXTRA_MTU, -1)?.takeIf { it > 0 }
            ?: extractMtuFromConfig(configJson)
            ?: 1400
        val bypass = intent?.getStringArrayListExtra(EXTRA_BYPASS_PACKAGES).orEmpty()

        val preflight = coreBridge.checkConfig(configJson)
        if (preflight.isFailure) {
            lifecycleLog.record("CONFIG_INVALID", preflight.exceptionOrNull()?.message.orEmpty())
            if (crashBreaker.recordFailure()) {
                broadcastState(STATE_ERROR)
            }
            if (!isRunning) stopSelf()
            return START_NOT_STICKY
        }

        return try {
            val newTun = buildTun(mtu, bypass)
            tunInterface?.close()
            tunInterface = newTun
            val fd = newTun?.fd ?: -1
            coreBridge.start(configJson, fd).getOrThrow()
            isRunning = true
            lastPingCheckMs = System.currentTimeMillis()
            crashBreaker.reset()
            lifecycleLog.record("TUN_STARTED", "mtu=$mtu bypass=${bypass.size}")
            ensureForeground(getString(R.string.status_connected))
            broadcastState(STATE_CONNECTED)
            START_STICKY
        } catch (t: Throwable) {
            lifecycleLog.record("TUN_FAIL", t.javaClass.simpleName)
            crashBreaker.recordFailure()
            stopTunnel()
            broadcastState(STATE_ERROR)
            stopSelf()
            START_NOT_STICKY
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_MODERATE) {
            coreBridge.freeOsMemory()
            lifecycleLog.record("TRIM_MEMORY", "level=$level")
        }
    }

    override fun onRevoke() {
        lifecycleLog.record("SVC_REVOKED")
        stopTunnel()
        broadcastState(STATE_DISCONNECTED)
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        stopTunnel()
        super.onDestroy()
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

        // Never route our own control app through TUN
        runCatching { builder.addDisallowedApplication(packageName) }
        for (pkg in bypassPackages) {
            if (pkg.isNotBlank() && pkg != packageName) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }
        return builder.establish()
    }

    private fun stopTunnel() {
        isRunning = false
        runCatching { coreBridge.stop() }
        runCatching { tunInterface?.close() }
        tunInterface = null
        broadcastState(STATE_DISCONNECTED)
    }

    private fun broadcastState(state: String) {
        runCatching {
            File(filesDir, TILE_STATE_FILE).writeText(state, Charsets.UTF_8)
        }
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED).apply {
                setPackage(packageName)
                putExtra(EXTRA_STATE, state)
            },
        )
        runCatching {
            TileService.requestListeningState(
                this,
                android.content.ComponentName(this, SereneTileService::class.java),
            )
        }
    }

    private fun ensureForeground(text: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(CHANNEL_ID) == null
            ) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        getString(R.string.vpn_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
            val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(this)
            }
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setOngoing(true)
                .build()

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
        const val TILE_STATE_FILE = "tile_state.txt"
        const val ACTION_STOP = "com.serenity.vpn.action.STOP"
        const val ACTION_STATE_CHANGED = "com.serenity.vpn.action.STATE_CHANGED"
        const val EXTRA_STATE = "state"
        const val EXTRA_MTU = "mtu"
        const val EXTRA_BYPASS_PACKAGES = "bypass_packages"
        const val STATE_CONNECTED = "CONNECTED"
        const val STATE_DISCONNECTED = "DISCONNECTED"
        const val STATE_ERROR = "ERROR"
    }
}
