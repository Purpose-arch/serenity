package com.serenity.vpn.data

import android.util.Log
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import com.serenity.vpn.core.util.AtomicFiles
import java.io.File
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
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

enum class StoreLoadError {
    KEYSTORE_DECRYPTION_FAILED,
    CORRUPT_JSON,
}

enum class StorePersistError {
    ENCRYPTION_FAILED,
    IO_WRITE_FAILED,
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
        const val CURRENT_SCHEMA_VERSION = 3
    }
}

/**
 * Single atomic payload read by `:bg` (`SereneVpnService`, `VpnBootReceiver`, `VpnWatchdogReceiver`)
 * so `configJson` and its matching `meta` (`nodeIdByTag`, `bypassPackages`, `mtu`, `activeLabel`)
 * can never go out of sync across process restarts.
 */
@Serializable
data class ActiveTunnelBundle(
    val configJson: String,
    val meta: ActiveTunnelMeta,
)

/**
 * Atomic JSON-file persistence store (`tmp` + `fsync` + backup + safe `renameTo`) with zero kapt/ksp overhead.
 *
 * Security & reliability invariants:
 * - Never falls back to plaintext when encryption fails: preserves the previous encrypted file
 *   and exposes [persistError] so the UI can warn the user.
 * - Surfaces I/O write failures via [persistError] instead of silently swallowing them.
 * - Runs explicit [decodeWithMigration] checks on [SerenitySnapshot.schemaVersion].
 * - Persists active VPN config + metadata together as a single atomic [ActiveTunnelBundle].
 */
class SerenityStore(
    private val filesDir: File,
    private val cipher: CryptoCipher = NoOpCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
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

    private val _persistError = MutableStateFlow<StorePersistError?>(null)
    val persistError: StateFlow<StorePersistError?> = _persistError.asStateFlow()

    private val _snapshot = MutableStateFlow(loadSync())
    val snapshot: StateFlow<SerenitySnapshot> = _snapshot.asStateFlow()

    val lastActiveConfigFile: File
        get() = File(filesDir, "last_active_config.json")

    val activeBundleFile: File
        get() = File(filesDir, ACTIVE_BUNDLE_FILE)

    init {
        ioScope.launch {
            for (latest in persistQueue) {
                runCatching {
                    writeMutex.withLock {
                        persistSnapshotLocked(latest)
                    }
                }.onFailure { err ->
                    Log.e(LOG_TAG, "background persist failed: ${err.message}", err)
                }
            }
        }
    }

    fun dismissLoadError() {
        _loadError.value = null
    }

    fun dismissPersistError() {
        _persistError.value = null
    }

    private fun persistSnapshotLocked(latest: SerenitySnapshot) {
        filesDir.mkdirs()
        val encoded = json.encodeToString(SerenitySnapshot.serializer(), latest)
        val persisted = try {
            cipher.encryptToString(encoded)
        } catch (t: Throwable) {
            Log.e(LOG_TAG, "Keystore encryption failed; refusing plaintext fallback: ${t.message}", t)
            _persistError.value = StorePersistError.ENCRYPTION_FAILED
            throw t
        }
        try {
            AtomicFiles.writeTextOrThrow(persisted, storeFile, tempFile, backupFile)
            updateHasNodesFlag(latest.nodes.isNotEmpty())
            _persistError.value = null
        } catch (t: Throwable) {
            Log.e(LOG_TAG, "Atomic store write failed: ${t.message}", t)
            _persistError.value = StorePersistError.IO_WRITE_FAILED
            throw t
        }
    }

    private fun updateHasNodesFlag(hasNodes: Boolean) {
        runCatching {
            if (hasNodes) {
                if (!hasNodesFlag.exists()) {
                    val tmp = File(filesDir, "has_nodes.flag.tmp")
                    AtomicFiles.writeTextOrThrow("1", hasNodesFlag, tmp, null)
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
        val isEncrypted = raw.startsWith(AndroidKeystoreCipher.PREFIX)
        val plaintext = try {
            cipher.decryptFromString(raw)
        } catch (t: Throwable) {
            if (t is Error) throw t
            Log.w(LOG_TAG, "decryptFromString failed for ${file.name}: ${t.message}")
            return if (isEncrypted) DecodeResult.DecryptionFailed else DecodeResult.CorruptJson
        }
        return runCatching {
            DecodeResult.Ok(decodeWithMigration(plaintext))
        }.getOrElse {
            Log.w(LOG_TAG, "JSON decode failed for ${file.name}: ${it.message}")
            DecodeResult.CorruptJson
        }
    }

    private fun decodeWithMigration(plaintext: String): SerenitySnapshot {
        val root = json.parseToJsonElement(plaintext).jsonObject
        val schemaVersion = root["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 0
        val parsed = json.decodeFromString(SerenitySnapshot.serializer(), plaintext)
        return migrateSnapshot(parsed, fromVersion = schemaVersion)
    }

    private fun migrateSnapshot(snapshot: SerenitySnapshot, fromVersion: Int): SerenitySnapshot {
        var current = snapshot
        var version = fromVersion
        if (version < 1) {
            // v0 -> v1: normalize schemaVersion tag without dropping legacy records.
            current = current.copy(schemaVersion = 1)
            version = 1
        }
        if (version < 2) {
            current = current.copy(schemaVersion = 2)
            version = 2
        }
        if (version < 3) {
            val nextSettings = if (current.settings.tunStack == com.serenity.vpn.core.model.TunStack.GVISOR) {
                current.settings.copy(tunStack = com.serenity.vpn.core.model.TunStack.MIXED)
            } else {
                current.settings
            }
            current = current.copy(schemaVersion = 3, settings = nextSettings)
            version = 3
        }
        return if (current.schemaVersion != SerenitySnapshot.CURRENT_SCHEMA_VERSION && version <= SerenitySnapshot.CURRENT_SCHEMA_VERSION) {
            current.copy(schemaVersion = SerenitySnapshot.CURRENT_SCHEMA_VERSION)
        } else {
            current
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
        val parsed = decodeWithMigration(trimmed)
        _snapshot.value = parsed
        persistQueue.trySend(parsed)
        parsed
    }

    /**
     * Atomically writes both the generated sing-box config JSON and its matching tunnel metadata
     * into a single [ACTIVE_BUNDLE_FILE] so `:bg` never observes a mismatched config/meta pair.
     */
    suspend fun saveActiveTunnelBundle(
        configJson: String,
        activeLabel: String,
        bypassPackages: Set<String>,
        mtu: Int,
        activeGroupTag: String,
        nodeIdByTag: Map<String, String>,
        hevTunnelEnabled: Boolean = false,
        ipv6Enabled: Boolean = false,
    ) {
        val trimmed = configJson.trim()
        if (!trimmed.startsWith("{") || trimmed.length < 10) return
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                filesDir.mkdirs()
                val bundle = ActiveTunnelBundle(
                    configJson = trimmed,
                    meta = ActiveTunnelMeta(
                        activeLabel = activeLabel,
                        bypassPackages = bypassPackages.toList(),
                        mtu = mtu,
                        activeGroupTag = activeGroupTag,
                        nodeIdByTag = nodeIdByTag,
                        hevTunnelEnabled = hevTunnelEnabled,
                        ipv6Enabled = ipv6Enabled,
                    ),
                )
                val encoded = json.encodeToString(ActiveTunnelBundle.serializer(), bundle)
                AtomicFiles.writeTextOrThrow(
                    content = encoded,
                    target = activeBundleFile,
                    tmp = File(filesDir, "$ACTIVE_BUNDLE_FILE.tmp"),
                    backup = File(filesDir, "$ACTIVE_BUNDLE_FILE.bak"),
                )
            }
        }
    }

    suspend fun saveActiveConfig(configJson: String) {
        val trimmed = configJson.trim()
        if (!trimmed.startsWith("{") || trimmed.length < 10) return
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                filesDir.mkdirs()
                AtomicFiles.writeTextOrThrow(
                    content = trimmed,
                    target = lastActiveConfigFile,
                    tmp = File(filesDir, "last_active_config.json.tmp"),
                    backup = File(filesDir, "last_active_config.json.bak"),
                )
            }
        }
    }

    /** Removes persisted active bundle/config and metadata when no nodes/subscriptions remain. */
    suspend fun clearActiveConfig() {
        withContext(Dispatchers.IO) {
            activeConfigMutex.withLock {
                runCatching { activeBundleFile.delete() }
                runCatching { File(filesDir, "$ACTIVE_BUNDLE_FILE.bak").delete() }
                runCatching { lastActiveConfigFile.delete() }
                runCatching { File(filesDir, "last_active_config.json.bak").delete() }
                runCatching { File(filesDir, ACTIVE_META_FILE).delete() }
                runCatching { File(filesDir, "$ACTIVE_META_FILE.bak").delete() }
                runCatching { File(filesDir, "bypass_packages.txt").delete() }
                runCatching { hasNodesFlag.delete() }
            }
        }
    }

    /**
     * Kept for backwards compatibility when metadata is updated independently of config.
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
                AtomicFiles.writeTextOrThrow(
                    content = encoded,
                    target = File(filesDir, ACTIVE_META_FILE),
                    tmp = File(filesDir, "$ACTIVE_META_FILE.tmp"),
                    backup = File(filesDir, "$ACTIVE_META_FILE.bak"),
                )
            }
        }
    }

    companion object {
        private const val LOG_TAG = "SerenityStore"
        const val ACTIVE_BUNDLE_FILE = "active_tunnel_bundle.json"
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
    val hevTunnelEnabled: Boolean = false,
    val ipv6Enabled: Boolean = false,
)
