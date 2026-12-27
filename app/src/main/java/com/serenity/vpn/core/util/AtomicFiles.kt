package com.serenity.vpn.core.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Shared atomic UTF-8 file writer (unique `tmp` -> `fsync` -> optional backup -> `renameTo`).
 * Throws on failure when callers need to surface persistence errors rather than silently dropping writes.
 */
object AtomicFiles {
    fun writeTextOrThrow(
        content: String,
        target: File,
        tmp: File? = null,
        backup: File? = null,
    ) {
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
            error("failed to create directory: ${parent.absolutePath}")
        }
        val tmpFile = tmp ?: File.createTempFile("${target.name}.", ".tmp", parent)
        try {
            FileOutputStream(tmpFile).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (backup != null && target.exists() && target.length() >= 2L) {
                runCatching { target.copyTo(backup, overwrite = true) }
            }
            if (!tmpFile.renameTo(target)) {
                FileInputStream(tmpFile).use { input ->
                    FileOutputStream(target).use { out ->
                        input.copyTo(out)
                        out.flush()
                        out.fd.sync()
                    }
                }
                tmpFile.delete()
            }
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            throw t
        }
    }

    fun writeTextSafe(
        content: String,
        target: File,
        tmp: File? = null,
        backup: File? = null,
    ): Boolean = runCatching {
        writeTextOrThrow(content, target, tmp, backup)
        true
    }.getOrDefault(false)
}
