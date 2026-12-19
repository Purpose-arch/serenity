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
        val desired = runCatching { VpnKeepAlive.isDesiredConnected(context) }.getOrDefault(false)
        if (!desired) {
            runCatching { VpnKeepAlive.cancelWatchdog(context) }
            return
        }

        val configFile = runCatching { File(context.filesDir, "last_active_config.json") }.getOrNull() ?: return
        if (!isValidConfigFile(configFile)) return

        runCatching { VpnKeepAlive.scheduleWatchdog(context) }

        val state = runCatching {
            File(context.filesDir, SereneVpnService.TILE_STATE_FILE).readText(Charsets.UTF_8).trim()
        }.getOrDefault(SereneVpnService.STATE_DISCONNECTED)

        val forceRestart = intent?.action == ACTION_RESTART_NOW
        val processAlive = SereneVpnService.isTunnelProcessAlive(context)
        if (state == SereneVpnService.STATE_CONNECTED && processAlive && !forceRestart) {
            runCatching { VpnKeepAlive.cancelQuickRestart(context) }
            return
        }

        runCatching {
            VpnKeepAlive.startServiceCompat(context, action = SereneVpnService.ACTION_RECONNECT)
        }
    }

    private fun isValidConfigFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 10L) return false
        val head = file.inputStream().use { input ->
            val buf = ByteArray(64)
            val n = input.read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }
        head.trimStart().startsWith("{")
    }.getOrDefault(false)

    companion object {
        const val ACTION_HEARTBEAT = "com.serenity.vpn.action.WATCHDOG_HEARTBEAT"
        const val ACTION_RESTART_NOW = "com.serenity.vpn.action.WATCHDOG_RESTART_NOW"
    }
}
