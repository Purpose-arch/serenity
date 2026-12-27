package com.serenity.vpn.core.network

import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import java.util.Locale
import kotlin.math.min

/**
 * Result of selecting a fallback node when DPI throttling or QUIC blocking is detected (`P2-03`).
 */
data class FailoverDecision(
    val targetNode: Node,
    val reasonEn: String,
    val reasonRu: String,
    val cooldownUntilMs: Long,
)

/**
 * Tracks per-node and per-SNI `DPI_CUT` failures with exponential cooldown windows
 * and performs automatic QUIC -> TCP/XHTTP failover on mobile networks (`P2-03`).
 */
class AntiDpiFailoverController(
    private val baseCooldownMs: Long = 30_000L,
    private val maxCooldownMs: Long = 10 * 60_000L,
    private val dpiCutThreshold: Int = 2,
) {
    private data class FailureRecord(
        var count: Int = 0,
        var lastFailureMs: Long = 0L,
        var cooldownUntilMs: Long = 0L,
    )

    private val lock = Any()
    private val nodeFailures = HashMap<String, FailureRecord>()
    private val sniFailures = HashMap<String, FailureRecord>()

    fun isDpiCutError(errorText: String?): Boolean {
        if (errorText.isNullOrBlank()) return false
        val lower = errorText.lowercase(Locale.ROOT)
        return lower.contains("connection reset") ||
            lower.contains("reset by peer") ||
            lower.contains("unexpected eof") ||
            EOF_WORD_REGEX.containsMatchIn(lower) ||
            lower.contains("tls handshake timeout") ||
            lower.contains("i/o timeout") ||
            lower.contains("broken pipe") ||
            (lower.contains("quic") && lower.contains("timeout"))
    }

    fun isQuicNode(node: Node): Boolean {
        if (node.protocol == NodeProtocol.HYSTERIA2 || node.protocol == NodeProtocol.TUIC) return true
        val net = node.transport.lowercase(Locale.ROOT)
        return net == "quic" || net == "h3"
    }

    fun isTcpOrXhttpNode(node: Node): Boolean {
        if (isQuicNode(node)) return false
        val net = node.transport.lowercase(Locale.ROOT)
        return net.isEmpty() || net == "tcp" || net == "xhttp" || net == "splithttp" ||
            net == "ws" || net == "grpc" || net == "httpupgrade" || net == "http"
    }

    fun recordDpiFailure(
        node: Node,
        errorText: String?,
        nowMs: Long,
    ): Long {
        if (!isDpiCutError(errorText)) return 0L
        synchronized(lock) {
            pruneExpiredLocked(nowMs)
            val record = nodeFailures.getOrPut(node.nodeId) { FailureRecord() }
            record.count += 1
            record.lastFailureMs = nowMs
            val shift = (record.count - 1).coerceIn(0, 6)
            val cooldown = min(baseCooldownMs shl shift, maxCooldownMs)
            record.cooldownUntilMs = nowMs + cooldown

            val sniKey = extractSniKey(node)
            if (sniKey != null) {
                val sniRecord = sniFailures.getOrPut(sniKey) { FailureRecord() }
                sniRecord.count += 1
                sniRecord.lastFailureMs = nowMs
                sniRecord.cooldownUntilMs = maxOf(sniRecord.cooldownUntilMs, nowMs + cooldown)
            }
            return record.cooldownUntilMs
        }
    }

    fun recordSuccess(node: Node) {
        synchronized(lock) {
            nodeFailures.remove(node.nodeId)
            extractSniKey(node)?.let { sniFailures.remove(it) }
        }
    }

    fun isCoolingDown(node: Node, nowMs: Long): Boolean = synchronized(lock) {
        isCoolingDownLocked(node, nowMs)
    }

    private fun isCoolingDownLocked(node: Node, nowMs: Long): Boolean {
        val nodeUntil = nodeFailures[node.nodeId]?.cooldownUntilMs ?: 0L
        if (nodeUntil > nowMs) return true
        val sniKey = extractSniKey(node)
        val sniUntil = sniKey?.let { sniFailures[it]?.cooldownUntilMs } ?: 0L
        return sniUntil > nowMs
    }

    fun failurePenaltyMs(node: Node, nowMs: Long): Int = synchronized(lock) {
        failurePenaltyMsLocked(node, nowMs)
    }

    private fun failurePenaltyMsLocked(node: Node, nowMs: Long): Int {
        var penalty = 0
        val nodeRec = nodeFailures[node.nodeId]
        if (nodeRec != null && nodeRec.cooldownUntilMs > nowMs) {
            penalty += 5_000 * nodeRec.count.coerceAtMost(5)
        }
        val sniKey = extractSniKey(node)
        val sniRec = sniKey?.let { sniFailures[it] }
        if (sniRec != null && sniRec.cooldownUntilMs > nowMs) {
            penalty += 2_000 * sniRec.count.coerceAtMost(5)
        }
        return penalty
    }

    fun chooseFailover(
        failedNode: Node,
        candidates: List<Node>,
        networkKind: NetworkKind,
        errorText: String?,
        nowMs: Long,
    ): FailoverDecision? {
        val cooldownUntil = recordDpiFailure(failedNode, errorText, nowMs)
        val failCount = synchronized(lock) { nodeFailures[failedNode.nodeId]?.count ?: 1 }
        val quicBlocked = isQuicNode(failedNode) &&
            (networkKind == NetworkKind.CELLULAR || failCount >= dpiCutThreshold)

        val alternatives = candidates
            .filter { it.nodeId != failedNode.nodeId }
            .filter { it.latencyMs == null || it.latencyMs > 0 }
            .ifEmpty { return null }

        val target = synchronized(lock) {
            alternatives.minWithOrNull(
                compareBy<Node>(
                    { if (isCoolingDownLocked(it, nowMs)) 1 else 0 },
                    { if (quicBlocked && isQuicNode(it)) 1 else 0 },
                    { if (quicBlocked && isTcpOrXhttpNode(it)) 0 else 1 },
                    { (it.latencyMs?.takeIf { ms -> ms > 0 } ?: 10_000) + failurePenaltyMsLocked(it, nowMs) },
                ),
            )
        } ?: return null

        val (reasonEn, reasonRu) = when {
            quicBlocked && isTcpOrXhttpNode(target) ->
                "quic blocked on ${networkKind.name.lowercase(Locale.ROOT)} -> switched to ${target.protocol.name.lowercase(Locale.ROOT)}" to
                    "quic обрезается (${networkKind.name.lowercase(Locale.ROOT)}) -> переход на ${target.protocol.name.lowercase(Locale.ROOT)}"
            cooldownUntil > nowMs ->
                "dpi reset detected -> cooled down ${failedNode.name}" to
                    "обнаружен сброс dpi -> пауза для ${failedNode.name}"
            else ->
                "switched to healthier backup node" to
                    "переключение на резервный узел"
        }

        return FailoverDecision(
            targetNode = target,
            reasonEn = reasonEn,
            reasonRu = reasonRu,
            cooldownUntilMs = cooldownUntil,
        )
    }

    fun reset() {
        synchronized(lock) {
            nodeFailures.clear()
            sniFailures.clear()
        }
    }

    private fun pruneExpiredLocked(nowMs: Long) {
        val retentionLimit = maxCooldownMs * 2
        nodeFailures.entries.removeAll { nowMs - it.value.lastFailureMs > retentionLimit }
        sniFailures.entries.removeAll { nowMs - it.value.lastFailureMs > retentionLimit }
    }

    private fun extractSniKey(node: Node): String? {
        val sni = node.rawParams["sni"] ?: node.rawParams["serverName"] ?: node.rawParams["peer"]
        return sni?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
    }

    companion object {
        private val EOF_WORD_REGEX = Regex("\\beof\\b")
    }
}
