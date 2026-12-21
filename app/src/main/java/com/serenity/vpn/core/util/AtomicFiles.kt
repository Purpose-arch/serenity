package com.serenity.vpn.core.util

import java.io.File
import java.io.FileOutputStream

/**
 * Shared atomic UTF-8 file writer (`tmp` -> `fsync` -> optional backup -> `renameTo`).
 * Throws on failure when callers need to surface persistence errors rather than silently dropping writes.
 */
object AtomicFiles {
    fun writeTextOrThrow(
        content: String,
        target: File,
        tmp: File = File(target.parentFile, "${target.name}.tmp"),
        backup: File? = null,
    ) {
        target.parentFile?.mkdirs()
        try {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                out.fd.sync()
            }
            if (backup != null && target.exists() && target.length() >= 2L) {
                runCatching { target.copyTo(backup, overwrite = true) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            runCatching { tmp.delete() }
            throw t
        }
    }

    fun writeTextSafe(
        content: String,
        target: File,
        tmp: File = File(target.parentFile, "${target.name}.tmp"),
        backup: File? = null,
    ): Boolean = runCatching {
        writeTextOrThrow(content, target, tmp, backup)
        true
    }.getOrDefault(false)
}
