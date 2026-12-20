package com.serenity.vpn.core.parser

import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredConfigParserTest {
    @Test
    fun parseXrayJson_extractsVlessAndSkipsFreedom() {
        val json = """
            {
              "outbounds": [
                {
                  "tag": "de-node",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [{
                      "address": "de.example.com",
                      "port": 443,
                      "users": [{"id": "11111111-1111-1111-1111-111111111111", "flow": "xtls-rprx-vision"}]
                    }]
                  },
                  "streamSettings": {
                    "network": "tcp",
                    "security": "reality",
                    "realitySettings": {"serverName": "example.com", "publicKey": "abc", "shortId": "01"}
                  }
                },
                { "tag": "direct", "protocol": "freedom" }
              ]
            }
        """.trimIndent()

        assertTrue(StructuredConfigParser.looksLikeXrayJson(json))
        val parsed = SubscriptionParser.parse(json, "sub1")
        assertEquals(1, parsed.nodes.size)
        val n = parsed.nodes.first()
        assertEquals(NodeProtocol.VLESS, n.protocol)
        assertEquals("de.example.com", n.server)
        assertEquals(443, n.port)
        assertEquals("reality", n.transport)
    }

    @Test
    fun parseClashYaml_extractsInlineAndBlockProxies() {
        val yaml = """
            proxies:
              - {name: "nl-ss", type: ss, server: nl.example.com, port: 8388, cipher: aes-256-gcm, password: secret}
              - name: "fi-trojan"
                type: trojan
                server: fi.example.com
                port: 443
                password: pw
                sni: fi.example.com
                tls: true
            proxy-groups:
              - name: Auto
        """.trimIndent()

        assertTrue(StructuredConfigParser.looksLikeClashYaml(yaml))
        val parsed = SubscriptionParser.parse(yaml, "sub2")
        assertEquals(2, parsed.nodes.size)
        assertEquals(NodeProtocol.SHADOWSOCKS, parsed.nodes[0].protocol)
        assertEquals(NodeProtocol.TROJAN, parsed.nodes[1].protocol)
        assertEquals("fi.example.com", parsed.nodes[1].rawParams["sni"])
    }
}
