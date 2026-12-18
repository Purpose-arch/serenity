package com.serenity.vpn.data

import com.serenity.vpn.core.model.Node
import java.net.InetSocketAddress
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Lightweight, bounded TCP connect RTT probe running strictly off the main thread.
 * Measures real handshake round-trip time to each node's `(server, port)` without
 * requiring root, ICMP privileges, or open local proxy ports.
 */
object NodeLatencyTester {
    private const val MAX_CONCURRENCY = 8
    private const val DEFAULT_TIMEOUT_MS = 2500

    suspend fun measureAll(
        nodes: List<Node>,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
    ): Map<String, Int?> = withContext(Dispatchers.IO) {
        if (nodes.isEmpty()) return@withContext emptyMap()
        val semaphore = Semaphore(MAX_CONCURRENCY)
        coroutineScope {
            nodes.map { node ->
                async {
                    semaphore.withPermit {
                        node.nodeId to measureTcpRtt(node.server, node.port, timeoutMs)
                    }
                }
            }.awaitAll().toMap()
        }
    }

    private fun measureTcpRtt(host: String, port: Int, timeoutMs: Int): Int? {
        if (host.isBlank() || port !in 1..65535) return null
        return runCatching {
            Socket().use { socket ->
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(host, port), timeoutMs)
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
                elapsedMs.coerceAtLeast(1)
            }
        }.getOrNull()
    }
}
