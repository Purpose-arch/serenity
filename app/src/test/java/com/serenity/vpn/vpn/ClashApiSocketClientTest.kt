package com.serenity.vpn.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClashApiSocketClientTest {

    @Test
    fun parsesValidConnectionsPayload() {
        val json = """
            {
              "connections": [
                {
                  "id": "conn-1",
                  "metadata": {
                    "host": "api.invalid",
                    "destinationPort": "443",
                    "network": "TCP"
                  },
                  "rule": "domain_suffix=.invalid",
                  "chains": ["proxy", "nl-vless"],
                  "upload": 2048,
                  "download": 1048576
                },
                {
                  "id": "conn-2",
                  "metadata": {
                    "destinationIP": "192.0.2.1",
                    "destinationPort": "53",
                    "network": "udp"
                  },
                  "upload": 120,
                  "download": 240
                }
              ]
            }
        """.trimIndent()

        val parsed = ClashApiSocketClient.parseConnectionsJson(json)
        assertEquals(2, parsed.size)
        assertEquals("conn-1", parsed[0].id)
        assertEquals("api.invalid:443", parsed[0].displayTarget)
        assertEquals("tcp", parsed[0].network)
        assertEquals("proxy → nl-vless", parsed[0].displayChain)
        assertEquals(2048L, parsed[0].uploadBytes)
        assertEquals(1048576L, parsed[0].downloadBytes)
        assertEquals("192.0.2.1:53", parsed[1].displayTarget)
    }

    @Test
    fun returnsEmptyOnBlankOrMalformedJson() {
        assertTrue(ClashApiSocketClient.parseConnectionsJson("").isEmpty())
        assertTrue(ClashApiSocketClient.parseConnectionsJson("{broken").isEmpty())
        assertTrue(ClashApiSocketClient.parseConnectionsJson("{}").isEmpty())
    }

    @Test
    fun formatsBytesCompactly() {
        assertEquals("512b", ClashApiSocketClient.formatBytes(512))
        assertEquals("2.0k", ClashApiSocketClient.formatBytes(2048))
        assertEquals("1.0m", ClashApiSocketClient.formatBytes(1024L * 1024L))
        assertEquals("1.50g", ClashApiSocketClient.formatBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun decodesChunkedHttpBody() {
        val chunked = "10\r\n{\"connections\":[\r\n2\r\n]}\r\n0\r\n\r\n"
        assertEquals("{\"connections\":[]}", ClashApiSocketClient.decodeChunkedBody(chunked))
    }

    @Test
    fun decodesChunkedHttpBodyWithMultibyteUtf8() {
        val payload = "{\"chains\":[\"🇷🇺 Россия → авто\"]}"
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val chunked = "${bytes.size.toString(16)}\r\n$payload\r\n0\r\n\r\n"
        assertEquals(payload, ClashApiSocketClient.decodeChunkedBody(chunked))
    }

    @Test
    fun rejectsTruncatedOrMalformedChunkedHttpBody() {
        assertEquals(null, ClashApiSocketClient.decodeChunkedBytesOrNull("5\r\nhello\r\n".toByteArray(Charsets.UTF_8)))
        assertEquals(null, ClashApiSocketClient.decodeChunkedBytesOrNull("5\r\nhello0\r\n\r\n".toByteArray(Charsets.UTF_8)))
    }
}
