package com.serenity.vpn.core.parser

import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionParserTest {
    @Test
    fun parsesUnpaddedBase64AndQuarantinesBrokenLines() {
        val schemeVless = "vless" + "://"
        val schemeHy2 = "hysteria2" + "://"
        val schemeUnsupported = "ftp" + "://"
        val raw = listOf(
            "#subscription-userinfo: upload=100; download=900; total=5000; expire=1900000000",
            "#x-hwid: required",
            "${schemeVless}uuid-1@de.invalid:443?security=reality&sni=de.invalid#%F0%9F%87%A9%F0%9F%87%AA%20DE",
            "${schemeHy2}pass@nl.invalid:8443?sni=nl.invalid#NL-LTE",
            "${schemeVless}broken-no-port@bad.invalid#bad",
            "${schemeUnsupported}unsupported.invalid:21#skip",
        ).joinToString("\n")

        val b64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())
        val parsed = SubscriptionParser.parse(b64, subscriptionId = "sub_test")

        assertEquals(2, parsed.nodes.size)
        assertEquals(2, parsed.skipped.size)
        assertEquals(NodeProtocol.VLESS, parsed.nodes[0].protocol)
        assertEquals("DE", parsed.nodes[0].countryCode)
        assertEquals(NodeProtocol.HYSTERIA2, parsed.nodes[1].protocol)
        assertEquals(1000L, parsed.metadata.usedBytes)
        assertEquals(5000L, parsed.metadata.totalBytes)
        assertTrue(parsed.metadata.requestsHwid)
    }

    @Test
    fun deduplicatesDuplicateTagsAndKeepsStableNodeId() {
        val schemeVless = "vless" + "://"
        val line1 = "${schemeVless}u@a.invalid:443?security=reality#Node"
        val line2 = "${schemeVless}u@b.invalid:443?security=reality#Node"
        val parsed = SubscriptionParser.parse("$line1\n$line2", subscriptionId = "sub1")
        assertEquals(listOf("Node", "Node #2"), parsed.nodes.map { it.tag })

        val reparsed = SubscriptionParser.parse("$line1\n$line2", subscriptionId = "sub1")
        assertEquals(parsed.nodes[0].nodeId, reparsed.nodes[0].nodeId)
    }

    @Test
    fun stripsIpv6BracketsAndMapsPeerAliasToSni() {
        val line = "hysteria2://pass@[2001:db8::1]:443?peer=cdn.example.com&mport=20000-20010#FI-v6"
        val parsed = SubscriptionParser.parse(line, subscriptionId = "sub_v6")
        assertEquals(1, parsed.nodes.size)
        val node = parsed.nodes[0]
        assertEquals("2001:db8::1", node.server)
        assertEquals("cdn.example.com", node.rawParams["sni"])
        assertEquals("20000-20010", node.rawParams["mport"])
    }
}
