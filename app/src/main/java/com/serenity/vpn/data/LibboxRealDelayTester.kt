package com.serenity.vpn.data

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.vpn.LibboxBridgeLoader
import io.nekohasekai.libbox.Libbox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tier 2 Real Delay probe backed directly by the running `libbox` (`sing-box 1.14+`) core.
 *
 * When the VPN tunnel is active, calls `Libbox.newStandaloneCommandClient().urlTest(groupTag)`
 * on the active group so sing-box itself verifies real end-to-end reachability (catching wrong
 * VLESS+REALITY UUID/publicKey/shortId/flow and dead egress servers that socket pings cannot see).
 * Always disconnects the standalone client in `finally` to prevent socket/resource leaks.
 */
object LibboxRealDelayTester {
    suspend fun testActiveGroupIfConnected(
        groupTag: String,
    ): Boolean = withContext(Dispatchers.IO) {
        if (groupTag.isBlank() || !LibboxBridgeLoader.isLibboxPresent()) return@withContext false
        runCatching {
            val client = Libbox.newStandaloneCommandClient()
            try {
                client.urlTest(groupTag)
                true
            } finally {
                runCatching { client.disconnect() }
            }
        }.getOrDefault(false)
    }

    /**
     * Hysteresis filter (`tolerance`-based): keeps the current active node
     * unless a challenger is meaningfully faster by at least [toleranceMs] (default `60 ms`).
     */
    fun selectWithTolerance(
        currentNodeId: String?,
        candidates: List<Node>,
        latencyProvider: (Node) -> Int?,
        toleranceMs: Int = DEFAULT_TOLERANCE_MS,
    ): Node? {
        if (candidates.isEmpty()) return null
        val scored = candidates.mapNotNull { n ->
            val ms = latencyProvider(n)
            if (ms != null && ms > 0) n to ms else null
        }
        val fastest = scored.minByOrNull { it.second } ?: return candidates.firstOrNull()
        val current = currentNodeId?.let { id -> scored.firstOrNull { it.first.nodeId == id } }
        if (current != null && current.second - fastest.second < toleranceMs) {
            return current.first
        }
        return fastest.first
    }

    const val DEFAULT_TOLERANCE_MS = 60
}
