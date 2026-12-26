package com.serenity.vpn.ui.state

import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.vpn.VpnLifecycleLog

/**
 * Handles portable full-backup export and import with forward/backward compatibility (`P5-01`).
 */
internal class BackupController(
    private val store: SerenityStore,
    private val lifecycleLog: VpnLifecycleLog,
    private val isConnected: () -> Boolean,
    private val restartTunnel: () -> Unit,
) {
    fun exportFullBackupJson(): String = store.exportSnapshotJson()

    fun importFullBackupJson(rawJson: String): Result<SerenitySnapshot> {
        val res = store.importSnapshotJson(rawJson)
        res.onSuccess { restored ->
            lifecycleLog.record("backup_import", "subs=${restored.subscriptions.size} groups=${restored.groups.size}")
            if (isConnected() && restored.nodes.isNotEmpty()) {
                restartTunnel()
            }
        }
        return res
    }
}
