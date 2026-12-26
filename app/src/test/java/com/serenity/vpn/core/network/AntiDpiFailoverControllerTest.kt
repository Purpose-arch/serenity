package com.serenity.vpn.core.network

import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiDpiFailoverControllerTest {

    private fun node(
        id: String,
        protocol: NodeProtocol,
        transport: String = "tcp",
        latencyMs: Int? = 80,
        sni: String? = null,
    ) = Node(
        nodeId = id,
        subscriptionId = "sub1",
        tag = id,
        name = id,
        protocol = protocol,
        transport = transport,
        server = "$id.invalid",
        port = 443,
        latencyMs = latencyMs,
        rawParams = if (sni != null) mapOf("sni" to sni) else emptyMap(),
    )

    @Test
    fun detectsDpiCutErrors() {
        val controller = AntiDpiFailoverController()
        assertTrue(controller.isDpiCutError("read tcp: connection reset by peer"))
        assertTrue(controller.isDpiCutError("tls handshake timeout"))
        assertTrue(controller.isDpiCutError("unexpected EOF"))
        assertFalse(controller.isDpiCutError("invalid password"))
    }

    @Test
    fun failsOverFromQuicToTcpXhttpOnCellular() {
        val controller = AntiDpiFailoverController()
        val hy2 = node("hy2", NodeProtocol.HYSTERIA2, transport = "quic", latencyMs = 40)
        val tuic = node("tuic", NodeProtocol.TUIC, transport = "quic", latencyMs = 50)
        val vless = node("vless_xhttp", NodeProtocol.VLESS, transport = "xhttp", latencyMs = 110)

        val decision = controller.chooseFailover(
            failedNode = hy2,
            candidates = listOf(hy2, tuic, vless),
            networkKind = NetworkKind.CELLULAR,
            errorText = "quic handshake timeout",
            nowMs = 1_000L,
        )

        assertNotNull(decision)
        assertEquals("vless_xhttp", decision?.targetNode?.nodeId)
        assertTrue(decision!!.reasonRu.contains("quic"))
    }

    @Test
    fun appliesExponentialCooldownAndClearsOnSuccess() {
        val controller = AntiDpiFailoverController(baseCooldownMs = 10_000L, maxCooldownMs = 60_000L)
        val a = node("node_a", NodeProtocol.VLESS, sni = "sni-a.invalid")
        val sameSni = node("node_b", NodeProtocol.VLESS, sni = "sni-a.invalid")

        val until1 = controller.recordDpiFailure(a, "connection reset", nowMs = 1_000L)
        val until2 = controller.recordDpiFailure(a, "unexpected EOF", nowMs = 2_000L)

        assertEquals(11_000L, until1)
        assertEquals(22_000L, until2)
        assertTrue(controller.isCoolingDown(a, nowMs = 15_000L))
        assertTrue(controller.isCoolingDown(sameSni, nowMs = 15_000L))

        controller.recordSuccess(a)
        assertFalse(controller.isCoolingDown(a, nowMs = 15_000L))
        assertFalse(controller.isCoolingDown(sameSni, nowMs = 15_000L))
    }
}
