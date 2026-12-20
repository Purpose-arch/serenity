package com.serenity.vpn.ui.state

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.serenity.vpn.core.config.SingBoxConfigGenerator
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.util.runCatchingNonCancelable
import com.serenity.vpn.data.RuleSetAssetsInstaller
import com.serenity.vpn.data.RuleSetUpdater
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.vpn.SereneVpnService
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object SerenityVpnLauncher {
    fun buildConfigNodes(snap: SerenitySnapshot, evalNodes: List<Node>): List<Node> =
        if (evalNodes.isNotEmpty()) {
            val manualMatch = snap.manualNodeId?.let { id -> snap.nodes.firstOrNull { it.nodeId == id } }
            (evalNodes + listOfNotNull(manualMatch)).distinctBy { it.nodeId }
        } else {
            snap.nodes
        }

    suspend fun prepareAndStart(
        context: Context,
        store: SerenityStore,
        snap: SerenitySnapshot,
        rule: NodeGroupRule?,
        evalNodes: List<Node>,
        label: String,
    ): Result<Unit> {
        val activeTag = rule?.id ?: "auto_all"
        val rulesDir = File(context.filesDir, "rules").absolutePath
        val chosenManualTag = if (snap.globalSelectionMode == SelectionMode.MANUAL) {
            snap.manualNodeId
        } else {
            null
        }
        val configNodes = buildConfigNodes(snap, evalNodes)
        val tagByNodeId = SingBoxConfigGenerator.resolveOutboundTags(configNodes, activeTag)
        val nodeIdByTag = tagByNodeId.entries.associate { (id, tag) -> tag to id }
        val configJson = SingBoxConfigGenerator.generate(
            settings = snap.settings,
            activeGroupTag = activeTag,
            activeGroupNodes = evalNodes,
            allNodes = snap.nodes,
            bypassPackages = snap.bypassPackages.toList(),
            localRulesDir = rulesDir,
            preferredDefaultTag = chosenManualTag,
            urlTestIntervalMinutes = rule?.urlTestIntervalMinutes ?: 5,
            urlTestToleranceMs = rule?.urlTestToleranceMs ?: SingBoxConfigGenerator.DEFAULT_URL_TEST_TOLERANCE_MS,
            includeOnlyActiveGroup = true,
        )
        store.saveActiveConfig(configJson)
        store.saveActiveTunnelMeta(
            activeLabel = label,
            bypassPackages = snap.bypassPackages,
            mtu = snap.settings.tunMtu,
            activeGroupTag = activeTag,
            nodeIdByTag = nodeIdByTag,
        )

        val intent = Intent(context, SereneVpnService::class.java).apply {
            putExtra(SereneVpnService.EXTRA_MTU, snap.settings.tunMtu)
            putExtra(SereneVpnService.EXTRA_ACTIVE_LABEL, label)
            putStringArrayListExtra(
                SereneVpnService.EXTRA_BYPASS_PACKAGES,
                ArrayList(snap.bypassPackages),
            )
        }
        return runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }

    suspend fun refreshRulesInBackground(filesDir: File, context: Context? = null): Int {
        return withContext(Dispatchers.IO) {
            if (context != null) {
                runCatchingNonCancelable { RuleSetAssetsInstaller.installIfMissing(context.applicationContext) }
            }
            runCatchingNonCancelable { RuleSetUpdater.ensureUpdated(filesDir) }.getOrDefault(0)
        }
    }

    fun sendStopIntent(context: Context): Result<Unit> {
        val intent = Intent(context, SereneVpnService::class.java).apply {
            action = SereneVpnService.ACTION_STOP
        }
        return runCatching { ContextCompat.startForegroundService(context, intent) }.map { }
    }
}
