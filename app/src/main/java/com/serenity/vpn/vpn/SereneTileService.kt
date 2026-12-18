package com.serenity.vpn.vpn

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.serenity.vpn.MainActivity
import com.serenity.vpn.R

/**
 * Quick Settings tile with strict 600ms double-tap debounce.
 */
class SereneTileService : TileService() {
    private var lastClickMs: Long = 0L

    override fun onStartListening() {
        super.onStartListening()
        updateTile(isActive = false, subtitleText = null, hasSubscriptions = true)
    }

    override fun onClick() {
        super.onClick()
        val now = System.currentTimeMillis()
        if (now - lastClickMs < DEBOUNCE_MS) return
        lastClickMs = now

        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            val activityIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            @Suppress("DEPRECATION")
            startActivityAndCollapse(activityIntent)
            return
        }

        val currentActive = qsTile?.state == Tile.STATE_ACTIVE
        val svcIntent = Intent(this, SereneVpnService::class.java).apply {
            action = if (currentActive) SereneVpnService.ACTION_STOP else null
        }
        if (currentActive) {
            startService(svcIntent)
            updateTile(isActive = false, subtitleText = null, hasSubscriptions = true)
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svcIntent)
            } else {
                startService(svcIntent)
            }
            updateTile(isActive = true, subtitleText = "автовыбор", hasSubscriptions = true)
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
                Tile.STATE_UNAVAILABLE -> "нет подписок"
                else -> getString(R.string.status_disconnected)
            }
        }
        tile.updateTile()
    }

    companion object {
        const val DEBOUNCE_MS = 600L
    }
}
