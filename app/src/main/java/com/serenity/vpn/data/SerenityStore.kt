package com.serenity.vpn.data

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.model.Subscription
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
 * Atomic JSON-file persistence store (temp file + renameTo) with zero kapt/ksp overhead.
 * Stores settings, subscriptions, nodes, custom subgroups, and per-app bypass list.
 */
class SerenityStore(private val filesDir: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val storeFile = File(filesDir, "serenity_state.json")
    private val tempFile = File(filesDir, "serenity_state.json.tmp")
    private val mutex = Mutex()

    private val _snapshot = MutableStateFlow(loadSync())
    val snapshot: StateFlow<SerenitySnapshot> = _snapshot.asStateFlow()

    val lastActiveConfigFile: File
        get() = File(filesDir, "last_active_config.json")

    private fun loadSync(): SerenitySnapshot {
        if (!storeFile.exists()) return SerenitySnapshot()
        return runCatching {
            json.decodeFromString(SerenitySnapshot.serializer(), storeFile.readText(Charsets.UTF_8))
        }.getOrDefault(SerenitySnapshot())
    }

    suspend fun update(transform: (SerenitySnapshot) -> SerenitySnapshot) {
        mutex.withLock {
            val next = transform(_snapshot.value)
            _snapshot.value = next
            withContext(Dispatchers.IO) {
                filesDir.mkdirs()
                val encoded = json.encodeToString(SerenitySnapshot.serializer(), next)
                tempFile.writeText(encoded, Charsets.UTF_8)
                tempFile.renameTo(storeFile)
            }
        }
    }

    suspend fun saveActiveConfig(configJson: String) {
        withContext(Dispatchers.IO) {
            filesDir.mkdirs()
            val tmp = File(filesDir, "last_active_config.json.tmp")
            tmp.writeText(configJson, Charsets.UTF_8)
            tmp.renameTo(lastActiveConfigFile)
        }
    }
}
