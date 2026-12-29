package com.serenity.vpn.vpn

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.StringIterator
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface as JavaNetworkInterface
import java.util.Collections

/**
 * Pure Android-to-`libbox` network interface utilities:
 * - Resolves the active physical (non-VPN) underlying [Network]
 * - Builds Go-compatible `net.Flags` bitmasks expected by `sing-box`
 * - Enumerates UP physical interfaces with DNS servers, gateways, and metered state,
 *   always placing the default physical interface first and excluding `tun*`/loopback
 */
internal object AndroidNetworkHelper {
    // Go net.Flags bit positions used by sing-box / libbox
    private const val GO_FLAG_UP = 1
    private const val GO_FLAG_LOOPBACK = 4
    private const val GO_FLAG_POINT_TO_POINT = 8
    private const val GO_FLAG_MULTICAST = 16
    private const val GO_FLAG_RUNNING = 32

    @Suppress("DEPRECATION")
    fun findUnderlyingNetwork(cm: ConnectivityManager): Network? = runCatching {
        val active = cm.activeNetwork
        var activeFallback: Network? = null
        if (active != null) {
            val activeCaps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull()
            if (activeCaps != null &&
                !activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ) {
                if (activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    return@runCatching active
                }
                activeFallback = active
            }
        }
        var fallback: Network? = activeFallback
        for (net in cm.allNetworks) {
            val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return@runCatching net
            if (fallback == null) fallback = net
        }
        fallback
    }.getOrNull()

    @Suppress("DEPRECATION")
    fun collectPhysicalInterfaces(
        cm: ConnectivityManager?,
        stringIteratorFactory: (List<String>) -> StringIterator,
    ): List<NetworkInterface> {
        val result = mutableListOf<NetworkInterface>()
        val defaultNet = cm?.let { findUnderlyingNetwork(it) }
        val defaultIfName = defaultNet?.let {
            runCatching { cm.getLinkProperties(it)?.interfaceName }.getOrNull()
        }
        val netByIfName = HashMap<String, Network>()
        if (cm != null) {
            runCatching {
                for (net in cm.allNetworks) {
                    val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                    val name = runCatching { cm.getLinkProperties(net)?.interfaceName }.getOrNull() ?: continue
                    if (name.isNotBlank() && !name.startsWith("tun")) {
                        netByIfName[name] = net
                    }
                }
            }
        }

        val seenIfNames = HashSet<String>()
        val raw = runCatching { JavaNetworkInterface.getNetworkInterfaces() }.getOrNull()
        if (raw != null) {
            for (iface in Collections.list(raw)) {
                val ifName = iface.name.orEmpty()
                if (ifName.isBlank() || ifName.startsWith("tun")) continue
                val isUp = runCatching { iface.isUp }.getOrDefault(false)
                val isLoopback = runCatching { iface.isLoopback }.getOrDefault(false)
                if (!isUp || isLoopback) continue

                val rawAddresses = runCatching { iface.interfaceAddresses }.getOrNull() ?: continue
                val addresses = rawAddresses.mapNotNull { ia ->
                    val addr = ia.address
                    val host = when (addr) {
                        is Inet4Address -> addr.hostAddress
                        is Inet6Address -> addr.hostAddress?.substringBefore('%')
                        else -> null
                    } ?: return@mapNotNull null
                    "$host/${ia.networkPrefixLength}"
                }
                if (addresses.isEmpty()) continue

                val androidNet = netByIfName[ifName]
                val linkProps = if (cm != null && androidNet != null) {
                    runCatching { cm.getLinkProperties(androidNet) }.getOrNull()
                } else null
                val caps = if (cm != null && androidNet != null) {
                    runCatching { cm.getNetworkCapabilities(androidNet) }.getOrNull()
                } else null

                val dnsServers = linkProps?.dnsServers
                    ?.mapNotNull { it.hostAddress?.substringBefore('%') }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val gateways = linkProps?.routes
                    ?.filter { it.isDefaultRoute }
                    ?.mapNotNull { it.gateway?.hostAddress?.substringBefore('%') }
                    ?.filter { it.isNotBlank() && it != "0.0.0.0" && it != "::" }
                    ?.distinct()
                    .orEmpty()

                val libIf = NetworkInterface().apply {
                    index = iface.index
                    mtu = runCatching { iface.mtu }.getOrDefault(1500)
                    name = ifName
                    this.addresses = stringIteratorFactory(addresses)
                    if (dnsServers.isNotEmpty()) {
                        this.dnsServer = stringIteratorFactory(dnsServers)
                    }
                    if (gateways.isNotEmpty()) {
                        this.gateway = stringIteratorFactory(gateways)
                    }
                    metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
                    flags = buildGoFlags(iface)
                    type = inferInterfaceType(ifName)
                }
                seenIfNames.add(ifName)
                if (ifName == defaultIfName) {
                    result.add(0, libIf)
                } else {
                    result.add(libIf)
                }
            }
        }

        // Fallback for OEM ROMs (Xiaomi HyperOS, Nothing OS, etc.) where JavaNetworkInterface
        // omits active cellular/Wi-Fi interfaces due to stricter SELinux/getifaddrs restrictions.
        if (cm != null) {
            for ((ifName, androidNet) in netByIfName) {
                if (ifName in seenIfNames) continue
                val linkProps = runCatching { cm.getLinkProperties(androidNet) }.getOrNull() ?: continue
                val addresses = linkProps.linkAddresses.mapNotNull { la ->
                    val addr = la.address ?: return@mapNotNull null
                    val host = when (addr) {
                        is Inet4Address -> addr.hostAddress
                        is Inet6Address -> addr.hostAddress?.substringBefore('%')
                        else -> null
                    } ?: return@mapNotNull null
                    "$host/${la.prefixLength}"
                }
                if (addresses.isEmpty()) continue
                val caps = runCatching { cm.getNetworkCapabilities(androidNet) }.getOrNull()
                val dnsServers = linkProps.dnsServers
                    .mapNotNull { it.hostAddress?.substringBefore('%') }
                    .filter { it.isNotBlank() }
                val gateways = linkProps.routes
                    .filter { it.isDefaultRoute }
                    .mapNotNull { it.gateway?.hostAddress?.substringBefore('%') }
                    .filter { it.isNotBlank() && it != "0.0.0.0" && it != "::" }
                    .distinct()
                val ifIndex = runCatching { JavaNetworkInterface.getByName(ifName)?.index ?: -1 }
                    .getOrDefault(-1)
                    .let { if (it >= 0) it else readSysfsIfIndex(ifName) }
                val libIf = NetworkInterface().apply {
                    index = ifIndex
                    mtu = linkProps.mtu.takeIf { it > 0 } ?: 1500
                    name = ifName
                    this.addresses = stringIteratorFactory(addresses)
                    if (dnsServers.isNotEmpty()) {
                        this.dnsServer = stringIteratorFactory(dnsServers)
                    }
                    if (gateways.isNotEmpty()) {
                        this.gateway = stringIteratorFactory(gateways)
                    }
                    metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
                    flags = GO_FLAG_UP or GO_FLAG_RUNNING or GO_FLAG_MULTICAST
                    type = inferInterfaceType(ifName)
                }
                if (ifName == defaultIfName) {
                    result.add(0, libIf)
                } else {
                    result.add(libIf)
                }
            }
        }
        return result
    }

    internal fun readSysfsIfIndex(ifName: String): Int = runCatching {
        java.io.File("/sys/class/net/$ifName/ifindex").readText(Charsets.UTF_8).trim().toIntOrNull() ?: -1
    }.getOrDefault(-1)

    fun buildGoFlags(iface: JavaNetworkInterface): Int {
        var f = 0
        runCatching {
            if (iface.isUp) f = f or GO_FLAG_UP or GO_FLAG_RUNNING
            if (iface.isLoopback) f = f or GO_FLAG_LOOPBACK
            if (iface.isPointToPoint) f = f or GO_FLAG_POINT_TO_POINT
            if (iface.supportsMulticast()) f = f or GO_FLAG_MULTICAST
        }
        return f
    }

    fun inferInterfaceType(name: String): Int = when {
        name.startsWith("wlan") || name.startsWith("ap") -> Libbox.InterfaceTypeWIFI
        name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp") ->
            Libbox.InterfaceTypeCellular
        name.startsWith("eth") -> Libbox.InterfaceTypeEthernet
        else -> Libbox.InterfaceTypeOther
    }

    fun isIpLiteral(host: String): Boolean = com.serenity.vpn.core.util.NetworkAddressUtil.isIpLiteral(host)
}
