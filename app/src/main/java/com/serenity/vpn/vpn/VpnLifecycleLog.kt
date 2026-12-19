package com.serenity.vpn.vpn

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Fixed-size ring buffer for `:bg` lifecycle events (max 256 KB in memory).
 * Strictly for debugging; never rendered on the Home screen.
 */
class VpnLifecycleLog(
    private val maxBytes: Int = 256 * 1024,
) {
    private val lock = ReentrantLock()
    private val entries = ArrayDeque<String>()
    private var totalBytes = 0
    private val _entriesFlow = MutableStateFlow<List<String>>(emptyList())
    val entriesFlow: StateFlow<List<String>> = _entriesFlow.asStateFlow()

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
            while (totalBytes > maxBytes && entries.isNotEmpty()) {
                val removed = entries.removeFirst()
                totalBytes -= (removed.toByteArray(Charsets.UTF_8).size + 1)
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
        }
        _entriesFlow.value = emptyList()
    }
}
