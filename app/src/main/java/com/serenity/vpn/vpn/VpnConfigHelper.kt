package com.serenity.vpn.vpn

import android.content.Context
import java.io.File

/**
 * Shared helper for validating persisted VPN configuration files across receivers and tile service.
 */
object VpnConfigHelper {
    const val ACTIVE_CONFIG_FILE = "last_active_config.json"
    const val HAS_NODES_FLAG_FILE = "has_nodes.flag"

    fun isValidConfigFile(file: File): Boolean {
        if (!file.exists() || file.length() <= 10L) return false
        return runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(32)
                val n = input.read(buf)
                n > 0 && String(buf, 0, n, Charsets.UTF_8).trimStart().startsWith("{")
            }
        }.getOrDefault(false)
    }

    fun hasValidConfigOrNodes(context: Context): Boolean {
        val filesDir = context.filesDir
        return isValidConfigFile(File(filesDir, ACTIVE_CONFIG_FILE)) ||
            File(filesDir, HAS_NODES_FLAG_FILE).exists()
    }
}
