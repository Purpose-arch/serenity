package com.serenity.vpn.vpn

import com.serenity.vpn.core.util.AtomicFiles
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fixed-size ring buffer for lifecycle events shared safely across `:bg` and UI via [backingFile]
 * (max 256 KB). Uses both an in-process [ReentrantLock] and a cross-process `FileChannel` lock
 * on a sidecar `.lock` file so concurrent appends/rotations from `:bg` and UI never interleave or race.
 */
class VpnLifecycleLog(
    private val maxBytes: Int = 256 * 1024,
    private val backingFile: File? = null,
) {
    private val lock = ReentrantLock()
    private val lockFile: File? = backingFile?.let { File(it.parentFile, "${it.name}.lock") }
    private val entries = ArrayDeque<String>()
    private val entrySizes = ArrayDeque<Int>()
    private var totalBytes = 0
    private val _entriesFlow = MutableStateFlow<List<String>>(emptyList())
    val entriesFlow: StateFlow<List<String>> = _entriesFlow.asStateFlow()

    init {
        if (backingFile != null) {
            reloadFromDisk()
        }
    }

    fun record(event: String, detail: String = "") {
        val line = if (detail.isBlank()) {
            "${System.currentTimeMillis()} | $event"
        } else {
            "${System.currentTimeMillis()} | $event | $detail"
        }
        val size = line.toByteArray(Charsets.UTF_8).size + 1
        val snapshot = lock.withLock {
            entries.addLast(line)
            entrySizes.addLast(size)
            totalBytes += size
            trimLocked()
            withCrossProcessLock {
                persistLineLocked(line)
            }
            entries.toList()
        }
        _entriesFlow.value = snapshot
    }

    fun reloadFromDisk() {
        val file = backingFile ?: return
        val snapshot = lock.withLock {
            entries.clear()
            entrySizes.clear()
            totalBytes = 0
            withCrossProcessLock {
                runCatching {
                    if (file.exists()) {
                        file.useLines(Charsets.UTF_8) { lines ->
                            lines.forEach { rawLine ->
                                if (rawLine.isNotBlank()) {
                                    val normalized = rawLine.trimEnd('\r')
                                    val size = normalized.toByteArray(Charsets.UTF_8).size + 1
                                    entries.addLast(normalized)
                                    entrySizes.addLast(size)
                                    totalBytes += size
                                    trimLocked()
                                }
                            }
                        }
                    }
                }
            }
            entries.toList()
        }
        _entriesFlow.value = snapshot
    }

    fun snapshot(): List<String> = lock.withLock { entries.toList() }

    fun clear() {
        lock.withLock {
            entries.clear()
            entrySizes.clear()
            totalBytes = 0
            withCrossProcessLock {
                runCatching { backingFile?.delete() }
            }
        }
        _entriesFlow.value = emptyList()
    }

    private inline fun withCrossProcessLock(block: () -> Unit) {
        val lf = lockFile
        if (lf == null) {
            block()
            return
        }
        val fileLock = try {
            lf.parentFile?.mkdirs()
            val raf = RandomAccessFile(lf, "rw")
            try {
                raf to raf.channel.lock()
            } catch (t: Throwable) {
                runCatching { raf.close() }
                throw t
            }
        } catch (_: Throwable) {
            null
        }
        if (fileLock == null) {
            // Fall back cleanly if filesystem rejects flock (rare OEM/test sandbox cases).
            block()
            return
        }
        val (raf, fileLockHandle) = fileLock
        try {
            block()
        } finally {
            runCatching { fileLockHandle.release() }
            runCatching { raf.close() }
        }
    }

    private fun trimLocked() {
        while (totalBytes > maxBytes && entries.isNotEmpty()) {
            entries.removeFirst()
            val removedSize = entrySizes.removeFirst()
            totalBytes -= removedSize
        }
        if (totalBytes < 0) totalBytes = 0
    }

    private fun persistLineLocked(line: String) {
        val file = backingFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > maxBytes) {
                val payload = buildString(totalBytes.coerceAtLeast(128)) {
                    for (entry in entries) {
                        append(entry).append('\n')
                    }
                }
                AtomicFiles.writeTextOrThrow(payload, file)
            } else {
                file.appendText(line + "\n", Charsets.UTF_8)
            }
        }
    }

    companion object {
        const val DEFAULT_FILE_NAME = "vpn_lifecycle.log"
    }
}
