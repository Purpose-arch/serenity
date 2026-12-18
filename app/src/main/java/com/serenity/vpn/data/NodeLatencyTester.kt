package com.serenity.vpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Real-world proxy node RTT probe running strictly off the main thread:
 * - Binds sockets to the underlying physical (non-VPN) [Network] when available so
 *   probes never terminate inside local `tun0` in 1–4 ms.
 * - Filters out FakeIP (`198.18.0.0/15`), local TUN (`172.19.0.0/30`), loopback, and
 *   unspecified addresses returned by poisoned/intercepted resolvers.
 * - Measures real TCP + TLS handshake round-trip time (with SNI) for TLS/443/VLESS/
 *   Trojan/VMess nodes, or when a bare TCP handshake finishes suspiciously fast
 *   (`<= 5 ms` from a middlebox/transparent proxy SYN-ACK).
 * - Uses 2 samples and takes the median to stabilize rankings without overloading mobile links.
 *
 * Security note: The timing-only SSLContext transmits zero user data or credentials;
 * it exists solely to complete a TLS handshake and measure remote server response RTT.
 */
object NodeLatencyTester {
    private const val MAX_CONCURRENCY = 6
    private const val DEFAULT_TIMEOUT_MS = 3000
    private const val SUSPICIOUS_FAST_TCP_MS = 5
    private const val SAMPLE_COUNT = 2

    private val timingSslFactory by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }.socketFactory
    }

    suspend fun measureAll(
        context: Context,
        nodes: List<Node>,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    ): Map<String, Int?> = withContext(Dispatchers.IO) {
        if (nodes.isEmpty()) return@withContext emptyMap()
        val physicalNetwork = findPhysicalNetwork(context)
        val semaphore = Semaphore(MAX_CONCURRENCY)
        coroutineScope {
            nodes.map { node ->
                async {
                    semaphore.withPermit {
                        node.nodeId to measureNodeRtt(node, physicalNetwork, timeoutMs)
                    }
                }
            }.awaitAll().toMap()
        }
    }

    private fun findPhysicalNetwork(context: Context): Network? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val candidates = runCatching { cm.allNetworks.toList() }.getOrDefault(emptyList())
        var fallbackInternet: Network? = null
        for (net in candidates) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                return net
            }
            if (fallbackInternet == null) fallbackInternet = net
        }
        return fallbackInternet
    }

    private fun measureNodeRtt(
        node: Node,
        physicalNetwork: Network?,
        timeoutMs: Int,
    ): Int? {
        val host = node.server.trim()
        val port = node.port
        if (host.isBlank() || port !in 1..65535) return null

        val resolved = resolvePublicAddress(host, physicalNetwork) ?: return null
        val preferTls = shouldMeasureTls(node)
        val samples = ArrayList<Int>(SAMPLE_COUNT)

        repeat(SAMPLE_COUNT) { idx ->
            val rtt = measureSingleSample(
                originalHost = host,
                address = resolved,
                port = port,
                physicalNetwork = physicalNetwork,
                timeoutMs = timeoutMs,
                preferTls = preferTls,
            )
            if (rtt != null) {
                samples.add(rtt)
            } else if (idx == 0) {
                return null
            }
        }
        return median(samples)
    }

    private fun measureSingleSample(
        originalHost: String,
        address: InetAddress,
        port: Int,
        physicalNetwork: Network?,
        timeoutMs: Int,
        preferTls: Boolean,
    ): Int? = runCatching {
        val baseSocket: Socket = physicalNetwork?.socketFactory?.createSocket() ?: Socket()
        baseSocket.use { socket ->
            socket.tcpNoDelay = true
            socket.soTimeout = timeoutMs

            val startNs = System.nanoTime()
            socket.connect(InetSocketAddress(address, port), timeoutMs)
            val tcpMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)

            val shouldDoTls = preferTls || (tcpMs <= SUSPICIOUS_FAST_TCP_MS && !isPrivateLan(address))
            if (!shouldDoTls) {
                return@runCatching tcpMs
            }

            val sslSocket = runCatching {
                val created = timingSslFactory.createSocket(socket, originalHost, port, false) as SSLSocket
                if (!isLiteralIp(originalHost)) {
                    val params = created.sslParameters
                    params.serverNames = listOf(SNIHostName(originalHost))
                    created.sslParameters = params
                }
                created.soTimeout = timeoutMs
                created.startHandshake()
                created
            }.getOrNull()

            if (sslSocket != null) {
                val totalMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                runCatching { sslSocket.close() }
                totalMs
            } else {
                // Server rejected TLS (e.g. non-TLS Shadowsocks/Hysteria2 TCP); keep TCP only if realistic
                if (tcpMs > SUSPICIOUS_FAST_TCP_MS || isPrivateLan(address)) tcpMs else null
            }
        }
    }.getOrNull()

    private fun resolvePublicAddress(host: String, physicalNetwork: Network?): InetAddress? {
        val addresses = runCatching {
            if (physicalNetwork != null) {
                physicalNetwork.getAllByName(host)
            } else {
                InetAddress.getAllByName(host)
            }
        }.getOrNull().orEmpty()
        return addresses.firstOrNull { !isSyntheticOrLoopback(it) }
    }

    private fun shouldMeasureTls(node: Node): Boolean {
        if (node.port == 443 || node.port == 8443) return true
        return when (node.protocol) {
            NodeProtocol.TROJAN, NodeProtocol.VLESS, NodeProtocol.VMESS -> true
            else -> false
        }
    }

    private fun isSyntheticOrLoopback(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isAnyLocalAddress) return true
        if (addr is Inet4Address) {
            val b = addr.address.map { it.toInt() and 0xFF }
            // FakeIP range: 198.18.0.0/15
            if (b[0] == 198 && (b[1] == 18 || b[1] == 19)) return true
            // Serenity local TUN range: 172.19.0.0/30
            if (b[0] == 172 && b[1] == 19 && b[2] == 0 && b[3] <= 3) return true
        }
        return false
    }

    private fun isPrivateLan(addr: InetAddress): Boolean =
        addr.isSiteLocalAddress || addr.isLinkLocalAddress

    private fun isLiteralIp(host: String): Boolean {
        val ipv4 = host.split(".")
        if (ipv4.size == 4 && ipv4.all { it.toIntOrNull() in 0..255 }) return true
        return host.contains(":")
    }

    private fun median(values: List<Int>): Int? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2
        }
    }
}
