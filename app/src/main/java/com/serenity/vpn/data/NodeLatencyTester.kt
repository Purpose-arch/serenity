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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Real, TSPU-aware server latency probe designed for Russian network conditions:
 * - Binds sockets to the physical (non-VPN) [Network] so active tunnels don't distort results.
 * - Unlike bare TCPing (which falsely marks blocked/dead/RST'd servers as "green 50 ms"),
 *   this probe performs a REAL **TCP + TLS ClientHello with the node's actual SNI** for every
 *   TLS/REALITY/Trojan/VMess-TLS node. If TSPU/RKN drops or RSTs that SNI handshake, the node
 *   honestly reports [TIMEOUT_MS] (`-1`).
 * - Caches DNS lookups per batch so CDN-backed providers resolve each host ONCE.
 * - Uses balanced concurrency ([MAX_CONCURRENCY] = 14) so mobile/Wi-Fi routers don't drop
 *   parallel TLS handshakes and produce false timeouts.
 * - Emits live batched updates every [PROGRESS_INTERVAL_MS] for smooth UI updates.
 */
object NodeLatencyTester {
    const val TIMEOUT_MS = -1
    private const val MAX_CONCURRENCY = 14
    private const val DEFAULT_TIMEOUT_MS = 2400
    private const val SUSPICIOUS_FAST_TCP_MS = 8
    private const val PROGRESS_INTERVAL_MS = 550L

    private val timingSslFactory: SSLSocketFactory? by lazy {
        runCatching {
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
        }.getOrNull()
    }

    suspend fun measureAll(
        context: Context,
        nodes: List<Node>,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        onProgress: ((Map<String, Int>) -> Unit)? = null,
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (nodes.isEmpty()) return@withContext emptyMap()
        val uniqueNodes = nodes.distinctBy { it.nodeId }
        val appContext = context.applicationContext ?: context
        val physicalNetwork = findPhysicalNetwork(appContext)
        val dnsCache = ConcurrentHashMap<String, InetAddress>(64)
        val dnsMisses = ConcurrentHashMap.newKeySet<String>()
        val semaphore = Semaphore(MAX_CONCURRENCY)
        val results = ConcurrentHashMap<String, Int>(uniqueNodes.size)
        val lastEmitMs = AtomicLong(0L)
        val emitting = AtomicBoolean(false)

        fun maybeEmit(force: Boolean = false) {
            val callback = onProgress ?: return
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (!force && now - prev < PROGRESS_INTERVAL_MS) return
            if (!emitting.compareAndSet(false, true)) return
            try {
                lastEmitMs.set(now)
                callback(HashMap(results))
            } finally {
                emitting.set(false)
            }
        }

        coroutineScope {
            uniqueNodes.map { node ->
                async {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val rtt = try {
                            measureNodeRtt(node, physicalNetwork, timeoutMs, dnsCache, dnsMisses)
                                ?: TIMEOUT_MS
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            TIMEOUT_MS
                        }
                        results[node.nodeId] = rtt
                        maybeEmit(force = false)
                    }
                }
            }.awaitAll()
        }
        maybeEmit(force = true)
        HashMap(results)
    }

    private fun findPhysicalNetwork(context: Context): Network? = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching null
        val candidates = runCatching { cm.allNetworks.toList() }.getOrDefault(emptyList())
        var fallbackInternet: Network? = null
        for (net in candidates) {
            val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) continue
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                return@runCatching net
            }
            if (fallbackInternet == null) fallbackInternet = net
        }
        fallbackInternet
    }.getOrNull()

    private suspend fun measureNodeRtt(
        node: Node,
        physicalNetwork: Network?,
        timeoutMs: Int,
        dnsCache: ConcurrentHashMap<String, InetAddress>,
        dnsMisses: MutableSet<String>,
    ): Int? {
        val host = node.server.trim()
        val port = node.port
        if (host.isBlank() || port !in 1..65535) return null

        currentCoroutineContext().ensureActive()
        val resolved = resolveCached(host, physicalNetwork, dnsCache, dnsMisses) ?: return null

        val p = node.rawParams
        val security = p["security"].orEmpty().lowercase()
        val sniHost = p["sni"].orEmpty()
            .ifBlank { p["serverName"].orEmpty() }
            .ifBlank { p["host"].orEmpty() }
            .trim()
            .ifBlank { host }

        val expectsTls = security == "tls" ||
            security == "reality" ||
            node.protocol == NodeProtocol.TROJAN ||
            (node.port == 443 && node.protocol != NodeProtocol.SHADOWSOCKS)

        return measureSingleSample(
            sniHost = sniHost,
            address = resolved,
            port = port,
            physicalNetwork = physicalNetwork,
            timeoutMs = timeoutMs,
            alwaysVerifyTls = expectsTls,
        )
    }

    private fun resolveCached(
        host: String,
        physicalNetwork: Network?,
        dnsCache: ConcurrentHashMap<String, InetAddress>,
        dnsMisses: MutableSet<String>,
    ): InetAddress? {
        val key = host.lowercase()
        dnsCache[key]?.let { return it }
        if (key in dnsMisses) return null
        val resolved = resolvePublicAddress(host, physicalNetwork)
        if (resolved != null) {
            dnsCache[key] = resolved
        } else {
            dnsMisses.add(key)
        }
        return resolved
    }

    private suspend fun measureSingleSample(
        sniHost: String,
        address: InetAddress,
        port: Int,
        physicalNetwork: Network?,
        timeoutMs: Int,
        alwaysVerifyTls: Boolean,
    ): Int? {
        val job = currentCoroutineContext().job
        val activeSocket = AtomicReference<Socket?>(null)
        val activeSsl = AtomicReference<SSLSocket?>(null)
        val cancelHandle = job.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { activeSsl.getAndSet(null)?.close() }
                runCatching { activeSocket.getAndSet(null)?.close() }
            }
        }

        return try {
            val baseSocket: Socket = runCatching {
                physicalNetwork?.socketFactory?.createSocket() ?: Socket()
            }.getOrElse {
                return null
            }
            activeSocket.set(baseSocket)

            baseSocket.use { socket ->
                currentCoroutineContext().ensureActive()
                socket.tcpNoDelay = true
                socket.soTimeout = timeoutMs

                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(address, port), timeoutMs)
                val tcpMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)

                val shouldVerifyTls = (alwaysVerifyTls || tcpMs <= SUSPICIOUS_FAST_TCP_MS) && !isPrivateLan(address)
                val sslFactory = timingSslFactory
                if (!shouldVerifyTls || sslFactory == null) {
                    return tcpMs
                }

                currentCoroutineContext().ensureActive()
                var createdSsl: SSLSocket? = null
                val handshakeStartNs = System.nanoTime()
                val handshakeOk = try {
                    createdSsl = sslFactory.createSocket(socket, sniHost, port, false) as? SSLSocket
                    if (createdSsl != null) {
                        activeSsl.set(createdSsl)
                        if (!isLiteralIp(sniHost) && isValidSniHost(sniHost)) {
                            runCatching {
                                val params = createdSsl.sslParameters
                                params.serverNames = listOf(SNIHostName(sniHost))
                                createdSsl.sslParameters = params
                            }
                        }
                        createdSsl.soTimeout = timeoutMs
                        createdSsl.startHandshake()
                        true
                    } else {
                        false
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    false
                } finally {
                    val toClose = activeSsl.getAndSet(null) ?: createdSsl
                    if (toClose != null) {
                        runCatching { toClose.close() }
                    }
                }

                if (handshakeOk) {
                    // Report total TCP + TLS handshake RTT so REALITY/TLS nodes reflect
                    // true connection responsiveness in Russia (never inflated fake low TCPing)
                    val totalMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                    val tlsOnlyMs = ((System.nanoTime() - handshakeStartNs) / 1_000_000L).toInt().coerceAtLeast(1)
                    // Use the tighter of total RTT vs (tcpMs + tlsOnlyMs/2) for a realistic single-hop delay
                    if (totalMs > 0) minOf(totalMs, tcpMs + (tlsOnlyMs / 2).coerceAtLeast(1)) else tcpMs
                } else {
                    null
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        } finally {
            cancelHandle.dispose()
            activeSsl.set(null)
            activeSocket.set(null)
        }
    }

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

    private fun isSyntheticOrLoopback(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isAnyLocalAddress) return true
        if (addr is Inet4Address) {
            val b = addr.address
            if (b.size == 4) {
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                val b2 = b[2].toInt() and 0xFF
                val b3 = b[3].toInt() and 0xFF
                if (b0 == 198 && (b1 == 18 || b1 == 19)) return true
                if (b0 == 172 && b1 == 19 && b2 == 0 && b3 <= 3) return true
            }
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

    private fun isValidSniHost(host: String): Boolean {
        if (host.isBlank() || host.length > 253) return false
        return host.all { ch ->
            ch.isLetterOrDigit() || ch == '.' || ch == '-'
        }
    }
}
