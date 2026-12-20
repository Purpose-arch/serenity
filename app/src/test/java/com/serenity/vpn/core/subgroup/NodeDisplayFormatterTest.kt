package com.serenity.vpn.core.subgroup

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeDisplaySettings
import com.serenity.vpn.core.model.NodeProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeDisplayFormatterTest {

    private fun sampleNode(
        name: String,
        protocol: NodeProtocol = NodeProtocol.VLESS,
        transport: String = "grpc",
        security: String = "reality",
    ) = Node(
        nodeId = "id-1",
        subscriptionId = "sub-1",
        tag = "tag-1",
        name = name,
        protocol = protocol,
        transport = transport,
        server = "example.com",
        port = 443,
        rawParams = mapOf("security" to security),
    )

    @Test
    fun stripFlags_handlesEmptyAndUnicodePairs() {
        assertEquals("", NodeDisplayFormatter.stripFlags(""))
        assertEquals(" Germany", NodeDisplayFormatter.stripFlags("🇩🇪 Germany"))
        assertEquals("A B", NodeDisplayFormatter.stripFlags("🇺🇸A 🇯🇵B"))
    }

    @Test
    fun cleanTitle_removesNumbersMultipliersAndEdgeNoise() {
        val settings = NodeDisplaySettings()
        assertEquals("germany", NodeDisplayFormatter.cleanTitle("🇩🇪 Germany №1 2x", settings))
        assertEquals("finland", NodeDisplayFormatter.cleanTitle("🇫🇮 - Finland #3 x1.5 |", settings))
    }

    @Test
    fun cleanTitle_handlesEmptyAndVeryLongNames() {
        val settings = NodeDisplaySettings()
        assertEquals("", NodeDisplayFormatter.cleanTitle("", settings))
        val longName = "🇩🇪 " + "berlin ".repeat(30)
        val cleaned = NodeDisplayFormatter.cleanTitle(longName, settings)
        assertTrue(cleaned.startsWith("berlin"))
        assertFalse(cleaned.contains("🇩🇪"))
    }

    @Test
    fun format_preservesBadgeFromRawEmojiMarker() {
        val node = sampleNode("🇩🇪 Germany ✨ №2")
        val settings = NodeDisplaySettings(showSecurity = true)
        val formatted = NodeDisplayFormatter.format(node, settings)
        assertEquals("germany", formatted.title)
        assertTrue(formatted.subtitle.contains("vless"))
        assertTrue(formatted.subtitle.contains("grpc"))
        assertTrue(formatted.subtitle.contains("reality"))
        assertTrue(formatted.subtitle.contains("gemini"))
    }
}
