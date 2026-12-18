package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.GroupFilter
import com.serenity.vpn.core.model.NetworkKind
import com.serenity.vpn.core.model.NetworkScope
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeGroupRule
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeGroupEngineTest {
    private val nodes = listOf(
        Node("1", "sub1", "ru1", "🇷🇺 Moscow Fast", NodeProtocol.VLESS, "reality", "1.1.1.1", 443),
        Node("2", "sub1", "ru2", "RU-SPB Direct", NodeProtocol.HYSTERIA2, "", "2.2.2.2", 443),
        Node("3", "sub1", "forum", "Forum Node DE 🇩🇪", NodeProtocol.VLESS, "reality", "3.3.3.3", 443),
        Node("4", "sub1", "nl_lte", "🇳🇱 Netherlands LTE", NodeProtocol.HYSTERIA2, "", "4.4.4.4", 443),
        Node("5", "sub1", "fi_wifi", "🇫🇮 Finland WiFi", NodeProtocol.TROJAN, "ws", "5.5.5.5", 443),
    )

    @Test
    fun excludeRuNeverMatchesForumOrGroupSubstring() {
        val rule = NodeGroupRule(
            id = "no_ru",
            name = "без рф",
            exclude = GroupFilter(countries = listOf("RU")),
        )
        val result = NodeGroupEngine.evaluate(CompiledNodeGroupRule(rule), nodes)
        val matchedIds = result.matched.map { it.nodeId }.toSet()
        assertFalse("1" in matchedIds)
        assertFalse("2" in matchedIds)
        assertTrue("3" in matchedIds) // "Forum" contains "ru" — must NOT be excluded!
        assertTrue("4" in matchedIds)
        assertTrue("5" in matchedIds)
        assertEquals(ExclusionReason.COUNTRY_EXCLUDED, result.excluded["1"])
        assertEquals(ExclusionReason.COUNTRY_EXCLUDED, result.excluded["2"])
    }

    @Test
    fun excludeOverridesInclude() {
        val rule = NodeGroupRule(
            id = "hy2_no_ru",
            name = "hy2 без рф",
            include = GroupFilter(protocols = listOf(NodeProtocol.HYSTERIA2)),
            exclude = GroupFilter(countries = listOf("RU")),
        )
        val result = NodeGroupEngine.evaluate(CompiledNodeGroupRule(rule), nodes)
        assertEquals(listOf("4"), result.matched.map { it.nodeId })
    }

    @Test
    fun selectActiveRuleRespectsNetworkScope() {
        val lteRule = NodeGroupRule(id = "lte", name = "lte", networkScope = NetworkScope.CELLULAR_ONLY, sortOrder = 0)
        val wifiRule = NodeGroupRule(id = "wifi", name = "wi-fi", networkScope = NetworkScope.WIFI_ONLY, sortOrder = 1)
        val allRule = NodeGroupRule(id = "all", name = "все", networkScope = NetworkScope.ALL, sortOrder = 2)
        val rules = listOf(lteRule, wifiRule, allRule)

        assertEquals("lte", NodeGroupEngine.selectActiveRule(rules, NetworkKind.CELLULAR)?.id)
        assertEquals("wifi", NodeGroupEngine.selectActiveRule(rules, NetworkKind.WIFI)?.id)
        assertEquals("all", NodeGroupEngine.selectActiveRule(rules, NetworkKind.OTHER)?.id)
        assertEquals("wifi", NodeGroupEngine.selectActiveRule(rules, NetworkKind.CELLULAR, pinnedRuleId = "wifi")?.id)
    }

    @Test
    fun emptyMatchUsesFallbackWithoutRu() {
        val rule = NodeGroupRule(
            id = "empty_jp",
            name = "jp",
            include = GroupFilter(countries = listOf("JP")),
            exclude = GroupFilter(countries = listOf("RU")),
        )
        val result = NodeGroupEngine.evaluate(CompiledNodeGroupRule(rule), nodes, enableFallback = true)
        assertTrue(result.usedFallback)
        assertTrue(result.matched.none { it.nodeId == "1" || it.nodeId == "2" })
        assertEquals(3, result.matched.size)
    }
}
