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
        assertFalse(json.contains("\"independent_cache\""))
        assertTrue(json.contains("\"type\":\"https\",\"server\":\"1.1.1.1\""))
        assertFalse(json.contains("\"remote-dns-backup\""))
        assertTrue(json.contains("\"interrupt_exist_connections\":false"))
        assertTrue(json.contains("\"timeout\":\"150ms\""))
        assertTrue(json.contains("\"port\":53,\"action\":\"hijack-dns\""))
        assertTrue(json.contains("\"mtu\":1400"))
        assertTrue(json.contains("\"store_dns\":true"))
        assertFalse(json.contains("\"store_rdrc\""))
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
    fun appliesFirefoxUtlsDefaultAndFragmentToTlsAndRealityAndPadsXhttp() {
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
        assertTrue(json.contains("\"record_fragment\":true"))
        assertTrue(json.contains("\"x_padding_bytes\":\"100-1000\""))
        // Both plain TLS and REALITY outbounds receive fragment in sing-box-lx
        assertTrue(json.split("\"fragment\":true").size == 3)
    }

    @Test
    fun emitsHysteria2ServerPortsBandwidthAndOmitsQuicUtlsAndInvalidShortId() {
        val nodes = listOf(
            Node(
                nodeId = "h1",
                subscriptionId = "s1",
                tag = "hy_hop",
                name = "FI HY2",
                protocol = NodeProtocol.HYSTERIA2,
                transport = "",
                server = "fi.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "pass123",
                    "mport" to "20000-40000,8443",
                    "up" to "50 Mbps",
                    "down" to "200",
                    "obfs" to "salamander",
                    "obfs-password" to "obfspw",
                    "fp" to "chrome",
                ),
            ),
            Node(
                nodeId = "r_bad",
                subscriptionId = "s1",
                tag = "bad_sid",
                name = "Bad SID",
                protocol = NodeProtocol.VLESS,
                transport = "reality",
                server = "de.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-b",
                    "security" to "reality",
                    "pbk" to "pub123",
                    "sid" to "0123456789abcdef00",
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

        assertTrue(json.contains("\"server_ports\":[\"20000:40000\",\"8443:8443\"]"))
        assertTrue(json.contains("\"up_mbps\":50"))
        assertTrue(json.contains("\"down_mbps\":200"))
        assertTrue(json.contains("\"type\":\"salamander\""))
        assertFalse(json.contains("0123456789abcdef00"))
        // Only VLESS REALITY gets uTLS, not Hysteria2 QUIC
        assertTrue(json.split("\"utls\"").size == 2)
    }

    @Test
    fun routesRussiaDomainsToLocalDnsBeforeFakeIp() {
        val tempDir = java.nio.file.Files.createTempDirectory("serenity_rules_test").toFile()
        try {
            val validBytes = ByteArray(1024).apply {
                this[0] = 'S'.code.toByte()
                this[1] = 'R'.code.toByte()
                this[2] = 'S'.code.toByte()
            }
            java.io.File(tempDir, "russia-domains.srs").writeBytes(validBytes)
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
            val ptrIdx = json.indexOf("\".in-addr.arpa\",\".ip6.arpa\"")
            assertTrue(ptrIdx >= 0 && ptrIdx < fakeIpIdx)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun emitsDisorderFragmentWithoutDeprecatedRecordFragmentForSingBox115() {
        val nodes = listOf(
            Node(
                nodeId = "r1",
                subscriptionId = "s1",
                tag = "de_reality",
                name = "DE Reality",
                protocol = NodeProtocol.VLESS,
                transport = "tcp",
                server = "de.example.com",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-r",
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
            useSingBox115TlsFragment = true,
        )

        assertTrue(json.contains("\"fragment\":\"disorder\""))
        assertFalse(json.contains("\"fragment\":true"))
        assertFalse(json.contains("\"record_fragment\""))
    }

    @Test
    fun emitsConfiguredTunStackFullConeNatAndStrictRoute() {
        val nodes = listOf(
            Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.example.com", 443),
        )
        val systemJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(
                tunStack = com.serenity.vpn.core.model.TunStack.SYSTEM,
                endpointIndependentNat = true,
                strictRouteEnabled = true,
            ),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )
        assertTrue(systemJson.contains("\"stack\":\"system\""))
        assertTrue(systemJson.contains("\"strict_route\":true"))
        assertTrue(systemJson.contains("\"endpoint_independent_nat\":true"))

        val auto114Json = SingBoxConfigGenerator.generate(
            settings = AppSettings(tunStack = com.serenity.vpn.core.model.TunStack.AUTO),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
            useSingBox115Stack = false,
        )
        assertTrue(auto114Json.contains("\"stack\":\"gvisor\""))
        assertTrue(auto114Json.contains("\"strict_route\":false"))
        assertFalse(auto114Json.contains("endpoint_independent_nat"))

        val auto115Json = SingBoxConfigGenerator.generate(
            settings = AppSettings(tunStack = com.serenity.vpn.core.model.TunStack.AUTO),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
            useSingBox115Stack = true,
        )
        assertFalse(auto115Json.contains("\"stack\""))
    }

    @Test
    fun emitsAnyTlsShadowTlsEchCertPinAndXmux() {
        val nodes = listOf(
            Node(
                nodeId = "a1",
                subscriptionId = "s1",
                tag = "any_de",
                name = "AnyTLS DE",
                protocol = NodeProtocol.ANYTLS,
                transport = "",
                server = "any.invalid",
                port = 443,
                rawParams = mapOf(
                    "auth" to "secret-any",
                    "sni" to "any.invalid",
                    "pcs" to "00:01:02:03:04:05:06:07:08:09:0a:0b:0c:0d:0e:0f:10:11:12:13:14:15:16:17:18:19:1a:1b:1c:1d:1e:1f",
                    "insecure" to "1",
                    "ech" to "test-ech-config",
                ),
            ),
            Node(
                nodeId = "st1",
                subscriptionId = "s1",
                tag = "st_nl",
                name = "ShadowTLS NL",
                protocol = NodeProtocol.SHADOWTLS,
                transport = "",
                server = "st.invalid",
                port = 8443,
                rawParams = mapOf("auth" to "st-pass", "version" to "3"),
            ),
            Node(
                nodeId = "xm1",
                subscriptionId = "s1",
                tag = "xhttp_xmux",
                name = "XHTTP XMUX",
                protocol = NodeProtocol.VLESS,
                transport = "xhttp",
                server = "xm.invalid",
                port = 443,
                rawParams = mapOf(
                    "auth" to "uuid-xm",
                    "type" to "xhttp",
                    "security" to "tls",
                    "xmux" to "{\"maxConcurrency\":\"16-32\"}",
                ),
            ),
            Node("awg1", "s1", "awg_fi", "AWG FI", NodeProtocol.AMNEZIAWG, "", "192.0.2.1", 51820),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )

        assertTrue(json.contains("\"type\":\"anytls\""))
        assertTrue(json.contains("\"type\":\"shadowtls\""))
        assertTrue(json.contains("\"version\":3"))
        assertTrue(json.contains("\"certificate_public_key_sha256\":[\"AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8=\"]"))
        assertFalse(json.contains("\"insecure\":true"))
        assertTrue(json.contains("\"ech\":{\"enabled\":true,\"config\":[\"test-ech-config\"]}"))
        assertTrue(json.contains("\"xmux\":{\"maxConcurrency\":\"16-32\"}"))
        assertFalse(json.contains("\"type\":\"amneziawg\""))
    }

    @Test
    fun respectsPerAppModeInRouteRules() {
        val nodes = listOf(
            Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.invalid", 443),
        )
        val bypassJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(perAppMode = com.serenity.vpn.core.model.PerAppMode.BYPASS),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            bypassPackages = listOf("ru.sberbankmobile"),
            localRulesDir = "",
        )
        assertTrue(bypassJson.contains("\"package_name\":[\"ru.sberbankmobile\"]"))

        val allJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(perAppMode = com.serenity.vpn.core.model.PerAppMode.ALL),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            bypassPackages = listOf("ru.sberbankmobile"),
            localRulesDir = "",
        )
        assertFalse(allJson.contains("\"package_name\""))

        val allowOnlyJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(perAppMode = com.serenity.vpn.core.model.PerAppMode.ALLOW_ONLY),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            bypassPackages = listOf("ru.sberbankmobile"),
            localRulesDir = "",
        )
        assertFalse(allowOnlyJson.contains("\"package_name\""))
    }

    @Test
    fun enforcesAuthForOptInLanSharingAndClosesPortsByDefault() {
        val nodes = listOf(
            Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.invalid", 443),
        )
        val defaultJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )
        assertFalse(defaultJson.contains("\"type\":\"socks\""))
        assertFalse(defaultJson.contains("\"listen\""))

        val noCredsJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(lanSharingEnabled = true, lanSharingUser = "", lanSharingPassword = ""),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )
        assertFalse(noCredsJson.contains("\"type\":\"socks\""))

        val enabledJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(
                lanSharingEnabled = true,
                lanSharingPort = 10808,
                lanSharingUser = "serenity",
                lanSharingPassword = "strong-test-password",
            ),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )
        assertTrue(enabledJson.contains("\"type\":\"socks\""))
        assertTrue(enabledJson.contains("\"listen_port\":10808"))
        assertTrue(enabledJson.contains("\"users\":[{\"username\":\"serenity\",\"password\":\"strong-test-password\"}]"))
    }

    @Test
    fun emitsCustomRouteRulesInPriorityOrderBeforeBuiltInRules() {
        val nodes = listOf(
            Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.invalid", 443),
        )
        val rules = listOf(
            com.serenity.vpn.core.model.CustomRouteRule(
                id = "r1",
                matchType = com.serenity.vpn.core.model.RouteRuleMatchType.DOMAIN_SUFFIX,
                value = "proxy.invalid",
                action = com.serenity.vpn.core.model.RouteRuleAction.PROXY,
            ),
            com.serenity.vpn.core.model.CustomRouteRule(
                id = "r2",
                matchType = com.serenity.vpn.core.model.RouteRuleMatchType.DOMAIN,
                value = "direct.invalid",
                action = com.serenity.vpn.core.model.RouteRuleAction.DIRECT,
            ),
            com.serenity.vpn.core.model.CustomRouteRule(
                id = "r3",
                matchType = com.serenity.vpn.core.model.RouteRuleMatchType.IP_CIDR,
                value = "198.51.100.0/24",
                action = com.serenity.vpn.core.model.RouteRuleAction.BLOCK,
            ),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(routeMode = RouteMode.RULE, customRouteRules = rules),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            localRulesDir = "",
        )
        val routeStart = json.indexOf("\"route\":{")
        val blockIdx = json.indexOf("\"198.51.100.0/24\"", startIndex = routeStart)
        val directIdx = json.indexOf("\"direct.invalid\"", startIndex = routeStart)
        val proxyIdx = json.indexOf("\"proxy.invalid\"", startIndex = routeStart)
        val ruSuffixIdx = json.indexOf("\".ru\",\".su\"", startIndex = routeStart)
        assertTrue(routeStart >= 0)
        assertTrue(blockIdx in routeStart until directIdx)
        assertTrue(directIdx < proxyIdx)
        assertTrue(proxyIdx < ruSuffixIdx)
    }

    @Test
    fun emitsDetourForAcyclicGroupChainAndOmitsOnCycle() {
        val bridge = com.serenity.vpn.core.model.NodeGroupRule(id = "grp_bridge", name = "bridge")
        val exit = com.serenity.vpn.core.model.NodeGroupRule(
            id = "grp_exit",
            name = "exit",
            chainDetourGroupId = "grp_bridge",
        )
        val validDetour = SingBoxConfigGenerator.resolveGroupDetourTag(exit, listOf(bridge, exit))
        assertTrue(validDetour == "grp_bridge")

        val cyclicBridge = bridge.copy(chainDetourGroupId = "grp_exit")
        val cyclicDetour = SingBoxConfigGenerator.resolveGroupDetourTag(exit, listOf(cyclicBridge, exit))
        assertTrue(cyclicDetour == null)

        val exitNode = Node("n1", "s1", "de1", "DE", NodeProtocol.TROJAN, "", "de.invalid", 443)
        val bridgeNode = Node("n2", "s1", "grp_bridge", "Bridge", NodeProtocol.TROJAN, "", "br.invalid", 443)
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_exit",
            activeGroupNodes = listOf(exitNode),
            allNodes = listOf(exitNode, bridgeNode),
            localRulesDir = "",
            groupDetourTag = validDetour,
        )
        assertTrue(json.contains("\"detour\":\"grp_bridge\""))

        // Omit detour when target outbound is absent from the generated config.
        val missingTargetJson = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_exit",
            activeGroupNodes = listOf(exitNode),
            allNodes = listOf(exitNode),
            localRulesDir = "",
            groupDetourTag = validDetour,
        )
        assertFalse(missingTargetJson.contains("\"detour\":\"grp_bridge\""))
    }
}
