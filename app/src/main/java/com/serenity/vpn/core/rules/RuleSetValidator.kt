package com.serenity.vpn.core.rules

import java.io.File

/**
 * Validates downloaded `.srs` binary rule sets before atomic replacement.
 * Rejects HTML block pages / truncated downloads returned by ISP filters.
 */
object RuleSetValidator {
    const val MIN_VALID_BYTES = 1024L
    private val SRS_MAGIC = byteArrayOf('S'.code.toByte(), 'R'.code.toByte(), 'S'.code.toByte())

    fun isValidSrsBytes(bytes: ByteArray): Boolean {
        if (bytes.size < MIN_VALID_BYTES) return false
        return bytes[0] == SRS_MAGIC[0] && bytes[1] == SRS_MAGIC[1] && bytes[2] == SRS_MAGIC[2]
    }

    fun atomicReplace(tempFile: File, targetFile: File): Boolean {
        if (!tempFile.exists() || tempFile.length() < MIN_VALID_BYTES) {
            tempFile.delete()
            return false
        }
        val header = ByteArray(3)
        val read = tempFile.inputStream().use { it.read(header) }
        if (read != 3 || !header.contentEquals(SRS_MAGIC)) {
            tempFile.delete()
            return false
        }
        targetFile.parentFile?.mkdirs()
        return tempFile.renameTo(targetFile)
    }

    val BUNDLED_RULE_SETS = listOf(
        "russia-blocked-geoip.srs",
        "antizapret.srs",
        "russia-domains.srs",
    )
}
