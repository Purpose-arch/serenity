package com.serenity.vpn.core.util

/**
 * Pure-JVM network address helpers usable from `core` without depending on Android/VPN classes.
 */
object NetworkAddressUtil {
    fun isIpLiteral(host: String): Boolean {
        val h = host.trim().trim('[', ']')
        if (h.isEmpty()) return false
        if (h.contains(':')) return true
        val parts = h.split('.')
        return parts.size == 4 && parts.all { part ->
            val n = part.toIntOrNull()
            n != null && n in 0..255
        }
    }
}
