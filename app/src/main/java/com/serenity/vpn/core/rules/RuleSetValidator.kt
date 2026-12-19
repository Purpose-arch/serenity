package com.serenity.vpn.core.rules

import java.io.File

/**
 * Validates downloaded `.srs` binary rule sets before atomic replacement.
 * Rejects HTML block pages, oversized payloads, and truncated downloads.
 */
object RuleSetValidator {
    const val MIN_VALID_BYTES = 1024L
    const val MAX_VALID_BYTES = 32L * 1024L * 1024L
    private val SRS_MAGIC = byteArrayOf('S'.code.toByte(), 'R'.code.toByte(), 'S'.code.toByte())

    fun isValidSrsBytes(bytes: ByteArray): Boolean {
        val len = bytes.size.toLong()
        if (len < MIN_VALID_BYTES || len > MAX_VALID_BYTES) return false
        return bytes[0] == SRS_MAGIC[0] && bytes[1] == SRS_MAGIC[1] && bytes[2] == SRS_MAGIC[2]
    }

    fun isValidSrsFile(file: File): Boolean {
        if (!file.exists()) return false
        val len = file.length()
        if (len < MIN_VALID_BYTES || len > MAX_VALID_BYTES) return false
        return runCatching {
            val header = ByteArray(3)
            val read = file.inputStream().use { it.read(header) }
            read == 3 && header.contentEquals(SRS_MAGIC)
        }.getOrDefault(false)
    }

    fun atomicReplace(tempFile: File, targetFile: File): Boolean {
        if (!isValidSrsFile(tempFile)) {
            runCatching { tempFile.delete() }
            return false
        }
        targetFile.parentFile?.mkdirs()
        val backup = File(targetFile.parentFile, "${targetFile.name}.bak")
        return runCatching {
            if (tempFile.renameTo(targetFile)) {
                true
            } else {
                val hasBackup = targetFile.exists() && isValidSrsFile(targetFile) &&
                    runCatching { targetFile.copyTo(backup, overwrite = true); true }.getOrDefault(false)
                val replaced = runCatching {
                    tempFile.copyTo(targetFile, overwrite = true)
                    isValidSrsFile(targetFile)
                }.getOrDefault(false)
                if (!replaced && hasBackup) {
                    runCatching { backup.copyTo(targetFile, overwrite = true) }
                }
                runCatching { tempFile.delete() }
                runCatching { backup.delete() }
                replaced
            }
        }.getOrElse {
            runCatching { tempFile.delete() }
            runCatching { backup.delete() }
            false
        }
    }

    val BUNDLED_RULE_SETS = listOf(
        "russia-blocked-geoip.srs",
        "antizapret.srs",
        "russia-domains.srs",
    )
}
