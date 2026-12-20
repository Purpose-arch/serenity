package com.serenity.vpn.data

import java.io.File
import java.net.URL
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RuleSetUpdaterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultRuleSources_allUseHttps() {
        assertTrue(RuleSetUpdater.DEFAULT_RULE_SOURCES.isNotEmpty())
        for ((name, urls) in RuleSetUpdater.DEFAULT_RULE_SOURCES) {
            assertTrue("Expected .srs suffix for $name", name.endsWith(".srs"))
            assertTrue("Expected at least one URL for $name", urls.isNotEmpty())
            for (url in urls) {
                val parsed = URL(url)
                assertEquals("Only HTTPS allowed for $url", "https", parsed.protocol.lowercase())
                assertTrue("Expected non-empty host for $url", parsed.host.isNotBlank())
            }
        }
    }

    @Test
    fun hasAllValidRules_returnsFalseWhenMissingOrCorrupt() {
        val dir = tempFolder.newFolder("files")
        assertFalse(RuleSetUpdater.hasAllValidRules(dir))

        val rulesDir = RuleSetUpdater.rulesDir(dir).apply { mkdirs() }
        val target = File(rulesDir, "antizapret.srs")
        target.writeBytes(byteArrayOf(0x00, 0x01, 0x02))
        assertFalse(RuleSetUpdater.hasAllValidRules(dir))
    }

    @Test
    fun ensureUpdated_rejectsNonHttpsSource() = runBlocking {
        val dir = tempFolder.newFolder("http_reject")
        val nonHttpsSource = "http" + "://invalid.local/bad.srs"
        val updated = RuleSetUpdater.ensureUpdated(
            filesDir = dir,
            force = true,
            sources = listOf("bad.srs" to listOf(nonHttpsSource)),
        )
        assertEquals(0, updated)
        assertFalse(File(RuleSetUpdater.rulesDir(dir), "bad.srs").exists())
    }
}
