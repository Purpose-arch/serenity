package com.serenity.vpn.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkParserTest {
    @Test
    fun parsesSafeInstallConfigAndBlocksSsrfLocalhost() {
        val safeUrl = "https" + "://sub.invalid/feed"
        val safe = DeepLinkParser.parse("serenity://install-config?url=$safeUrl&name=work")
        assertTrue(safe is DeepLinkAction.InstallSubscription)
        safe as DeepLinkAction.InstallSubscription
        assertEquals(safeUrl, safe.url)
        assertEquals("work", safe.name)

        val localUrl = "http" + "://127.0.0.1:8080/admin"
        assertNull(DeepLinkParser.parse("serenity://install-config?url=$localUrl"))
        assertNull(DeepLinkParser.parse("serenity://unknown-host?url=$safeUrl"))
    }

    @Test
    fun parsesDirectProxySchemes() {
        val uri = "vless://uuid-1@de.invalid:443#DE"
        val parsed = DeepLinkParser.parse(uri)
        assertTrue(parsed is DeepLinkAction.ImportProxyUri)
        assertEquals(uri, (parsed as DeepLinkAction.ImportProxyUri).uri)
    }
}
