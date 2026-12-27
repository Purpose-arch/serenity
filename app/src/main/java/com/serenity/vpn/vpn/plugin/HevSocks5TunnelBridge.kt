package com.serenity.vpn.vpn.plugin

import com.serenity.vpn.core.util.AtomicFiles
import hev.htproxy.TProxyService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class HevTunnelStats(
    val txPackets: Long,
    val txBytes: Long,
    val rxPackets: Long,
    val rxBytes: Long,
)

/**
 * Lightweight C + lwIP TUN bridge wrapper for `libhev-socks5-tunnel.so` (`P1-02`).
 * Used when routing through an external plugin core to minimize RAM/CPU overhead.
 */
class HevSocks5TunnelBridge : VpnCoreBackend {
    private val stateLock = Any()
    private val running = AtomicBoolean(false)

    override val descriptor: CorePluginDescriptor = CorePluginDescriptor(
        id = BACKEND_ID,
        displayName = "hev-socks5-tunnel",
        supportedProtocols = setOf("socks", "socks5"),
        isBuiltIn = true,
        nativeLibName = "libhev-socks5-tunnel.so",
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
        return Result.failure(
            IllegalStateException("hev-socks5-tunnel requires a TUN file descriptor; use startWithFd()"),
        )
    }

    /** Writes `hev-socks5-tunnel.yaml` atomically into [filesDir] and starts the native tunnel with [tunFd]. */
    fun startForVpn(
        filesDir: File,
        tunFd: Int,
        socks5Port: Int,
        mtu: Int = 1400,
        ipv6Address: String? = null,
    ): Result<Unit> = runCatching {
        if (!filesDir.isDirectory && !filesDir.mkdirs()) {
            error("failed to create config directory: ${filesDir.absolutePath}")
        }
        val cfgFile = File(filesDir, "hev-socks5-tunnel.yaml")
        val yaml = buildYamlConfig(
            socks5Port = socks5Port,
            mtu = mtu,
            ipv6Address = ipv6Address,
        )
        AtomicFiles.writeTextOrThrow(yaml, cfgFile)
        startWithFd(cfgFile.absolutePath, tunFd).getOrThrow()
    }

    /** Starts `libhev-socks5-tunnel.so` using a YAML config file path and an open TUN [fd]. */
    fun startWithFd(configPath: String, fd: Int): Result<Unit> = synchronized(stateLock) {
        if (!isAvailable) {
            return@synchronized Result.failure(IllegalStateException("libhev-socks5-tunnel.so not loaded"))
        }
        if (fd < 0) {
            return@synchronized Result.failure(IllegalArgumentException("invalid tun fd: $fd"))
        }
        val file = File(configPath)
        if (!file.isFile) {
            return@synchronized Result.failure(
                IllegalArgumentException("hev-socks5-tunnel config file missing: $configPath"),
            )
        }
        runCatching {
            if (running.get() || TProxyService.TProxyIsRunning()) {
                TProxyService.TProxyStopService()
                running.set(false)
            }
            val started = TProxyService.TProxyStartService(file.absolutePath, fd)
            if (!started) {
                error("TProxyStartService returned false")
            }
            running.set(true)
        }
    }

    override fun stop(): Result<Unit> = synchronized(stateLock) {
        if (!isAvailable) {
            running.set(false)
            return@synchronized Result.success(Unit)
        }
        runCatching {
            TProxyService.TProxyStopService()
        }.also {
            running.set(false)
        }
    }

    fun getStats(): HevTunnelStats? {
        if (!isAvailable || !running.get()) return null
        return runCatching {
            val raw = TProxyService.TProxyGetStats()
            if (raw.size >= 4) {
                HevTunnelStats(
                    txPackets = raw[0],
                    txBytes = raw[1],
                    rxPackets = raw[2],
                    rxBytes = raw[3],
                )
            } else {
                null
            }
        }.getOrNull()
    }

    fun isRunning(): Boolean {
        if (!isAvailable) return running.get()
        return runCatching { TProxyService.TProxyIsRunning() }.getOrDefault(running.get())
    }

    companion object {
        const val BACKEND_ID = "hev-socks5-tunnel"
        const val DEFAULT_SOCKS5_PORT = 10808
        private const val MIN_TASK_STACK_SIZE = 16384
        private const val MAX_TASK_STACK_SIZE = 524288

        private fun isSafeYamlScalar(value: String): Boolean =
            value.isNotBlank() && value.none { it == '\n' || it == '\r' || it == '\'' || it == '"' }

        /**
         * Builds the YAML configuration file expected by `libhev-socks5-tunnel.so`
         * (`TProxyStartService(configPath, fd)`).
         */
        fun buildYamlConfig(
            socks5Port: Int,
            socks5Address: String = "127.0.0.1",
            mtu: Int = 1400,
            ipv4Address: String = "198.18.0.1",
            ipv6Address: String? = null,
            logLevel: String = "warn",
            taskStackSize: Int = 81920,
        ): String {
            require(socks5Port in 1..65535) { "invalid socks5 port: $socks5Port" }
            require(isSafeYamlScalar(socks5Address)) { "invalid socks5 address" }
            require(isSafeYamlScalar(ipv4Address)) { "invalid ipv4 address" }
            require(isSafeYamlScalar(logLevel)) { "invalid log level" }
            require(ipv6Address == null || isSafeYamlScalar(ipv6Address)) { "invalid ipv6 address" }
            val safeMtu = mtu.coerceIn(1280, 9000)
            val safeStackSize = taskStackSize.coerceIn(MIN_TASK_STACK_SIZE, MAX_TASK_STACK_SIZE)
            return buildString {
                appendLine("tunnel:")
                appendLine("  mtu: $safeMtu")
                appendLine("  ipv4: $ipv4Address")
                if (!ipv6Address.isNullOrBlank()) {
                    appendLine("  ipv6: '$ipv6Address'")
                }
                appendLine("socks5:")
                appendLine("  port: $socks5Port")
                appendLine("  address: $socks5Address")
                appendLine("  udp: 'udp'")
                appendLine("misc:")
                appendLine("  task-stack-size: $safeStackSize")
                appendLine("  log-level: $logLevel")
            }
        }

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
