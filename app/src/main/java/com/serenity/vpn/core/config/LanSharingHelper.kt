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

    /** Returns the first non-loopback site-local IPv4 address for display, or `null` if offline. */
    fun getLocalIpv4Address(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        for (iface in interfaces) {
            if (!iface.isUp || iface.isLoopback) continue
            for (addr in iface.inetAddresses) {
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    return@runCatching addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()
}
