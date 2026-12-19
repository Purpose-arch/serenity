package com.serenity.vpn.data

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SerenitySnapshot(
    val settings: AppSettings = AppSettings(),
    val subscriptions: List<Subscription> = emptyList(),
    val nodes: List<Node> = emptyList(),
    val groups: List<NodeGroupRule> = emptyList(),
    val bypassPackages: Set<String> = emptySet(),
    val globalSelectionMode: SelectionMode = SelectionMode.AUTO_URLTEST,
    val manualNodeId: String? = null,
    val pinnedGroupId: String? = null,
)

/**
 * Atomic JSON-file persistence store (fsync + backup + safe rename) with zero kapt/ksp overhead.
 *
 * UI responsiveness design:
 * - In-memory [_snapshot] updates synchronously & lock-free via [updateAndGet] so every tap,
 *   toggle, and selection reflects in the very next frame with zero wait on disk I/O.
 * - Disk writes are coalesced through a [Channel.CONFLATED] background writer on [Dispatchers.IO]
 *   and serialized via [writeMutex] so [flush] never races against the background writer.
 */
class SerenityStore(private val filesDir: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val storeFile = File(filesDir, "serenity_state.json")
    private val backupFile = File(filesDir, "serenity_state.json.bak")
    private val tempFile = File(filesDir, "serenity_state.json.tmp")

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistQueue = Channel<SerenitySnapshot>(capacity = Channel.CONFLATED)
    private val writeMutex = Mutex()

    private val _snapshot = MutableStateFlow(loadSync())
    val snapshot: StateFlow<SerenitySnapshot> = _snapshot.asStateFlow()

    val lastActiveConfigFile: File
        get() = File(filesDir, "last_active_config.json")

    init {
        ioScope.launch {
            for (latest in persistQueue) {
                runCatching {
                    writeMutex.withLock {
                        filesDir.mkdirs()
                        val encoded = json.encodeToString(SerenitySnapshot.serializer(), latest)
                        writeAtomic(encoded, tempFile, storeFile, backupFile)
                    }
                }
            }
        }
    }

    private fun loadSync(): SerenitySnapshot {
        decodeFile(storeFile)?.let { return it }
        decodeFile(backupFile)?.let { return it }
        return SerenitySnapshot()
    }

    private fun decodeFile(file: File): SerenitySnapshot? {
        if (!file.exists() || file.length() < 2L) return null
        return runCatching {
            json.decodeFromString(SerenitySnapshot.serializer(), file.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    fun update(transform: (SerenitySnapshot) -> SerenitySnapshot) {
        val next = _snapshot.updateAndGet(transform)
        persistQueue.trySend(next)
    }

    /** Synchronously writes the current in-memory snapshot to disk (useful in tests or shutdown). */
    suspend fun flush() {
        val latest = _snapshot.value
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                filesDir.mkdirs()
                val encoded = json.encodeToString(SerenitySnapshot.serializer(), latest)
                writeAtomic(encoded, tempFile, storeFile, backupFile)
            }
        }
    }

    suspend fun saveActiveConfig(configJson: String) {
        val trimmed = configJson.trim()
        if (!trimmed.startsWith("{") || trimmed.length < 10) return
        withContext(Dispatchers.IO) {
            filesDir.mkdirs()
            val tmp = File(filesDir, "last_active_config.json.tmp")
            val bak = File(filesDir, "last_active_config.json.bak")
            writeAtomic(trimmed, tmp, lastActiveConfigFile, bak)
        }
    }

    private fun writeAtomic(content: String, tmp: File, target: File, backup: File) {
        runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (target.exists() && target.length() >= 2L) {
                runCatching { target.copyTo(backup, overwrite = true) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }
}
