package com.serenity.vpn.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R
import java.io.File

/**
 * Quick Settings tile with monotonic 600ms double-tap debounce and API 34+ safe launch.
 */
class SereneTileService : TileService() {
    private var lastClickElapsedMs: Long = 0L

    override fun onStartListening() {
        super.onStartListening()
        val hasSubs = hasValidSubscription()
        val isActive = readPersistedState() == SereneVpnService.STATE_CONNECTED
        updateTile(isActive = isActive && hasSubs, subtitleText = null, hasSubscriptions = hasSubs)
    }

    private fun readPersistedState(): String {
        val file = File(filesDir, SereneVpnService.TILE_STATE_FILE)
        return if (file.exists()) {
            runCatching { file.readText(Charsets.UTF_8).trim() }.getOrDefault(SereneVpnService.STATE_DISCONNECTED)
        } else {
            SereneVpnService.STATE_DISCONNECTED
        }
    }

    private fun hasValidSubscription(): Boolean {
        val configFile = File(filesDir, "last_active_config.json")
        if (configFile.exists() && configFile.length() > 10L) {
            val startsWithBrace = runCatching {
                configFile.inputStream().use { input ->
                    val buf = ByteArray(32)
                    val n = input.read(buf)
                    n > 0 && String(buf, 0, n, Charsets.UTF_8).trimStart().startsWith("{")
                }
            }.getOrDefault(false)
            if (startsWithBrace) return true
        }
        val stateFile = File(filesDir, "serenity_state.json")
        if (!stateFile.exists()) return false
        return runCatching {
            stateFile.readText(Charsets.UTF_8).contains("\"nodeId\"")
        }.getOrDefault(false)
    }

    override fun onClick() {
        super.onClick()
        val now = SystemClock.elapsedRealtime()
        if (lastClickElapsedMs > 0L && now - lastClickElapsedMs < DEBOUNCE_MS) return
        lastClickElapsedMs = now

        if (!hasValidSubscription()) {
            updateTile(isActive = false, subtitleText = null, hasSubscriptions = false)
            return
        }

        val prepareIntent = runCatching { VpnService.prepare(this) }.getOrNull()
        if (prepareIntent != null) {
            launchMainActivity()
            return
        }

        val currentActive = qsTile?.state == Tile.STATE_ACTIVE
        val svcIntent = Intent(this, SereneVpnService::class.java).apply {
            action = if (currentActive) SereneVpnService.ACTION_STOP else null
        }
        if (currentActive) {
            val stopped = runCatching { startService(svcIntent) }.isSuccess
            updateTile(isActive = !stopped, subtitleText = null, hasSubscriptions = true)
        } else {
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svcIntent)
                } else {
                    startService(svcIntent)
                }
            }.isSuccess
            updateTile(
                isActive = started,
                subtitleText = if (started) getString(R.string.mode_auto) else null,
                hasSubscriptions = true,
            )
        }
    }

    private fun launchMainActivity() {
        val activityIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                TILE_ACTIVITY_REQ_CODE,
                activityIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching { startActivityAndCollapse(pi) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(activityIntent) }
        }
    }

    private fun updateTile(
        isActive: Boolean,
        subtitleText: String?,
        hasSubscriptions: Boolean,
    ) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.app_name)
        tile.state = when {
            !hasSubscriptions -> Tile.STATE_UNAVAILABLE
            isActive -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleText ?: when (tile.state) {
                Tile.STATE_ACTIVE -> getString(R.string.status_connected)
                Tile.STATE_UNAVAILABLE -> getString(R.string.status_no_subs)
                else -> getString(R.string.status_disconnected)
            }
        }
        tile.updateTile()
    }

    companion object {
        const val DEBOUNCE_MS = 600L
        private const val TILE_ACTIVITY_REQ_CODE = 4207
    }
}
