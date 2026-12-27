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
        val hasChange = newDelays.any { (id, ms) -> ms > 0 && _latencies.value[id] != ms }
        if (!hasChange) return
        val positive = newDelays.filterValues { it > 0 }
        if (positive.isEmpty()) return
        var changed = false
        var snapshot: Map<String, Int> = emptyMap()
        _latencies.update { current ->
            if (positive.all { (id, ms) -> current[id] == ms }) {
                changed = false
                current
            } else {
                val next = current + positive
                changed = true
                snapshot = next
                next
            }
        }
        if (changed) {
            persistQueue.trySend(snapshot)
        }
    }

    fun retainOnly(validNodeIds: Set<String>) {
        var changed = false
        var snapshot: Map<String, Int> = emptyMap()
        _latencies.update { current ->
            val filtered = current.filterKeys { it in validNodeIds }
            changed = filtered.size != current.size
            snapshot = filtered
            if (changed) filtered else current
        }
        if (changed) {
            persistQueue.trySend(snapshot)
        }
    }

    fun removeKeys(keysToRemove: Set<String>) {
        if (keysToRemove.isEmpty()) return
        var changed = false
        var snapshot: Map<String, Int> = emptyMap()
        _latencies.update { current ->
            if (keysToRemove.none { it in current }) {
                changed = false
                current
            } else {
                val filtered = current.filterKeys { it !in keysToRemove }
                changed = true
                snapshot = filtered
                filtered
            }
        }
        if (changed) {
            persistQueue.trySend(snapshot)
        }
    }

    fun clear() {
        var hadEntries = false
        _latencies.update { current ->
            hadEntries = current.isNotEmpty()
            if (hadEntries) emptyMap() else current
        }
        if (hadEntries) {
            persistQueue.trySend(emptyMap())
        }
    }

    companion object {
        const val FILE_NAME = "node_latencies.json"
    }
}
