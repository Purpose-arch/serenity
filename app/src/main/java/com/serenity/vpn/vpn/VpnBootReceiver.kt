package com.serenity.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import java.io.File

/**
 * Restores the VPN tunnel automatically after reboot or app update
 * whenever the user had left the VPN connected.
 */
class VpnBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        if (!VpnKeepAlive.isDesiredConnected(context)) return
        val configFile = File(context.filesDir, "last_active_config.json")
        if (!configFile.exists() || configFile.length() < 10L) return
        if (VpnService.prepare(context) != null) return

        VpnKeepAlive.scheduleWatchdog(context)
        VpnKeepAlive.startServiceCompat(context)
    }
}
