package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.NodeGroupRule

/**
 * Validates multi-hop proxy chain references (`chainDetourGroupId`) to prevent cycles (DAG check) (`P2-04`).
 */
object ProxyChainValidator {
    /**
     * Returns `true` if the `chainDetourGroupId` graph across [groups] contains no cycles.
     */
    fun isAcyclic(groups: List<NodeGroupRule>): Boolean {
        val detourById = groups.associate { it.id to it.chainDetourGroupId }
        for (startId in detourById.keys) {
            if (hasCycleFrom(startId, detourById)) return false
        }
        return true
    }

    /**
     * Returns `true` if setting [groupId]'s `chainDetourGroupId` to [candidateDetourId] is safe (no cycle).
     */
    fun canSetDetour(
        groups: List<NodeGroupRule>,
        groupId: String,
        candidateDetourId: String?,
    ): Boolean {
        if (candidateDetourId.isNullOrBlank()) return true
        if (candidateDetourId == groupId) return false
        val detourById = groups.associate { it.id to it.chainDetourGroupId }.toMutableMap()
        detourById[groupId] = candidateDetourId
        return !hasCycleFrom(groupId, detourById)
    }

    private fun hasCycleFrom(
        startId: String,
        detourById: Map<String, String?>,
    ): Boolean {
        val visited = HashSet<String>()
        var current: String? = startId
        while (current != null) {
            if (!visited.add(current)) return true
            current = detourById[current]?.takeIf { it.isNotBlank() }
        }
        return false
    }
}
