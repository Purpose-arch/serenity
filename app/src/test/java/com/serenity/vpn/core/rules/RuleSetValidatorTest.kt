package com.serenity.vpn.core.rules

import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleSetValidatorTest {
    @Test
    fun rejectsHtmlBlockPageAndShortFile() {
        val html = "<html><body>Blocked by ISP</body></html>".repeat(50).toByteArray()
        assertFalse(RuleSetValidator.isValidSrsBytes(html))
        assertFalse(RuleSetValidator.isValidSrsBytes(byteArrayOf('S'.code.toByte(), 'R'.code.toByte(), 'S'.code.toByte())))
    }

    @Test
    fun acceptsValidSrsBinaryAndAtomicallyReplaces() {
        val payload = ByteArray(2048).also {
            it[0] = 'S'.code.toByte()
            it[1] = 'R'.code.toByte()
            it[2] = 'S'.code.toByte()
        }
        assertTrue(RuleSetValidator.isValidSrsBytes(payload))

        val dir = createTempDirectory("serenity_srs_test").toFile()
        try {
            val tmp = File(dir, "test.srs.tmp").apply { writeBytes(payload) }
            val dst = File(dir, "test.srs")
            assertTrue(RuleSetValidator.atomicReplace(tmp, dst))
            assertTrue(dst.exists())
            assertFalse(tmp.exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
