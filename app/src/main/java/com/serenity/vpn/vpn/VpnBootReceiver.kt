package com.serenity.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.UserManager
import java.io.File

/**
 * Restores the VPN tunnel automatically after reboot or app update
 * whenever the user had left the VPN connected.
 */
class VpnBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        // Avoid accessing credential-encrypted storage before unlock on Direct Boot devices.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val um = context.getSystemService(UserManager::class.java)
            if (um != null && !um.isUserUnlocked) return
        }

        val desired = runCatching { VpnKeepAlive.isDesiredConnected(context) }.getOrDefault(false)
        if (!desired) return

        val configFile = runCatching { File(context.filesDir, "last_active_config.json") }.getOrNull() ?: return
        if (!isReadableJsonConfig(configFile)) return

        val needsPrepare = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)
        if (needsPrepare) return

        runCatching {
            VpnKeepAlive.scheduleWatchdog(context)
            VpnKeepAlive.startServiceCompat(context)
        }
    }

    private fun isReadableJsonConfig(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() < 10L) return false
        val head = file.inputStream().use { input ->
            val buf = ByteArray(64)
            val n = input.read(buf)
            if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
        }
        head.trimStart().startsWith("{")
    }.getOrDefault(false)

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
        )
    }
}
