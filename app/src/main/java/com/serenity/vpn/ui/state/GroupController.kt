package com.serenity.vpn.ui.state

import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.GroupEvaluationResult
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.data.RussianBypassPresets
import com.serenity.vpn.data.SerenitySnapshot
import com.serenity.vpn.data.SerenityStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Encapsulates group evaluation, pinning, CRUD, and per-app bypass mutations (`P5-04`).
 */
internal class GroupController(
    private val scope: CoroutineScope,
    private val store: SerenityStore,
    private val networkKind: () -> NetworkKind,
    private val isConnected: () -> Boolean,
    private val restartTunnel: () -> Unit,
    private val scheduleTunnelRestart: () -> Unit,
    private val setStatusBanner: (String) -> Unit,
    private val presetAddedMessage: () -> String,
) {
    private val compiledRuleCache = object : LinkedHashMap<NodeGroupRule, CompiledNodeGroupRule>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<NodeGroupRule, CompiledNodeGroupRule>?): Boolean =
            size > 32
    }

    fun activeRule(snap: SerenitySnapshot): NodeGroupRule? =
        NodeGroupEngine.selectActiveRule(
            rules = snap.groups,
            networkKind = networkKind(),
            pinnedRuleId = snap.pinnedGroupId,
        )

    fun evaluateRule(rule: NodeGroupRule, snap: SerenitySnapshot): GroupEvaluationResult {
        val compiled = synchronized(compiledRuleCache) {
            compiledRuleCache.getOrPut(rule) { CompiledNodeGroupRule(rule) }
        }
        return NodeGroupEngine.evaluate(compiled, snap.nodes, enableFallback = true)
    }

    fun activeGroupNodes(snap: SerenitySnapshot): List<Node> {
        val rule = activeRule(snap)
        return if (rule != null) evaluateRule(rule, snap).matched else snap.nodes
    }

    fun pinGroup(groupId: String?) {
        scope.launch {
            store.update { snap ->
                if (groupId != null && snap.globalSelectionMode == com.serenity.vpn.core.model.SelectionMode.MANUAL && snap.manualNodeId != null) {
                    val targetRule = snap.groups.firstOrNull { it.id == groupId }
                    val targetNodes = if (targetRule != null) evaluateRule(targetRule, snap).matched else snap.nodes
                    val stillInGroup = targetNodes.any { it.nodeId == snap.manualNodeId }
                    if (!stillInGroup) {
                        snap.copy(
                            pinnedGroupId = groupId,
                            globalSelectionMode = com.serenity.vpn.core.model.SelectionMode.AUTO_URLTEST,
                            manualNodeId = null,
                        )
                    } else {
                        snap.copy(pinnedGroupId = groupId)
                    }
                } else {
                    snap.copy(pinnedGroupId = groupId)
                }
            }
            if (isConnected()) {
                restartTunnel()
            }
        }
    }

    fun saveGroup(rule: NodeGroupRule) {
        scope.launch {
            val wasActive = activeRule(store.snapshot.value)?.id == rule.id
            store.update { snap ->
                val resolved = DynamicGroupRefresher.rebuildRule(rule, snap.nodes)
                val exists = snap.groups.any { it.id == resolved.id }
                val updated = if (exists) {
                    snap.groups.map { if (it.id == resolved.id) resolved else it }
                } else {
                    snap.groups + resolved.copy(sortOrder = snap.groups.size)
                }
                snap.copy(groups = updated)
            }
            if (isConnected() && wasActive) {
                scheduleTunnelRestart()
            }
        }
    }

    fun deleteGroup(groupId: String) {
        scope.launch {
            val wasActive = activeRule(store.snapshot.value)?.id == groupId
            store.update { snap ->
                snap.copy(
                    groups = snap.groups.filterNot { it.id == groupId },
                    pinnedGroupId = snap.pinnedGroupId?.takeIf { it != groupId },
                )
            }
            if (isConnected() && wasActive) {
                scheduleTunnelRestart()
            }
        }
    }

    fun toggleBypassPackage(pkg: String) {
        scope.launch {
            store.update { snap ->
                val next = snap.bypassPackages.toMutableSet()
                if (!next.add(pkg)) next.remove(pkg)
                snap.copy(bypassPackages = next)
            }
            if (isConnected()) {
                scheduleTunnelRestart()
            }
        }
    }

    fun importBypassPackages(packages: Set<String>) {
        if (packages.isEmpty()) return
        scope.launch {
            store.update { snap -> snap.copy(bypassPackages = snap.bypassPackages + packages) }
            if (isConnected()) {
                restartTunnel()
            }
        }
    }

    fun applyRussianBypassPreset() {
        scope.launch {
            store.update { snap ->
                snap.copy(bypassPackages = snap.bypassPackages + RussianBypassPresets.DEFAULT_PACKAGES)
            }
            setStatusBanner(presetAddedMessage())
            if (isConnected()) {
                restartTunnel()
            }
        }
    }
}
