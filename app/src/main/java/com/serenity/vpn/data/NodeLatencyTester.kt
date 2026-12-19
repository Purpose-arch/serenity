package com.serenity.vpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import java.io.BufferedReader
import java.io.InputStreamReader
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
 * Two-stage, TSPU-aware server latency & liveness probe tuned for Russian networks:
 * 1. Binds sockets directly to the physical (non-VPN) [Network] and prefers IPv4 to avoid
 *    broken carrier IPv6 blackholes.
 * 2. Performs a REAL **TCP + TLS ClientHello with the node's actual SNI** (and for WS/HTTPUpgrade/
 *    XHTTP nodes over TLS, sends a lightweight HTTP/1.1 probe to catch dead CDN origins returning
 *    502/503/504 or silent drops).
 * 3. **Phase 2 reliability verification**: re-probes the fastest [TOP_VERIFY_COUNT] nodes with a
 *    second sample. If a node fails the second probe, it is demoted to [TIMEOUT_MS] so flaky
 *    "ghost-fast" servers never sit at the top of the list.
 * 4. Reports honest end-to-end RTT (no artificial halving of TLS handshake time).
 */
object NodeLatencyTester {
    const val TIMEOUT_MS = -1
    private const val MAX_CONCURRENCY = 12
    private const val DEFAULT_TIMEOUT_MS = 2200
    private const val VERIFY_TIMEOUT_MS = 2000
    private const val TOP_VERIFY_COUNT = 10
    private const val SUSPICIOUS_FAST_TCP_MS = 8
    private const val PROGRESS_INTERVAL_MS = 500L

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

        // Phase 1: Parallel initial sweep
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

        // Phase 2: Re-verify the fastest candidates to eliminate flaky / ghost-fast nodes
        val topCandidates = uniqueNodes
            .mapNotNull { n ->
                val ms = results[n.nodeId]
                if (ms != null && ms > 0) n to ms else null
            }
            .sortedBy { it.second }
            .take(TOP_VERIFY_COUNT)

        if (topCandidates.isNotEmpty()) {
            coroutineScope {
                topCandidates.map { (node, firstMs) ->
                    async {
                        semaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            val secondMs = try {
                                measureNodeRtt(node, physicalNetwork, VERIFY_TIMEOUT_MS, dnsCache, dnsMisses)
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                null
                            }
                            results[node.nodeId] = if (secondMs != null && secondMs > 0) {
                                // Honest average weighted slightly toward the slower sample to penalize jitter
                                (firstMs + secondMs * 2) / 3
                            } else {
                                TIMEOUT_MS
                            }
                        }
                    }
                }.awaitAll()
            }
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
        val transport = node.transport.trim().lowercase()
        val httpHost = p["host"].orEmpty().trim()
        val sniHost = p["sni"].orEmpty()
            .ifBlank { p["serverName"].orEmpty() }
            .ifBlank { httpHost }
            .trim()
            .ifBlank { host }
        val path = p["path"].orEmpty().trim().ifBlank { "/" }

        val expectsTls = security == "tls" ||
            security == "reality" ||
            node.protocol == NodeProtocol.TROJAN ||
            (node.port == 443 && node.protocol != NodeProtocol.SHADOWSOCKS)

        val checkHttpOrigin = expectsTls &&
            security != "reality" &&
            (transport == "ws" || transport == "httpupgrade" || transport == "xhttp")

        return measureSingleSample(
            sniHost = sniHost,
            httpHost = httpHost.ifBlank { sniHost },
            httpPath = if (path.startsWith("/")) path else "/$path",
            address = resolved,
            port = port,
            physicalNetwork = physicalNetwork,
            timeoutMs = timeoutMs,
            alwaysVerifyTls = expectsTls,
            checkHttpOrigin = checkHttpOrigin,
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
        httpHost: String,
        httpPath: String,
        address: InetAddress,
        port: Int,
        physicalNetwork: Network?,
        timeoutMs: Int,
        alwaysVerifyTls: Boolean,
        checkHttpOrigin: Boolean,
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
                        if (checkHttpOrigin) {
                            verifyHttpOriginAlive(createdSsl, httpHost, httpPath)
                        } else {
                            true
                        }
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
                    ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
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

    /**
     * Sends a lightweight HTTP/1.1 probe for WS/HTTPUpgrade/XHTTP nodes behind a CDN.
     * Rejects dead origins (502/503/504) or silent connection drops.
     */
    private fun verifyHttpOriginAlive(
        ssl: SSLSocket,
        host: String,
        path: String,
    ): Boolean {
        val safePath = path.replace("\r", "").replace("\n", "")
        val safeHost = host.replace("\r", "").replace("\n", "")
        val request = buildString {
            append("GET ").append(safePath).append(" HTTP/1.1\r\n")
            append("Host: ").append(safeHost).append("\r\n")
            append("User-Agent: Mozilla/5.0\r\n")
            append("Connection: close\r\n\r\n")
        }
        val out = ssl.outputStream
        out.write(request.toByteArray(Charsets.US_ASCII))
        out.flush()
        val statusLine = BufferedReader(InputStreamReader(ssl.inputStream, Charsets.US_ASCII)).readLine()
            ?: return false
        if (!statusLine.startsWith("HTTP/")) return false
        val code = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: return false
        return code !in 502..504
    }

    private fun resolvePublicAddress(host: String, physicalNetwork: Network?): InetAddress? {
        val addresses = runCatching {
            if (physicalNetwork != null) {
                physicalNetwork.getAllByName(host)
            } else {
                InetAddress.getAllByName(host)
            }
        }.getOrNull().orEmpty()
        val valid = addresses.filter { !isSyntheticOrLoopback(it) }
        return valid.firstOrNull { it is Inet4Address } ?: valid.firstOrNull()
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
