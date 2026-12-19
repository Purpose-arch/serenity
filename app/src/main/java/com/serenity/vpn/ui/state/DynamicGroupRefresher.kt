package com.serenity.vpn.ui.state

import com.serenity.vpn.core.model.GroupKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.subgroup.CompiledNodeGroupRule
import com.serenity.vpn.core.subgroup.NodeGroupEngine
import com.serenity.vpn.data.SerenitySnapshot

internal object DynamicGroupRefresher {
    /**
     * Rebuilds a single [NodeGroupRule] if it is [GroupKind.DYNAMIC_TOP].
     * Always evaluates base filters first (ignoring any previous `dynamicNodeIds`),
     * then selects the fresh top `topPercent%` fastest & most stable nodes.
     */
    fun rebuildRule(
        rule: NodeGroupRule,
        allNodes: List<Node>,
        nowMillis: Long = System.currentTimeMillis(),
    ): NodeGroupRule {
        if (rule.kind != GroupKind.DYNAMIC_TOP) return rule
        val baseRule = rule.copy(dynamicNodeIds = emptyList())
        val filtered = NodeGroupEngine.evaluate(
            compiled = CompiledNodeGroupRule(baseRule),
            nodes = allNodes,
            enableFallback = false,
        ).matched
        val topNodes = NodeGroupEngine.selectDynamicTop(filtered, rule.topPercent)
        return rule.copy(
            dynamicNodeIds = topNodes.map { it.nodeId },
            lastRebuiltAtMillis = nowMillis,
        )
    }

    /**
     * Rebuilds every [GroupKind.DYNAMIC_TOP] group whose schedule is due
     * (or forces all of them when [force] is true).
     */
    fun rebuildDueInSnapshot(
        snap: SerenitySnapshot,
        force: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): Pair<SerenitySnapshot, Int> {
        if (snap.nodes.isEmpty() || snap.groups.isEmpty()) return snap to 0
        var rebuiltCount = 0
        val updatedGroups = snap.groups.map { rule ->
            if (rule.kind == GroupKind.DYNAMIC_TOP && (force || NodeGroupEngine.isRebuildDue(rule, nowMillis))) {
                rebuiltCount++
                rebuildRule(rule, snap.nodes, nowMillis)
            } else {
                rule
            }
        }
        return if (rebuiltCount > 0) {
            snap.copy(groups = updatedGroups) to rebuiltCount
        } else {
            snap to 0
        }
    }
}
