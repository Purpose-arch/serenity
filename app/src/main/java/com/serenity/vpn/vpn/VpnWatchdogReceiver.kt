package com.serenity.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

/**
 * Periodic AlarmManager watchdog running in `:bg`.
 * If the user wants VPN connected and the service was killed silently by the OS/OEM,
 * this restarts it and re-arms the next heartbeat.
 */
class VpnWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val desired = runCatching { VpnKeepAlive.isDesiredConnected(context) }
            .onFailure { Log.w(LOG_TAG, "isDesiredConnected failed: ${it.message}") }
            .getOrDefault(false)
        if (!desired) {
            runCatching { VpnKeepAlive.cancelWatchdog(context) }
            return
        }

        val hasValidBundleOrConfig = VpnConfigHelper.isValidConfigFile(File(context.filesDir, VpnConfigHelper.ACTIVE_BUNDLE_FILE)) ||
            VpnConfigHelper.isValidConfigFile(File(context.filesDir, VpnConfigHelper.ACTIVE_CONFIG_FILE))
        if (!hasValidBundleOrConfig) return

        runCatching { VpnKeepAlive.scheduleWatchdog(context) }
            .onFailure { Log.w(LOG_TAG, "scheduleWatchdog failed: ${it.message}") }

        val state = runCatching {
            File(context.filesDir, SereneVpnService.TILE_STATE_FILE).readText(Charsets.UTF_8).trim()
        }.getOrDefault(SereneVpnService.STATE_DISCONNECTED)

        val forceRestart = intent?.action == ACTION_RESTART_NOW
        val processAlive = SereneVpnService.isTunnelProcessAlive(context)
        if (state == SereneVpnService.STATE_CONNECTED && processAlive && !forceRestart) {
            runCatching { VpnKeepAlive.cancelQuickRestart(context) }
            return
        }

        if (android.net.VpnService.prepare(context) != null) {
            Log.i(LOG_TAG, "VPN permission revoked; cancelling watchdog")
            runCatching { VpnKeepAlive.setDesiredConnected(context, false) }
            runCatching { VpnKeepAlive.cancelWatchdog(context) }
            runCatching { VpnKeepAlive.cancelQuickRestart(context) }
            return
        }

        runCatching {
            VpnKeepAlive.startServiceCompat(context, action = SereneVpnService.ACTION_RECONNECT)
        }.onFailure {
            Log.w(LOG_TAG, "watchdog restart failed: ${it.message}")
        }
    }

    companion object {
        private const val LOG_TAG = "VpnWatchdogReceiver"
        const val ACTION_HEARTBEAT = "com.serenity.vpn.action.WATCHDOG_HEARTBEAT"
        const val ACTION_RESTART_NOW = "com.serenity.vpn.action.WATCHDOG_RESTART_NOW"
    }
}
