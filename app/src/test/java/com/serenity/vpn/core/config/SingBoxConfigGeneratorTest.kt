package com.serenity.vpn.core.config

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.RouteMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxConfigGeneratorTest {
    @Test
    fun generatesModern114ConfigWithoutLegacyFieldsOrLocalPorts() {
        val nodes = listOf(
            Node(
                nodeId = "n1",
                subscriptionId = "s1",
                tag = "de1",
                name = "🇩🇪 DE",
                protocol = NodeProtocol.VLESS,
                transport = "reality",
                server = "de.example.com",
                port = 443,
                rawParams = mapOf("security" to "reality", "pbk" to "abc123", "auth" to "uuid-1"),
            ),
            Node("n2", "s1", "nl1", "🇳🇱 NL", NodeProtocol.HYSTERIA2, "", "nl.example.com", 443),
            Node("n3", "s1", "wg1", "WG", NodeProtocol.WIREGUARD, "", "1.2.3.4", 51820),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            bypassPackages = listOf("ru.sberbankmobile"),
            localRulesDir = "/data/user/0/com.serenity.vpn/files/rules",
        )

        assertTrue(json.contains("\"stack\":\"gvisor\""))
        assertTrue(json.contains("\"level\":\"info\""))
        assertTrue(json.contains("\"type\":\"https\",\"server\":\"1.1.1.1\""))
        assertTrue(json.contains("\"port\":53,\"action\":\"hijack-dns\""))
        assertTrue(json.contains("\"mtu\":1400"))
        assertTrue(json.contains("\"store_rdrc\":true"))
        assertTrue(json.contains("\"store_fakeip\":true"))
        assertTrue(json.contains("\"idle_timeout\":\"30m\""))
        assertTrue(json.contains("\"tolerance\":150"))
        assertTrue(json.contains("\"protocol\":\"quic\",\"action\":\"reject\""))
        assertTrue(json.contains("\"inet6_range\":\"2001:2::/48\""))
        assertTrue(json.contains("\"fingerprint\":\"chrome\""))
        assertTrue(json.contains("ru.sberbankmobile"))
        assertFalse(json.contains("\"type\":\"wireguard\""))
        assertFalse(json.contains("\"172.16.0.0/12\""))
        assertFalse(json.contains("\"fc00::/7\""))
        assertFalse(json.contains("\"geoip\""))
        assertFalse(json.contains("\"geosite\""))
        assertFalse(json.contains("clash_api"))
        assertFalse(json.contains("127.0.0.1"))
    }

    @Test
    fun omitsIpLiteralServerNameAndFakeIpInDirectMode() {
        val nodes = listOf(
            Node("n1", "s1", "tr1", "TR", NodeProtocol.TROJAN, "", "93.184.216.34", 443),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(routeMode = RouteMode.DIRECT),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )

        assertFalse(json.contains("\"server_name\":\"93.184.216.34\""))
        assertFalse(json.contains("\"type\":\"fakeip\""))
        assertTrue(json.contains("\"final\":\"local-dns\""))
    }

    @Test
    fun emitsXhttpTransportAndDropsIncompatibleFlowForVless() {
        val nodes = listOf(
            Node(
                nodeId = "x1",
                subscriptionId = "s1",
                tag = "pl_xhttp",
                name = "PL XHTTP",
                protocol = NodeProtocol.VLESS,
                transport = "xhttp",
                server = "pl.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-x",
                    "type" to "xhttp",
                    "mode" to "packet-up",
                    "host" to "cdn.example.com",
                    "path" to "/api/x",
                    "security" to "reality",
                    "pbk" to "pub123",
                    "sid" to "01ab",
                    "flow" to "xtls-rprx-vision",
                ),
            ),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )

        assertTrue(json.contains("\"type\":\"xhttp\""))
        assertTrue(json.contains("\"mode\":\"packet-up\""))
        assertTrue(json.contains("\"host\":\"cdn.example.com\""))
        assertTrue(json.contains("\"path\":\"/api/x\""))
        assertFalse(json.contains("\"flow\""))
    }
}
