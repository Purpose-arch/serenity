package com.serenity.vpn.ui.state

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.serenity.vpn.BuildConfig
import com.serenity.vpn.core.config.LibboxVersionPolicy
import com.serenity.vpn.core.config.SingBoxConfigGenerator
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.SelectionMode
import com.serenity.vpn.core.network.AutoMtuPolicy
import com.serenity.vpn.core.util.runCatchingNonCancelable
import com.serenity.vpn.data.RuleSetAssetsInstaller
import com.serenity.vpn.data.RuleSetUpdater
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import com.serenity.vpn.vpn.ClashApiSocketHelper
import com.serenity.vpn.vpn.SereneVpnService
import com.serenity.vpn.vpn.plugin.HevSocks5TunnelBridge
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
        networkKind: NetworkKind = NetworkKind.OTHER,
    ): Result<Unit> {
        val activeTag = rule?.id ?: "auto_all"
        val rulesDir = File(context.filesDir, "rules").absolutePath
        val chosenManualTag = if (snap.globalSelectionMode == SelectionMode.MANUAL) {
            snap.manualNodeId
        } else {
            null
        }
        val effectiveMtu = AutoMtuPolicy.resolveEffectiveMtu(
            baseMtu = snap.settings.tunMtu,
            networkKind = networkKind,
            autoCellularMtuEnabled = snap.settings.autoCellularMtuEnabled,
        )
        val effectiveSettings = if (effectiveMtu != snap.settings.tunMtu) {
            snap.settings.copy(tunMtu = effectiveMtu)
        } else {
            snap.settings
        }
        val useHevTunnel = effectiveSettings.hevTunnelEnabled && HevSocks5TunnelBridge.isNativeLibraryLoaded()
        val ipv6Enabled = effectiveSettings.ipv6Mode != Ipv6Mode.OFF
        val groupDetourTag = SingBoxConfigGenerator.resolveGroupDetourTag(rule, snap.groups)
        val clashApiSocketPath = ClashApiSocketHelper.socketPath(context.filesDir)
        val configNodes = buildConfigNodes(snap, evalNodes)
        val tagByNodeId = SingBoxConfigGenerator.resolveOutboundTags(configNodes, activeTag)
        val nodeIdByTag = tagByNodeId.entries.associate { (id, tag) -> tag to id }
        val isSingBox115 = LibboxVersionPolicy.isSingBox115OrNewer(BuildConfig.LIBBOX_TAG)
        val configJson = SingBoxConfigGenerator.generate(
            settings = effectiveSettings,
            activeGroupTag = activeTag,
            activeGroupNodes = evalNodes,
            allNodes = snap.nodes,
            bypassPackages = snap.bypassPackages.toList(),
            localRulesDir = rulesDir,
            preferredDefaultTag = chosenManualTag,
            urlTestIntervalMinutes = rule?.urlTestIntervalMinutes ?: 5,
            urlTestToleranceMs = rule?.urlTestToleranceMs ?: SingBoxConfigGenerator.DEFAULT_URL_TEST_TOLERANCE_MS,
            includeOnlyActiveGroup = true,
            groupDetourTag = groupDetourTag,
            clashApiSocketPath = clashApiSocketPath,
            // Disabled until libbox supports unix: external_controller directly;
            // emitting "unix:<path>" makes sing-box fail with "external controller listen error".
            includeClashApi = false,
            useSingBox115TlsFragment = isSingBox115,
            useSingBox115Stack = isSingBox115,
            useHevSocks5Inbound = useHevTunnel,
            hevSocks5Port = HevSocks5TunnelBridge.DEFAULT_SOCKS5_PORT,
        )
        store.saveActiveTunnelBundle(
            configJson = configJson,
            activeLabel = label,
            bypassPackages = snap.bypassPackages,
            mtu = effectiveMtu,
            activeGroupTag = activeTag,
            nodeIdByTag = nodeIdByTag,
            hevTunnelEnabled = useHevTunnel,
            ipv6Enabled = ipv6Enabled,
        )

        val intent = Intent(context, SereneVpnService::class.java).apply {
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
