package com.serenity.vpn.core.config

import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

/**
 * Generates cryptographically strong credentials and resolves the local LAN IPv4 address
 * for opt-in LAN / Hotspot SOCKS5 proxy sharing (`P2-05`).
 */
object LanSharingHelper {
    const val DEFAULT_PORT = 10808
    const val DEFAULT_USER = "serenity"
    private const val PASSWORD_ALPHABET = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PASSWORD_LENGTH = 16
    private val random = SecureRandom()

    fun generatePassword(length: Int = PASSWORD_LENGTH): String {
        val safeLen = length.coerceAtLeast(12)
        return buildString(safeLen) {
            repeat(safeLen) {
                append(PASSWORD_ALPHABET[random.nextInt(PASSWORD_ALPHABET.length)])
            }
        }
    }

    fun resolveEffectivePort(
        requestedPort: Int,
        hevTunnelEnabled: Boolean,
        hevSocks5Port: Int = DEFAULT_PORT,
    ): Int {
        val safeRequested = requestedPort.coerceIn(1024, 65535)
        val safeHevPort = hevSocks5Port.coerceIn(1024, 65535)
        return if (hevTunnelEnabled && safeRequested == safeHevPort) {
            if (safeHevPort < 65535) safeHevPort + 1 else safeHevPort - 1
        } else {
            safeRequested
        }
    }

    private fun interfacePriority(name: String): Int = when {
        name.startsWith("ap") || name.startsWith("softap") || name.startsWith("swlan") -> 0
        name == "wlan1" || name == "wlan2" -> 1
        name.startsWith("rndis") || name.startsWith("usb") || name.startsWith("bt-pan") -> 2
        name.startsWith("wlan") || name.startsWith("eth") -> 3
        else -> 4
    }

    private fun isIgnoredInterface(name: String): Boolean =
        name.startsWith("tun") ||
            name.startsWith("ppp") ||
            name.startsWith("rmnet") ||
            name.startsWith("dummy") ||
            name.startsWith("lo")

    /**
     * Returns the best site-local IPv4 address for display, prioritizing Android
     * hotspot/tethering interfaces (`ap*`, `swlan*`, `wlan1`, `rndis*`) over Wi-Fi.
     */
    fun getLocalIpv4Address(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        val candidates = ArrayList<Pair<Int, String>>()
        for (iface in interfaces) {
            val name = iface.name.orEmpty().lowercase()
            if (!iface.isUp || iface.isLoopback || isIgnoredInterface(name)) continue
            val priority = interfacePriority(name)
            for (addr in iface.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    addr.hostAddress?.let { candidates.add(priority to it) }
                }
            }
        }
        candidates.minByOrNull { it.first }?.second
    }.getOrNull()
}
