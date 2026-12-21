package com.serenity.vpn.vpn

import android.content.Context
import com.serenity.vpn.data.ActiveTunnelBundle
import com.serenity.vpn.data.SerenityStore
import java.io.File
import kotlinx.serialization.json.Json

/**
 * Shared helper for validating and reading persisted VPN configuration files across
 * receivers, tile service, and `:bg` (`SereneVpnService`).
 */
object VpnConfigHelper {
    const val ACTIVE_BUNDLE_FILE = SerenityStore.ACTIVE_BUNDLE_FILE
    const val ACTIVE_CONFIG_FILE = "last_active_config.json"
    const val HAS_NODES_FLAG_FILE = "has_nodes.flag"

    private val bundleJson = Json { ignoreUnknownKeys = true }

    fun readActiveBundle(filesDir: File): ActiveTunnelBundle? {
        val bundleFile = File(filesDir, ACTIVE_BUNDLE_FILE)
        if (!bundleFile.exists() || bundleFile.length() < 10L) return null
        return runCatching {
            val raw = bundleFile.readText(Charsets.UTF_8)
            bundleJson.decodeFromString(ActiveTunnelBundle.serializer(), raw)
        }.getOrNull()?.takeIf { it.configJson.trimStart().startsWith("{") }
    }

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
        return isValidConfigFile(File(filesDir, ACTIVE_BUNDLE_FILE)) ||
            isValidConfigFile(File(filesDir, ACTIVE_CONFIG_FILE)) ||
            File(filesDir, HAS_NODES_FLAG_FILE).exists()
    }
}
