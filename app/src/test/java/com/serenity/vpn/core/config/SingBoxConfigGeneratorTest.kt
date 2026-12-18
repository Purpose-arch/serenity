package com.serenity.vpn.core.config

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxConfigGeneratorTest {
    @Test
    fun generatesModern114ConfigWithoutLegacyFieldsOrLocalPorts() {
        val nodes = listOf(
            Node("n1", "s1", "de1", "🇩🇪 DE", NodeProtocol.VLESS, "reality", "de.example.com", 443),
            Node("n2", "s1", "nl1", "🇳🇱 NL", NodeProtocol.HYSTERIA2, "", "nl.example.com", 443),
        )
        val json = SingBoxConfigGenerator.generate(
            settings = AppSettings(),
            activeGroupTag = "grp_auto",
            activeGroupNodes = nodes,
            allNodes = nodes,
            bypassPackages = listOf("ru.sberbankmobile"),
            localRulesDir = "/data/user/0/com.serenity.vpn/files/rules",
        )

        assertTrue(json.contains("\"stack\":\"mixed\""))
        assertTrue(json.contains("\"mtu\":1400"))
        assertTrue(json.contains("\"store_rdrc\":true"))
        assertTrue(json.contains("\"store_fakeip\":true"))
        assertTrue(json.contains("\"idle_timeout\":\"30m\""))
        assertTrue(json.contains("\"tolerance\":150"))
        assertTrue(json.contains("\"protocol\":\"quic\",\"action\":\"reject\""))
        assertTrue(json.contains("\"inet6_range\":\"2001:2::/48\""))
        assertTrue(json.contains("ru.sberbankmobile"))
        assertFalse(json.contains("\"172.16.0.0/12\""))
        assertFalse(json.contains("\"fc00::/7\""))
        assertFalse(json.contains("\"geoip\""))
        assertFalse(json.contains("\"geosite\""))
        assertFalse(json.contains("clash_api"))
        assertFalse(json.contains("127.0.0.1"))
    }
}
