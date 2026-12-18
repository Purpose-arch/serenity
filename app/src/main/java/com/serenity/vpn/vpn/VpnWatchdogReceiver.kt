package com.serenity.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.io.File

/**
 * Periodic AlarmManager watchdog running in `:bg`.
 * If the user wants VPN connected and the service was killed silently by the OS/OEM,
 * this restarts it and re-arms the next heartbeat.
 */
class VpnWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!VpnKeepAlive.isDesiredConnected(context)) {
            VpnKeepAlive.cancelWatchdog(context)
            return
        }
        val configFile = File(context.filesDir, "last_active_config.json")
        if (!configFile.exists() || configFile.length() < 10L) {
            return
        }
        VpnKeepAlive.scheduleWatchdog(context)
        val state = runCatching {
            File(context.filesDir, SereneVpnService.TILE_STATE_FILE).readText(Charsets.UTF_8).trim()
        }.getOrDefault(SereneVpnService.STATE_DISCONNECTED)
        if (state != SereneVpnService.STATE_CONNECTED || intent?.action == ACTION_RESTART_NOW) {
            VpnKeepAlive.startServiceCompat(context, action = SereneVpnService.ACTION_RECONNECT)
        }
    }

    companion object {
        const val ACTION_HEARTBEAT = "com.serenity.vpn.action.WATCHDOG_HEARTBEAT"
        const val ACTION_RESTART_NOW = "com.serenity.vpn.action.WATCHDOG_RESTART_NOW"
    }
}
