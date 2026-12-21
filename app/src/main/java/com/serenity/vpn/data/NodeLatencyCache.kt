package com.serenity.vpn.data

import com.serenity.vpn.core.util.AtomicFiles
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class LatencyCachePayload(
    val delaysByNodeId: Map<String, Int> = emptyMap(),
)

/**
 * Lightweight, unencrypted sidecar cache for volatile node latencies (`node_latencies.json`).
 * Keeps frequent ping / `libbox` delay updates out of the encrypted `serenity_state.json`
 * so Keystore AES-GCM encryption, full-snapshot fsyncs, and Compose root recompositions
 * are never triggered by ephemeral latency measurements.
 */
class NodeLatencyCache(
    private val filesDir: File,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cacheFile = File(filesDir, FILE_NAME)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistQueue = Channel<Map<String, Int>>(capacity = Channel.CONFLATED)

    private val _latencies = MutableStateFlow(loadSync())
    val latencies: StateFlow<Map<String, Int>> = _latencies.asStateFlow()

    init {
        ioScope.launch {
            for (latest in persistQueue) {
                runCatching {
                    val encoded = json.encodeToString(
                        LatencyCachePayload.serializer(),
                        LatencyCachePayload(latest),
                    )
                    AtomicFiles.writeTextSafe(encoded, cacheFile)
                }
            }
        }
    }

    private fun loadSync(): Map<String, Int> {
        if (!cacheFile.exists() || cacheFile.length() < 2L) return emptyMap()
        return runCatching {
            val raw = cacheFile.readText(Charsets.UTF_8)
            json.decodeFromString(LatencyCachePayload.serializer(), raw).delaysByNodeId
        }.getOrDefault(emptyMap())
    }

    fun updateAll(newDelays: Map<String, Int>) {
        if (newDelays.isEmpty()) return
        val next = _latencies.value + newDelays.filterValues { it > 0 }
        if (next != _latencies.value) {
            _latencies.value = next
            persistQueue.trySend(next)
        }
    }

    fun retainOnly(validNodeIds: Set<String>) {
        val current = _latencies.value
        val filtered = current.filterKeys { it in validNodeIds }
        if (filtered.size != current.size) {
            _latencies.value = filtered
            persistQueue.trySend(filtered)
        }
    }

    fun clear() {
        _latencies.value = emptyMap()
        persistQueue.trySend(emptyMap())
    }

    companion object {
        const val FILE_NAME = "node_latencies.json"
    }
}
