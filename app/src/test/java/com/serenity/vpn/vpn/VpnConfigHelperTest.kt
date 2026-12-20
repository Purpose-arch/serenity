package com.serenity.vpn.vpn

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VpnConfigHelperTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun isValidConfigFile_handlesMissingEmptyNonJsonAndValidJson() {
        val missing = File(tempFolder.root, "missing.json")
        assertFalse(VpnConfigHelper.isValidConfigFile(missing))

        val tiny = tempFolder.newFile("tiny.json").apply { writeText("{}") }
        assertFalse(VpnConfigHelper.isValidConfigFile(tiny))

        val nonJson = tempFolder.newFile("bad.json").apply { writeText("not json at all, just text") }
        assertFalse(VpnConfigHelper.isValidConfigFile(nonJson))

        val valid = tempFolder.newFile("ok.json").apply {
            writeText("""  {"log":{"level":"info"},"outbounds":[]}""")
        }
        assertTrue(VpnConfigHelper.isValidConfigFile(valid))
    }
}
