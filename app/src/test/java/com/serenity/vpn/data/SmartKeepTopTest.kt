package com.serenity.vpn.data

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartKeepTopTest {
    private fun node(id: String, latencyMs: Int?): Node = Node(
        nodeId = id,
        subscriptionId = "sub1",
        tag = id,
        name = id,
        protocol = NodeProtocol.VLESS,
        server = "example.com",
        port = 443,
        latencyMs = latencyMs,
    )

    @Test
    fun selectsFastestAliveAndSkipsDeadNodes() {
        val pool = listOf(
            node("dead1", NodeLatencyTester.TIMEOUT_MS),
            node("slow", 280),
            node("fast1", 40),
            node("fast2", 75),
            node("mid", 140),
        )
        val selected = NodeLatencyTester.selectSmartKeepTopNodes(
            nodes = pool,
            latencyProvider = { it.latencyMs },
            maxTop = 3,
        )
        assertEquals(listOf("fast1", "fast2", "mid"), selected.map { it.nodeId })
    }

    @Test
    fun fillsRemainingSlotsWithUntestedNodes() {
        val pool = listOf(
            node("fast1", 50),
            node("dead1", NodeLatencyTester.TIMEOUT_MS),
            node("untested1", null),
            node("untested2", null),
            node("untested3", null),
        )
        val selected = NodeLatencyTester.selectSmartKeepTopNodes(
            nodes = pool,
            latencyProvider = { it.latencyMs },
            maxTop = 3,
        )
        assertEquals(listOf("fast1", "untested1", "untested2"), selected.map { it.nodeId })
    }
}
