package com.serenity.vpn.vpn

import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fixed-size ring buffer for lifecycle events shared safely across `:bg` and UI via [backingFile]
 * (max 256 KB). Strictly for debugging; never rendered on the Home screen.
 */
class VpnLifecycleLog(
    private val maxBytes: Int = 256 * 1024,
    private val backingFile: File? = null,
) {
    private val lock = ReentrantLock()
    private val entries = ArrayDeque<String>()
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
            totalBytes += size
            trimLocked()
            persistLineLocked(line)
            entries.toList()
        }
        _entriesFlow.value = snapshot
    }

    fun reloadFromDisk() {
        val file = backingFile ?: return
        val snapshot = lock.withLock {
            entries.clear()
            totalBytes = 0
            runCatching {
                if (file.exists()) {
                    file.readLines(Charsets.UTF_8).forEach { line ->
                        if (line.isNotBlank()) {
                            val normalized = line.trimEnd('\r')
                            entries.addLast(normalized)
                            totalBytes += normalized.toByteArray(Charsets.UTF_8).size + 1
                        }
                    }
                    trimLocked()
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
            totalBytes = 0
            runCatching { backingFile?.delete() }
        }
        _entriesFlow.value = emptyList()
    }

    private fun trimLocked() {
        while (totalBytes > maxBytes && entries.isNotEmpty()) {
            val removed = entries.removeFirst()
            totalBytes -= (removed.toByteArray(Charsets.UTF_8).size + 1)
        }
        if (totalBytes < 0) totalBytes = 0
    }

    private fun persistLineLocked(line: String) {
        val file = backingFile ?: return
        runCatching {
            file.parentFile?.mkdirs()
            if (file.exists() && file.length() > maxBytes) {
                val payload = (entries.joinToString("\n") + "\n").toByteArray(Charsets.UTF_8)
                val tmp = File(file.parentFile, "${file.name}.tmp")
                FileOutputStream(tmp).use { out ->
                    out.write(payload)
                    out.fd.sync()
                }
                if (!tmp.renameTo(file)) {
                    file.writeBytes(payload)
                    tmp.delete()
                }
            } else {
                file.appendText(line + "\n", Charsets.UTF_8)
            }
        }
    }

    companion object {
        const val DEFAULT_FILE_NAME = "vpn_lifecycle.log"
    }
}
