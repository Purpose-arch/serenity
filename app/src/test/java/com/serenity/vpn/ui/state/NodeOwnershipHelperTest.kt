package com.serenity.vpn.ui.state

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeOwnershipHelperTest {
    private fun node(id: String, subId: String, latency: Int? = null) = Node(
        nodeId = id,
        subscriptionId = subId,
        tag = id,
        name = id,
        protocol = NodeProtocol.VLESS,
        server = "example.com",
        port = 443,
        latencyMs = latency,
    )

    @Test
    fun mergeNodes_unitesOwnersAndPreservesLatency() {
        val first = listOf(node("n1", "subA", latency = 45), node("n2", "subA"))
        val second = listOf(node("n1", "subB", latency = 90), node("n3", "subB"))

        val merged = NodeOwnershipHelper.mergeNodes(first, second)

        assertEquals(3, merged.size)
        val shared = merged.first { it.nodeId == "n1" }
        assertEquals(setOf("subA", "subB"), shared.ownerSubscriptionIds)
        assertEquals(45, shared.latencyMs)
    }

    @Test
    fun removeOwners_keepsSharedNodeAndReassignsPrimary() {
        val merged = NodeOwnershipHelper.mergeNodes(
            listOf(node("shared", "subA"), node("onlyA", "subA")),
            listOf(node("shared", "subB"), node("onlyB", "subB")),
        )

        val afterDeleteA = NodeOwnershipHelper.removeOwners(merged, setOf("subA"))

        assertEquals(2, afterDeleteA.size)
        val shared = afterDeleteA.first { it.nodeId == "shared" }
        assertEquals("subB", shared.subscriptionId)
        assertEquals(setOf("subB"), shared.ownerSubscriptionIds)
        assertTrue(afterDeleteA.none { it.nodeId == "onlyA" })
    }

    @Test
    fun removeOwners_deletesNodeWhenLastOwnerRemoved() {
        val nodes = listOf(node("n1", "subA"))
        val remaining = NodeOwnershipHelper.removeOwners(nodes, setOf("subA"))
        assertTrue(remaining.isEmpty())
    }
}
