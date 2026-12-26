package com.serenity.vpn.vpn

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.content.ContextCompat
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R
import com.serenity.vpn.ui.i18n.localizedFor
import java.io.File

/**
 * Quick Settings tile with monotonic 600ms double-tap debounce and API 34+ safe launch.
 */
class SereneTileService : TileService() {
    private var lastClickElapsedMs: Long = 0L

    override fun onStartListening() {
        super.onStartListening()
        val hasSubs = hasValidSubscription()
        val isActive = readPersistedState() == SereneVpnService.STATE_CONNECTED &&
            SereneVpnService.isTunnelProcessAlive(this)
        updateTile(isActive = isActive && hasSubs, subtitleText = null, hasSubscriptions = hasSubs)
    }

    private fun readPersistedState(): String {
        val file = File(filesDir, SereneVpnService.TILE_STATE_FILE)
        return if (file.exists()) {
            runCatching { file.readText(Charsets.UTF_8).trim() }
                .onFailure { Log.w(LOG_TAG, "readPersistedState failed: ${it.message}") }
                .getOrDefault(SereneVpnService.STATE_DISCONNECTED)
        } else {
            SereneVpnService.STATE_DISCONNECTED
        }
    }

    private fun hasValidSubscription(): Boolean = VpnConfigHelper.hasValidConfigOrNodes(this)

    override fun onClick() {
        super.onClick()
        val now = SystemClock.elapsedRealtime()
        if (lastClickElapsedMs > 0L && now - lastClickElapsedMs < DEBOUNCE_MS) return
        lastClickElapsedMs = now

        if (!hasValidSubscription()) {
            updateTile(isActive = false, subtitleText = null, hasSubscriptions = false)
            return
        }

        val prepareIntent = runCatching { VpnService.prepare(this) }
            .onFailure { Log.w(LOG_TAG, "VpnService.prepare failed: ${it.message}") }
            .getOrNull()
        if (prepareIntent != null) {
            launchMainActivity()
            return
        }

        val currentActive = readPersistedState() == SereneVpnService.STATE_CONNECTED &&
            SereneVpnService.isTunnelProcessAlive(this)
        val locCtx = localizedFor()
        if (currentActive) {
            val stopIntent = Intent(this, SereneVpnService::class.java).apply {
                action = SereneVpnService.ACTION_STOP
            }
            val stopped = runCatching {
                ContextCompat.startForegroundService(this, stopIntent)
            }.onFailure {
                Log.w(LOG_TAG, "ACTION_STOP failed: ${it.message}")
            }.isSuccess
            if (stopped) {
                updateTile(isActive = false, subtitleText = locCtx.getString(R.string.status_disconnecting), hasSubscriptions = true)
            } else {
                val stillAlive = SereneVpnService.isTunnelProcessAlive(this)
                updateTile(isActive = stillAlive, subtitleText = null, hasSubscriptions = true)
            }
        } else {
            val startIntent = Intent(this, SereneVpnService::class.java).apply {
                putExtra(SereneVpnService.EXTRA_ACTIVE_LABEL, locCtx.getString(R.string.mode_auto))
            }
            val started = runCatching {
                ContextCompat.startForegroundService(this, startIntent)
            }.onFailure {
                Log.w(LOG_TAG, "startForegroundService failed: ${it.message}")
            }.isSuccess
            if (started) {
                updateTile(isActive = true, subtitleText = locCtx.getString(R.string.status_connecting), hasSubscriptions = true)
            } else {
                updateTile(isActive = false, subtitleText = null, hasSubscriptions = true)
            }
        }
    }

    private fun launchMainActivity() {
        val activityIntent = Intent(this, VpnPermissionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pi = PendingIntent.getActivity(
            this,
            TILE_ACTIVITY_REQ_CODE,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { startActivityAndCollapse(pi) }
                .onFailure { Log.w(LOG_TAG, "startActivityAndCollapse(PI) failed: ${it.message}") }
        } else {
            @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(activityIntent) }
                .onFailure { Log.w(LOG_TAG, "startActivityAndCollapse failed: ${it.message}") }
        }
    }

    private fun updateTile(
        isActive: Boolean,
        subtitleText: String?,
        hasSubscriptions: Boolean,
    ) {
        val tile = qsTile ?: return
        val locCtx = localizedFor()
        tile.label = locCtx.getString(R.string.app_name)
        tile.state = when {
            !hasSubscriptions -> Tile.STATE_UNAVAILABLE
            isActive -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleText ?: when (tile.state) {
                Tile.STATE_ACTIVE -> locCtx.getString(R.string.status_connected)
                Tile.STATE_UNAVAILABLE -> locCtx.getString(R.string.status_no_subs)
                else -> locCtx.getString(R.string.status_disconnected)
            }
        }
        tile.updateTile()
    }

    companion object {
        private const val LOG_TAG = "SereneTileService"
        const val DEBOUNCE_MS = 600L
        private const val TILE_ACTIVITY_REQ_CODE = 4207
    }
}
