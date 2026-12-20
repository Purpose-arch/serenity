package com.serenity.vpn.data

import android.util.Log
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

enum class StoreLoadError {
    KEYSTORE_DECRYPTION_FAILED,
    CORRUPT_JSON,
}

@Serializable
data class SerenitySnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val settings: AppSettings = AppSettings(),
    val subscriptions: List<Subscription> = emptyList(),
    val nodes: List<Node> = emptyList(),
    val groups: List<NodeGroupRule> = emptyList(),
    val bypassPackages: Set<String> = emptySet(),
    val globalSelectionMode: SelectionMode = SelectionMode.AUTO_URLTEST,
    val manualNodeId: String? = null,
    val pinnedGroupId: String? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Atomic JSON-file persistence store (fsync + backup + safe rename) with zero kapt/ksp overhead.
 * Supports optional encryption-at-rest via [CryptoCipher] (uses [AndroidKeystoreCipher] on device
 * and [NoOpCipher] in pure JVM unit tests) with transparent migration from legacy plaintext JSON.
 *
 * UI responsiveness design:
 * - In-memory [_snapshot] updates synchronously & lock-free via [updateAndGet] so every tap,
 *   toggle, and selection reflects in the very next frame with zero wait on disk I/O.
 * - Disk writes are coalesced through a [Channel.CONFLATED] background writer on [Dispatchers.IO]
 *   and serialized via [writeMutex] so [flush] never races against the background writer.
 */
class SerenityStore(
    private val filesDir: File,
    private val cipher: CryptoCipher = NoOpCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val storeFile = File(filesDir, "serenity_state.json")
    private val backupFile = File(filesDir, "serenity_state.json.bak")
    private val tempFile = File(filesDir, "serenity_state.json.tmp")
    private val hasNodesFlag = File(filesDir, "has_nodes.flag")

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val persistQueue = Channel<SerenitySnapshot>(capacity = Channel.CONFLATED)
    private val writeMutex = Mutex()
    private val activeConfigMutex = Mutex()

    private val _loadError = MutableStateFlow<StoreLoadError?>(null)
    val loadError: StateFlow<StoreLoadError?> = _loadError.asStateFlow()

    private val _snapshot = MutableStateFlow(loadSync())
    val snapshot: StateFlow<SerenitySnapshot> = _snapshot.asStateFlow()

    val lastActiveConfigFile: File
        get() = File(filesDir, "last_active_config.json")

    init {
        ioScope.launch {
            for (latest in persistQueue) {
                runCatching {
                    writeMutex.withLock {
                        persistSnapshotLocked(latest)
                    }
                }.onFailure {
                    Log.e(LOG_TAG, "background persist failed: ${it.message}", it)
                }
            }
        }
    }

    fun dismissLoadError() {
        _loadError.value = null
    }

    private fun persistSnapshotLocked(latest: SerenitySnapshot) {
        filesDir.mkdirs()
        val encoded = json.encodeToString(SerenitySnapshot.serializer(), latest)
        val persisted = runCatching { cipher.encryptToString(encoded) }
            .onFailure { Log.e(LOG_TAG, "Keystore encryption failed, falling back to plaintext: ${it.message}", it) }
            .getOrDefault(encoded)
        writeAtomic(persisted, tempFile, storeFile, backupFile)
        updateHasNodesFlag(latest.nodes.isNotEmpty())
    }

    private fun updateHasNodesFlag(hasNodes: Boolean) {
        runCatching {
            if (hasNodes) {
                if (!hasNodesFlag.exists()) {
                    val tmp = File(filesDir, "has_nodes.flag.tmp")
                    writeAtomic("1", tmp, hasNodesFlag, null)
                }
            } else if (hasNodesFlag.exists()) {
                hasNodesFlag.delete()
            }
        }.onFailure {
            Log.w(LOG_TAG, "updateHasNodesFlag failed: ${it.message}")
        }
    }

    private sealed interface DecodeResult {
        data class Ok(val snapshot: SerenitySnapshot) : DecodeResult
        data object Missing : DecodeResult
        data object DecryptionFailed : DecodeResult
        data object CorruptJson : DecodeResult
    }

    private fun loadSync(): SerenitySnapshot {
        val primary = decodeFile(storeFile)
        if (primary is DecodeResult.Ok) return primary.snapshot

        val backup = decodeFile(backupFile)
        if (backup is DecodeResult.Ok) return backup.snapshot

        if (primary is DecodeResult.DecryptionFailed || backup is DecodeResult.DecryptionFailed) {
            _loadError.value = StoreLoadError.KEYSTORE_DECRYPTION_FAILED
            Log.e(LOG_TAG, "Keystore decryption failed for persisted state; preserving original file")
            if (storeFile.exists() && storeFile.length() >= 2L) {
                runCatching {
                    storeFile.copyTo(File(filesDir, "serenity_state.json.keylost"), overwrite = true)
                }
            }
            return SerenitySnapshot()
        }

        if (primary is DecodeResult.CorruptJson || backup is DecodeResult.CorruptJson) {
            _loadError.value = StoreLoadError.CORRUPT_JSON
            if (storeFile.exists() && storeFile.length() >= 2L) {
                runCatching {
                    storeFile.copyTo(File(filesDir, "serenity_state.json.corrupt"), overwrite = true)
                }
            }
        }
        return SerenitySnapshot()
    }

    private fun decodeFile(file: File): DecodeResult {
        if (!file.exists() || file.length() < 2L) return DecodeResult.Missing
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return DecodeResult.CorruptJson
        val isEncrypted = raw.startsWith("ENC1:")
        val plaintext = try {
            cipher.decryptFromString(raw)
        } catch (t: Throwable) {
            Log.w(LOG_TAG, "decryptFromString failed for ${file.name}: ${t.message}")
            return if (isEncrypted) DecodeResult.DecryptionFailed else DecodeResult.CorruptJson
        }
        return runCatching {
            DecodeResult.Ok(json.decodeFromString(SerenitySnapshot.serializer(), plaintext))
        }.getOrElse {
            Log.w(LOG_TAG, "JSON decode failed for ${file.name}: ${it.message}")
            DecodeResult.CorruptJson
        }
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
                persistSnapshotLocked(latest)
            }
        }
    }

    /** Exports the current snapshot as pretty-printed JSON for user backup. */
    fun exportSnapshotJson(): String {
        val backupJson = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }
        return backupJson.encodeToString(SerenitySnapshot.serializer(), _snapshot.value)
    }

    /** Imports and persists a snapshot JSON backup, returning the loaded snapshot. */
    fun importSnapshotJson(rawJson: String): Result<SerenitySnapshot> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.startsWith("{")) { "invalid backup JSON" }
        val parsed = json.decodeFromString(SerenitySnapshot.serializer(), trimmed)
        _snapshot.value = parsed
        persistQueue.trySend(parsed)
        parsed
    }

    suspend fun saveActiveConfig(configJson: String) {
        val trimmed = configJson.trim()
        if (!trimmed.startsWith("{") || trimmed.length < 10) return
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                filesDir.mkdirs()
                val tmp = File(filesDir, "last_active_config.json.tmp")
                val bak = File(filesDir, "last_active_config.json.bak")
                writeAtomic(trimmed, tmp, lastActiveConfigFile, bak)
            }
        }
    }

    /** Removes persisted active config and metadata when no nodes/subscriptions remain. */
    suspend fun clearActiveConfig() {
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                runCatching { lastActiveConfigFile.delete() }
                runCatching { File(filesDir, "last_active_config.json.bak").delete() }
                runCatching { File(filesDir, ACTIVE_META_FILE).delete() }
                runCatching { File(filesDir, "$ACTIVE_META_FILE.bak").delete() }
                runCatching { hasNodesFlag.delete() }
            }
        }
    }

    /**
     * Persists active tunnel metadata atomically alongside [lastActiveConfigFile]
     * so `:bg` reads one consistent source of truth on normal start, reconnect, watchdog, and boot.
     */
    suspend fun saveActiveTunnelMeta(
        activeLabel: String,
        bypassPackages: Set<String>,
        mtu: Int,
        activeGroupTag: String,
        nodeIdByTag: Map<String, String>,
    ) {
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                filesDir.mkdirs()
                val meta = ActiveTunnelMeta(
                    activeLabel = activeLabel,
                    bypassPackages = bypassPackages.toList(),
                    mtu = mtu,
                    activeGroupTag = activeGroupTag,
                    nodeIdByTag = nodeIdByTag,
                )
                val encoded = json.encodeToString(ActiveTunnelMeta.serializer(), meta)
                val target = File(filesDir, ACTIVE_META_FILE)
                val tmp = File(filesDir, "$ACTIVE_META_FILE.tmp")
                val bak = File(filesDir, "$ACTIVE_META_FILE.bak")
                writeAtomic(encoded, tmp, target, bak)
                val bypassTarget = File(filesDir, "bypass_packages.txt")
                val bypassTmp = File(filesDir, "bypass_packages.txt.tmp")
                writeAtomic(bypassPackages.joinToString("\n"), bypassTmp, bypassTarget, null)
            }
        }
    }

    private fun writeAtomic(content: String, tmp: File, target: File, backup: File?) {
        runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (backup != null && target.exists() && target.length() >= 2L) {
                runCatching { target.copyTo(backup, overwrite = true) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            Log.w(LOG_TAG, "writeAtomic failed for ${target.name}: ${it.message}")
            runCatching { tmp.delete() }
        }
    }

    companion object {
        private const val LOG_TAG = "SerenityStore"
        const val ACTIVE_META_FILE = "active_tunnel_meta.json"
    }
}

@Serializable
data class ActiveTunnelMeta(
    val activeLabel: String = "",
    val bypassPackages: List<String> = emptyList(),
    val mtu: Int = 1400,
    val activeGroupTag: String = "auto_all",
    val nodeIdByTag: Map<String, String> = emptyMap(),
)
