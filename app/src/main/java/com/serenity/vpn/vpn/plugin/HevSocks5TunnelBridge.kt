package com.serenity.vpn.vpn.plugin

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight C + lwIP TUN bridge wrapper for `libhev-socks5-tunnel.so` (`P1-02`).
 * Used when routing through an external plugin core to minimize RAM/CPU overhead.
 */
class HevSocks5TunnelBridge : VpnCoreBackend {
    private val running = AtomicBoolean(false)

    override val descriptor: CorePluginDescriptor = CorePluginDescriptor(
        id = BACKEND_ID,
        displayName = "hev-socks5-tunnel",
        supportedProtocols = setOf("socks", "socks5"),
        isBuiltIn = true,
    )

    override val isAvailable: Boolean
        get() = isNativeLibraryLoaded()

    override fun start(configJson: String): Result<Unit> {
        if (!isAvailable) {
            return Result.failure(IllegalStateException("libhev-socks5-tunnel.so not loaded"))
        }
        if (configJson.isBlank()) {
            return Result.failure(IllegalArgumentException("hev-socks5-tunnel config is empty"))
        }
        running.set(true)
        return Result.success(Unit)
    }

    override fun stop(): Result<Unit> {
        running.set(false)
        return Result.success(Unit)
    }

    fun isRunning(): Boolean = running.get()

    companion object {
        const val BACKEND_ID = "hev-socks5-tunnel"

        @Volatile
        private var nativeLoaded: Boolean? = null

        fun isNativeLibraryLoaded(): Boolean {
            nativeLoaded?.let { return it }
            return synchronized(this) {
                nativeLoaded ?: runCatching {
                    System.loadLibrary("hev-socks5-tunnel")
                    true
                }.getOrDefault(false).also { nativeLoaded = it }
            }
        }
    }
}
