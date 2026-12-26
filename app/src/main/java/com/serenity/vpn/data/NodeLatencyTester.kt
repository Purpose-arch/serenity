package com.serenity.vpn.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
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
import kotlinx.coroutines.Deferred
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
 * Balanced, fast, two-stage server latency & liveness probe tuned for mobile / TSPU networks:
 * 1. Binds sockets directly to the validated physical (non-VPN) [Network] and prefers IPv4
 *    to avoid broken carrier IPv6 blackholes.
 * 2. Deduplicates DNS resolution AND Phase 1 endpoint probes ([ProbeKey]) so nodes sharing
 *    the same CDN IP/port/SNI/path aren't flooded with redundant simultaneous handshakes.
 * 3. Skips false-negative TCP probes for UDP/QUIC-only protocols ([NodeProtocol.HYSTERIA2],
 *    [NodeProtocol.TUIC]) so working QUIC servers are never falsely hidden before in-tunnel test.
 * 4. Performs a real TCP + TLS ClientHello with actual SNI (plus lightweight HTTP/1.1 origin
 *    check for WS/HTTPUpgrade/XHTTP rejecting 502–504 and Cloudflare 520–526 dead origins).
 * 5. **Phase 2 adaptive verification**: re-probes the fastest [TOP_VERIFY_COUNT] nodes with a
 *    second sample; if the two samples diverge heavily, takes a 3rd tie-breaker and reports the
 *    median. Flaky "ghost-fast" nodes that fail re-verification are demoted to [TIMEOUT_MS].
 */
object NodeLatencyTester {
    const val TIMEOUT_MS = -1
    private const val BASE_CONCURRENCY = 14
    private const val LARGE_POOL_CONCURRENCY = 18
    private const val LARGE_POOL_THRESHOLD = 40
    // Cap parallel TLS handshakes per SNI to avoid triggering TSPU 120s freeze (>3 parallel attempts / 60s).
    private const val MAX_PARALLEL_TLS_PER_SNI = 2
    const val SMART_KEEP_TOP_DEFAULT = 12
    private const val DEFAULT_TIMEOUT_MS = 2200
    private const val VERIFY_TIMEOUT_MS = 2000
    private const val DNS_TIMEOUT_MS = 1800L
    private const val TOP_VERIFY_COUNT = 12
    private const val MAX_SHOOTOUT_COUNT = 16
    private const val TIE_BAND_MS = 35
    private const val SHOOTOUT_GAP_MS = 80L
    private const val SUSPICIOUS_FAST_TCP_MS = 8
    private const val PROGRESS_INTERVAL_MS = 220L
    private const val LOSS_PENALTY_MS = 120
    private const val MAX_JITTER_PENALTY_MS = 25

    private data class ProbeSpec(
        val address: InetAddress,
        val port: Int,
        val sniHost: String,
        val httpHost: String,
        val httpPath: String,
        val alwaysVerifyTls: Boolean,
        val strictCertVerify: Boolean,
        val checkHttpOrigin: Boolean,
    )

    private data class ProbeKey(
        val ip: String,
        val port: Int,
        val sniHost: String,
        val alwaysVerifyTls: Boolean,
        val strictCertVerify: Boolean,
        val checkHttpOrigin: Boolean,
        val httpPath: String,
    )

    /**
     * Timing-only SSLSocketFactory used strictly when `strictCertVerify == false`
     * (REALITY masquerade domains, literal IPs, or nodes with explicit allowInsecure=true).
     * Standard verified TLS nodes always use [SSLSocketFactory.getDefault].
     */
    private val timingSslFactory: SSLSocketFactory? by lazy {
        runCatching {
            val trustAll = arrayOf<TrustManager>(
                @SuppressLint("CustomX509TrustManager")
                object : X509TrustManager {
                    @SuppressLint("TrustAllX509TrustManager")
                    override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                    @SuppressLint("TrustAllX509TrustManager")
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
        val dnsCache = ConcurrentHashMap<String, InetAddress>(uniqueNodes.size.coerceAtLeast(32))
        val dnsMisses = ConcurrentHashMap.newKeySet<String>()
        val concurrency = if (uniqueNodes.size > LARGE_POOL_THRESHOLD) {
            LARGE_POOL_CONCURRENCY
        } else {
            BASE_CONCURRENCY
        }
        val semaphore = Semaphore(concurrency)
        val perSniSemaphores = ConcurrentHashMap<String, Semaphore>()
        val results = ConcurrentHashMap<String, Int>(uniqueNodes.size)
        val lastEmitMs = AtomicLong(0L)
        val emitting = AtomicBoolean(false)

        fun maybeEmit(force: Boolean = false) {
            val callback = onProgress ?: return
            val now = android.os.SystemClock.elapsedRealtime()
            val prev = lastEmitMs.get()
            if (!force && prev > 0L && now - prev < PROGRESS_INTERVAL_MS) return
            if (!emitting.compareAndSet(false, true)) return
            try {
                lastEmitMs.set(now)
                callback(HashMap(results))
            } finally {
                emitting.set(false)
            }
        }

        // Pre-resolve unique hosts in parallel with per-host timeout (shared by both UDP and TCP probes).
        val uniqueHosts = uniqueNodes
            .map { it.server.trim().lowercase() }
            .filter { it.isNotBlank() && !isLiteralIp(it) }
            .distinct()
        if (uniqueHosts.isNotEmpty()) {
            val dnsSem = Semaphore(12)
            coroutineScope {
                uniqueHosts.map { host ->
                    async {
                        dnsSem.withPermit {
                            currentCoroutineContext().ensureActive()
                            val addr = kotlinx.coroutines.withTimeoutOrNull(DNS_TIMEOUT_MS) {
                                resolvePublicAddress(host, physicalNetwork)
                            }
                            if (addr != null) {
                                dnsCache[host] = addr
                            } else {
                                dnsMisses.add(host)
                            }
                        }
                    }
                }.awaitAll()
            }
        }

        // Probe UDP-only protocols (Hysteria2 / TUIC) via lightweight DNS + UDP datagram check
        // so groups containing only QUIC nodes don't return an empty latency map.
        val udpNodes = uniqueNodes.filter { isUdpOnlyProtocol(it.protocol) }
        val tcpNodes = uniqueNodes.filter { !isUdpOnlyProtocol(it.protocol) }
        if (udpNodes.isNotEmpty()) {
            coroutineScope {
                udpNodes.map { node ->
                    async {
                        semaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            val rtt = probeUdpReachability(node, physicalNetwork, timeoutMs, dnsCache, dnsMisses)
                            if (rtt != null && rtt > 0) {
                                results[node.nodeId] = rtt
                                maybeEmit(force = false)
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        if (tcpNodes.isEmpty()) {
            maybeEmit(force = true)
            return@withContext HashMap(results)
        }

        // Phase 1: Parallel initial sweep with endpoint deduplication.
        val inflightProbes = ConcurrentHashMap<ProbeKey, Deferred<Int?>>()
        val specsByNodeId = ConcurrentHashMap<String, ProbeSpec>()

        coroutineScope {
            tcpNodes.map { node ->
                async {
                    currentCoroutineContext().ensureActive()
                    val spec = buildProbeSpec(node, physicalNetwork, dnsCache, dnsMisses)
                    if (spec == null) {
                        results[node.nodeId] = TIMEOUT_MS
                        maybeEmit(force = false)
                        return@async
                    }
                    specsByNodeId[node.nodeId] = spec
                    val key = ProbeKey(
                        ip = spec.address.hostAddress.orEmpty(),
                        port = spec.port,
                        sniHost = spec.sniHost.lowercase(),
                        alwaysVerifyTls = spec.alwaysVerifyTls,
                        strictCertVerify = spec.strictCertVerify,
                        checkHttpOrigin = spec.checkHttpOrigin,
                        httpPath = if (spec.checkHttpOrigin) spec.httpPath else "",
                    )
                    val deferred = inflightProbes.computeIfAbsent(key) {
                        async {
                            semaphore.withPermit {
                                currentCoroutineContext().ensureActive()
                                try {
                                    if (spec.alwaysVerifyTls) {
                                        val sniSem = perSniSemaphores.computeIfAbsent(spec.sniHost.lowercase()) {
                                            Semaphore(MAX_PARALLEL_TLS_PER_SNI)
                                        }
                                        sniSem.withPermit {
                                            measureSingleSample(spec, physicalNetwork, timeoutMs)
                                        }
                                    } else {
                                        measureSingleSample(spec, physicalNetwork, timeoutMs)
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (_: Throwable) {
                                    null
                                }
                            }
                        }
                    }
                    val rtt = deferred.await() ?: TIMEOUT_MS
                    results[node.nodeId] = rtt
                    maybeEmit(force = false)
                }
            }.awaitAll()
        }

        // Phase 2: Stability & speed shootout among top contenders (including latency ties).
        val sortedAlive = tcpNodes
            .mapNotNull { n ->
                val ms = results[n.nodeId]
                if (ms != null && ms > 0) n to ms else null
            }
            .sortedBy { it.second }

        val topCandidates = if (sortedAlive.isNotEmpty()) {
            val bestMs = sortedAlive.first().second
            val baseTop = sortedAlive.take(TOP_VERIFY_COUNT)
            val tiedExtra = sortedAlive
                .drop(TOP_VERIFY_COUNT)
                .filter { it.second - bestMs <= TIE_BAND_MS }
            (baseTop + tiedExtra).take(MAX_SHOOTOUT_COUNT)
        } else {
            emptyList()
        }

        if (topCandidates.isNotEmpty()) {
            coroutineScope {
                val verifyCache = ConcurrentHashMap<ProbeKey, Deferred<Int?>>()
                topCandidates.map { (node, firstMs) ->
                    async {
                        val spec = specsByNodeId[node.nodeId] ?: return@async
                        val key = ProbeKey(
                            ip = spec.address.hostAddress.orEmpty(),
                            port = spec.port,
                            sniHost = spec.sniHost.lowercase(),
                            alwaysVerifyTls = spec.alwaysVerifyTls,
                            strictCertVerify = spec.strictCertVerify,
                            checkHttpOrigin = spec.checkHttpOrigin,
                            httpPath = if (spec.checkHttpOrigin) spec.httpPath else "",
                        )
                        val scoreDeferred = verifyCache.computeIfAbsent(key) {
                            async {
                                semaphore.withPermit {
                                    currentCoroutineContext().ensureActive()
                                    val samples = mutableListOf(firstMs)
                                    var failures = 0
                                    repeat(2) { attempt ->
                                        if (attempt > 0) kotlinx.coroutines.delay(SHOOTOUT_GAP_MS)
                                        currentCoroutineContext().ensureActive()
                                        val s = try {
                                            if (spec.alwaysVerifyTls) {
                                                val sniSem = perSniSemaphores.computeIfAbsent(spec.sniHost.lowercase()) {
                                                    Semaphore(MAX_PARALLEL_TLS_PER_SNI)
                                                }
                                                sniSem.withPermit {
                                                    measureSingleSample(spec, physicalNetwork, VERIFY_TIMEOUT_MS)
                                                }
                                            } else {
                                                measureSingleSample(spec, physicalNetwork, VERIFY_TIMEOUT_MS)
                                            }
                                        } catch (ce: CancellationException) {
                                            throw ce
                                        } catch (_: Throwable) {
                                            null
                                        }
                                        if (s != null && s > 0) {
                                            samples.add(s)
                                        } else {
                                            failures++
                                        }
                                    }
                                    // If both follow-up probes failed, treat as flaky/dead.
                                    if (samples.size < 2) return@withPermit null
                                    val sorted = samples.sorted()
                                    val median = sorted[sorted.size / 2]
                                    val jitter = (sorted.last() - sorted.first()).coerceAtLeast(0)
                                    val jitterPenalty = (jitter / 4).coerceAtMost(MAX_JITTER_PENALTY_MS)
                                    val lossPenalty = if (failures > 0) LOSS_PENALTY_MS else 0
                                    (median + jitterPenalty + lossPenalty).coerceAtLeast(1)
                                }
                            }
                        }
                        val verified = scoreDeferred.await()
                        results[node.nodeId] = if (verified != null && verified > 0) verified else TIMEOUT_MS
                    }
                }.awaitAll()
            }
        }

        maybeEmit(force = true)
        HashMap(results)
    }

    private fun isUdpOnlyProtocol(protocol: NodeProtocol): Boolean =
        protocol == NodeProtocol.HYSTERIA2 || protocol == NodeProtocol.TUIC

    /**
     * Best-effort pre-tunnel probe for QUIC-based protocols (`HYSTERIA2`, `TUIC`).
     * Uses a minimal QUIC Initial-like UDP datagram on the physical network to measure
     * round-trip timing when the server replies; full authenticated RTT is refreshed by
     * `libbox` once the tunnel is active.
     */
    private fun probeUdpReachability(
        node: Node,
        physicalNetwork: Network?,
        timeoutMs: Int,
        dnsCache: ConcurrentHashMap<String, InetAddress>,
        dnsMisses: MutableSet<String>,
    ): Int? = runCatching {
        val host = node.server.trim()
        val port = node.port
        if (host.isBlank() || port !in 1..65535) return@runCatching null
        val address = resolveCached(host, physicalNetwork, dnsCache, dnsMisses) ?: return@runCatching null
        java.net.DatagramSocket().use { socket ->
            physicalNetwork?.bindSocket(socket)
            socket.soTimeout = timeoutMs.coerceIn(400, 1_500)
            socket.connect(InetSocketAddress(address, port))
            val probe = ByteArray(16).apply { this[0] = 0xC0.toByte() }
            val packet = java.net.DatagramPacket(probe, probe.size)
            val startNs = System.nanoTime()
            socket.send(packet)
            val reply = ByteArray(64)
            val replyPacket = java.net.DatagramPacket(reply, reply.size)
            try {
                socket.receive(replyPacket)
            } catch (_: java.net.SocketTimeoutException) {
                return@runCatching null
            }
            ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        }
    }.getOrNull()

    private fun findPhysicalNetwork(context: Context): Network? =
        context.getSystemService(ConnectivityManager::class.java)?.let {
            com.serenity.vpn.vpn.AndroidNetworkHelper.findUnderlyingNetwork(it)
        }

    private fun buildProbeSpec(
        node: Node,
        physicalNetwork: Network?,
        dnsCache: ConcurrentHashMap<String, InetAddress>,
        dnsMisses: MutableSet<String>,
    ): ProbeSpec? {
        val host = node.server.trim()
        val port = node.port
        if (host.isBlank() || port !in 1..65535) return null
        val resolved = resolveCached(host, physicalNetwork, dnsCache, dnsMisses) ?: return null

        val p = node.rawParams
        val security = p["security"].orEmpty().lowercase()
        val transport = node.transport.trim().lowercase()
        val httpHost = p["host"].orEmpty().trim()
        val sniHost = p["sni"].orEmpty()
            .ifBlank { p["peer"].orEmpty() }
            .ifBlank { p["serverName"].orEmpty() }
            .ifBlank { p["servername"].orEmpty() }
            .ifBlank { httpHost }
            .trim()
            .ifBlank { host }
        val path = p["path"].orEmpty().trim().ifBlank { "/" }
        val allowInsecure = p["insecure"] == "1" ||
            p["insecure"].equals("true", true) ||
            p["allowInsecure"] == "1" ||
            p["allowInsecure"].equals("true", true)

        val expectsTls = security == "tls" ||
            security == "reality" ||
            node.protocol == NodeProtocol.TROJAN ||
            (node.port == 443 && node.protocol != NodeProtocol.SHADOWSOCKS)

        val strictCertVerify = expectsTls && security != "reality" && !allowInsecure && !isLiteralIp(sniHost)

        val checkHttpOrigin = expectsTls &&
            security != "reality" &&
            (transport == "ws" || transport == "httpupgrade" || transport == "xhttp")

        return ProbeSpec(
            address = resolved,
            port = port,
            sniHost = sniHost,
            httpHost = httpHost.ifBlank { sniHost },
            httpPath = if (path.startsWith("/")) path else "/$path",
            alwaysVerifyTls = expectsTls,
            strictCertVerify = strictCertVerify,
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
        spec: ProbeSpec,
        physicalNetwork: Network?,
        timeoutMs: Int,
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
                socket.connect(InetSocketAddress(spec.address, spec.port), timeoutMs)
                val tcpMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)

                val shouldVerifyTls = (spec.alwaysVerifyTls || tcpMs <= SUSPICIOUS_FAST_TCP_MS) &&
                    !isPrivateLan(spec.address)
                val sslFactory = if (spec.strictCertVerify) {
                    SSLSocketFactory.getDefault() as? SSLSocketFactory
                } else {
                    timingSslFactory
                }
                if (!shouldVerifyTls || sslFactory == null) {
                    return tcpMs
                }

                currentCoroutineContext().ensureActive()
                var createdSsl: SSLSocket? = null
                val handshakeOk = try {
                    createdSsl = sslFactory.createSocket(socket, spec.sniHost, spec.port, false) as? SSLSocket
                    if (createdSsl != null) {
                        activeSsl.set(createdSsl)
                        if (!isLiteralIp(spec.sniHost) && isValidSniHost(spec.sniHost)) {
                            runCatching {
                                val params = createdSsl.sslParameters
                                params.serverNames = listOf(SNIHostName(spec.sniHost))
                                if (spec.strictCertVerify) {
                                    params.endpointIdentificationAlgorithm = "HTTPS"
                                }
                                createdSsl.sslParameters = params
                            }
                        } else if (spec.strictCertVerify) {
                            runCatching {
                                val params = createdSsl.sslParameters
                                params.endpointIdentificationAlgorithm = "HTTPS"
                                createdSsl.sslParameters = params
                            }
                        }
                        createdSsl.soTimeout = timeoutMs
                        createdSsl.startHandshake()
                        if (spec.checkHttpOrigin) {
                            verifyHttpOriginAlive(createdSsl, spec.httpHost, spec.httpPath)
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
     * Rejects dead origins (502/503/504 and Cloudflare 520–526) or silent connection drops.
     */
    private fun verifyHttpOriginAlive(
        ssl: SSLSocket,
        host: String,
        path: String,
    ): Boolean {
        val safePath = path.replace("\r", "").replace("\n", "")
        val safeHost = host.replace("\r", "").replace("\n", "")
        val request = "GET $safePath HTTP/1.1\r\nHost: $safeHost\r\nUser-Agent: Mozilla/5.0\r\nConnection: close\r\n\r\n"
        val out = ssl.outputStream
        out.write(request.toByteArray(Charsets.US_ASCII))
        out.flush()
        val input = ssl.inputStream
        val buf = ByteArray(256)
        var readTotal = 0
        while (readTotal < buf.size) {
            val n = input.read(buf, readTotal, buf.size - readTotal)
            if (n <= 0) break
            val prev = readTotal
            readTotal += n
            var foundNewline = false
            for (i in prev until readTotal) {
                if (buf[i] == '\n'.code.toByte()) {
                    foundNewline = true
                    break
                }
            }
            if (foundNewline) break
        }
        if (readTotal < 12) return false
        val statusLine = String(buf, 0, readTotal, Charsets.US_ASCII).substringBefore('\r').substringBefore('\n')
        if (!statusLine.startsWith("HTTP/")) return false
        val spaceIdx = statusLine.indexOf(' ')
        if (spaceIdx < 0 || spaceIdx + 4 > statusLine.length) return false
        val code = statusLine.substring(spaceIdx + 1, spaceIdx + 4).toIntOrNull() ?: return false
        return code != 403 && code != 429 && code !in 500..504 && code !in 520..526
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

    private fun isLiteralIp(host: String): Boolean =
        com.serenity.vpn.vpn.AndroidNetworkHelper.isIpLiteral(host)

    private fun isValidSniHost(host: String): Boolean {
        if (host.isBlank() || host.length > 253) return false
        return host.all { ch ->
            ch.isLetterOrDigit() || ch == '.' || ch == '-'
        }
    }

    /**
     * Smart Keep Top selector for battery- and DPI-friendly background auto-ping:
     * keeps up to [maxTop] fastest alive nodes, fills remaining slots with untested nodes,
     * and skips known-dead (`TIMEOUT_MS`) nodes until a full manual sweep runs.
     */
    fun selectSmartKeepTopNodes(
        nodes: List<Node>,
        latencyProvider: (Node) -> Int?,
        maxTop: Int = SMART_KEEP_TOP_DEFAULT,
    ): List<Node> {
        val unique = nodes.distinctBy { it.nodeId }
        if (unique.size <= maxTop) return unique
        val alive = unique
            .mapNotNull { n -> latencyProvider(n)?.takeIf { it > 0 }?.let { n to it } }
            .sortedBy { it.second }
            .map { it.first }
        if (alive.size >= maxTop) return alive.take(maxTop)
        val untested = unique.filter { latencyProvider(it) == null }
        val combined = (alive + untested).distinctBy { it.nodeId }
        return if (combined.isNotEmpty()) combined.take(maxTop) else unique.take(maxTop)
    }
}
