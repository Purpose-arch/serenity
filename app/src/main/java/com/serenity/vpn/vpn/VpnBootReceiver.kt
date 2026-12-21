package com.serenity.vpn.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.UserManager
import android.util.Log
import java.io.File

/**
 * Restores the VPN tunnel automatically after reboot or app update
 * whenever the user had left the VPN connected.
 */
class VpnBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val um = context.getSystemService(UserManager::class.java)
        if (um != null && !um.isUserUnlocked) return

        val desired = runCatching { VpnKeepAlive.isDesiredConnected(context) }
            .onFailure { Log.w(LOG_TAG, "isDesiredConnected failed: ${it.message}") }
            .getOrDefault(false)
        if (!desired) return

        val hasValidBundleOrConfig = VpnConfigHelper.isValidConfigFile(File(context.filesDir, VpnConfigHelper.ACTIVE_BUNDLE_FILE)) ||
            VpnConfigHelper.isValidConfigFile(File(context.filesDir, VpnConfigHelper.ACTIVE_CONFIG_FILE))
        if (!hasValidBundleOrConfig) return

        val needsPrepare = runCatching { VpnService.prepare(context) != null }.getOrDefault(true)
        if (needsPrepare) return

        runCatching {
            VpnKeepAlive.scheduleWatchdog(context)
            VpnKeepAlive.startServiceCompat(context)
        }.onFailure {
            Log.w(LOG_TAG, "boot restore failed: ${it.message}")
        }
    }

    companion object {
        private const val LOG_TAG = "VpnBootReceiver"
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
