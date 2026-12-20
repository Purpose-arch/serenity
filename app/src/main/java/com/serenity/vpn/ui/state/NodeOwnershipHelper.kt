package com.serenity.vpn.ui.state

import com.serenity.vpn.core.model.Node

/**
 * Tracks multi-subscription node ownership so deleting one subscription never removes
 * a node that is still provided by another subscription.
 */
internal object NodeOwnershipHelper {
    /** Merges [incoming] nodes into [existing], uniting [Node.subscriptionIds] for shared nodeIds. */
    fun mergeNodes(existing: List<Node>, incoming: List<Node>): List<Node> {
        val byId = LinkedHashMap<String, Node>(existing.size + incoming.size)
        for (node in existing) {
            byId[node.nodeId] = node.copy(subscriptionIds = node.ownerSubscriptionIds)
        }
        for (node in incoming) {
            val prev = byId[node.nodeId]
            if (prev == null) {
                byId[node.nodeId] = node.copy(subscriptionIds = node.ownerSubscriptionIds)
            } else {
                val mergedOwners = prev.ownerSubscriptionIds + node.ownerSubscriptionIds
                byId[node.nodeId] = prev.copy(
                    subscriptionIds = mergedOwners,
                    latencyMs = prev.latencyMs ?: node.latencyMs,
                    throughputKbps = prev.throughputKbps ?: node.throughputKbps,
                    stabilityPassed = prev.stabilityPassed ?: node.stabilityPassed,
                )
            }
        }
        return byId.values.toList()
    }

    /** Removes [subIds] from ownership sets; deletes nodes only when no owner remains. */
    fun removeOwners(nodes: List<Node>, subIds: Set<String>): List<Node> {
        if (subIds.isEmpty()) return nodes
        val result = ArrayList<Node>(nodes.size)
        for (node in nodes) {
            val remainingOwners = node.ownerSubscriptionIds - subIds
            if (remainingOwners.isEmpty()) continue
            val nextPrimary = if (node.subscriptionId in subIds) {
                remainingOwners.first()
            } else {
                node.subscriptionId
            }
            result.add(
                node.copy(
                    subscriptionId = nextPrimary,
                    subscriptionIds = remainingOwners,
                ),
            )
        }
        return result
    }
}
