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
        assertTrue(json.contains("\"fingerprint\":\"firefox\""))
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

    @Test
    fun normalizesRealityFingerprintForPostQuantumAndAllowsPinnedCerts() {
        val nodes = listOf(
            Node(
                nodeId = "r1",
                subscriptionId = "s1",
                tag = "nl_reality",
                name = "NL Reality",
                protocol = NodeProtocol.VLESS,
                transport = "reality",
                server = "nl.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-r",
                    "type" to "tcp",
                    "flow" to "xtls-rprx-vision",
                    "security" to "reality",
                    "fp" to "edge",
                    "pbk" to "pub123",
                    "sid" to "01ab",
                ),
            ),
            Node(
                nodeId = "g1",
                subscriptionId = "s1",
                tag = "de_grpc",
                name = "DE gRPC",
                protocol = NodeProtocol.VLESS,
                transport = "grpc",
                server = "de.example.com",
                port = 60443,
                rawParams = mapOf(
                    "auth" to "uuid-g",
                    "type" to "grpc",
                    "mode" to "gun",
                    "serviceName" to "svc",
                    "security" to "tls",
                    "pcs" to "4D:89:46:00",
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

        assertTrue(json.contains("\"fingerprint\":\"firefox\""))
        assertFalse(json.contains("\"fingerprint\":\"edge\""))
        assertFalse(json.contains("\"insecure\":true"))
    }

    @Test
    fun appliesFirefoxUtlsDefaultAndFragmentOnlyToPlainTlsAndPadsXhttp() {
        val nodes = listOf(
            Node(
                nodeId = "t1",
                subscriptionId = "s1",
                tag = "de_tls",
                name = "DE TLS",
                protocol = NodeProtocol.VLESS,
                transport = "ws",
                server = "de.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-t",
                    "type" to "ws",
                    "security" to "tls",
                ),
            ),
            Node(
                nodeId = "x1",
                subscriptionId = "s1",
                tag = "nl_xhttp",
                name = "NL XHTTP",
                protocol = NodeProtocol.VLESS,
                transport = "xhttp",
                server = "nl.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-x",
                    "type" to "xhttp",
                    "security" to "reality",
                    "pbk" to "pub123",
                ),
            ),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(tlsFragmentEnabled = true),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )

        assertTrue(json.contains("\"fingerprint\":\"firefox\""))
        assertTrue(json.contains("\"fragment\":true,\"fragment_fallback_delay\":\"500ms\""))
        assertTrue(json.contains("\"x_padding_bytes\":\"100-1000\""))
        // Only the non-REALITY TLS outbound should carry fragment
        assertTrue(json.split("\"fragment\":true").size == 2)
    }

    @Test
    fun routesRussiaDomainsToLocalDnsBeforeFakeIp() {
        val tempDir = java.nio.file.Files.createTempDirectory("serenity_rules_test").toFile()
        try {
            java.io.File(tempDir, "russia-domains.srs").writeText("SRS")
            val nodes = listOf(
                Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.example.com", 443),
            )
            val json = SingBoxConfigGenerator.generate(
                settings = AppSettings(routeMode = RouteMode.RULE, fakeIpEnabled = true),
                activeGroupTag = "grp_auto",
                activeGroupNodes = nodes,
                allNodes = nodes,
                localRulesDir = tempDir.absolutePath,
            )

            val ruDnsIdx = json.indexOf("{\"rule_set\":[\"russia-domains\"],\"server\":\"local-dns\"}")
            val fakeIpIdx = json.indexOf("\"server\":\"fakeip\"")
            assertTrue(ruDnsIdx >= 0)
            assertTrue(fakeIpIdx > ruDnsIdx)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
