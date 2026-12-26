package com.serenity.vpn.vpn.privileged

import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Optional Root (`su`) transparent proxy (`tproxy`) and Wi-Fi Hotspot forwarding controller (`P4-02`).
 * All generated `iptables` chains are isolated under `SERENITY_TPROXY` so cleanup is guaranteed safe.
 */
object RootTproxyController {
    const val CHAIN_NAME = "SERENITY_TPROXY"
    const val DEFAULT_TPROXY_PORT = 12345
    const val DEFAULT_FWMARK = 0x100
    private const val COMMAND_TIMEOUT_SECONDS = 15L
    private const val MAX_OUTPUT_BYTES = 64 * 1024

    private val RESERVED_CIDRS = listOf(
        "0.0.0.0/8",
        "10.0.0.0/8",
        "100.64.0.0/10",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "224.0.0.0/4",
        "240.0.0.0/4",
    )

    fun buildSetupCommands(
        tproxyPort: Int = DEFAULT_TPROXY_PORT,
        fwMark: Int = DEFAULT_FWMARK,
        includeHotspot: Boolean = false,
    ): List<String> {
        val safePort = tproxyPort.coerceIn(1024, 65535)
        val hexMark = "0x${fwMark.toString(16)}"
        val cmds = mutableListOf<String>()
        cmds += "ip rule del fwmark $hexMark table 100 2>/dev/null || true"
        cmds += "ip rule add fwmark $hexMark table 100"
        cmds += "ip route replace local 0.0.0.0/0 dev lo table 100"
        cmds += "iptables -t mangle -N $CHAIN_NAME 2>/dev/null || iptables -t mangle -F $CHAIN_NAME"
        for (cidr in RESERVED_CIDRS) {
            cmds += "iptables -t mangle -A $CHAIN_NAME -d $cidr -j RETURN"
        }
        cmds += "iptables -t mangle -A $CHAIN_NAME -p tcp -j TPROXY --on-port $safePort --tproxy-mark $hexMark/$hexMark"
        cmds += "iptables -t mangle -A $CHAIN_NAME -p udp -j TPROXY --on-port $safePort --tproxy-mark $hexMark/$hexMark"
        cmds += "iptables -t mangle -C PREROUTING -j $CHAIN_NAME 2>/dev/null || iptables -t mangle -A PREROUTING -j $CHAIN_NAME"
        if (includeHotspot) {
            cmds += "iptables -t mangle -C PREROUTING -i ap+ -j $CHAIN_NAME 2>/dev/null || iptables -t mangle -A PREROUTING -i ap+ -j $CHAIN_NAME"
            cmds += "iptables -t mangle -C PREROUTING -i wlan+ -j $CHAIN_NAME 2>/dev/null || iptables -t mangle -A PREROUTING -i wlan+ -j $CHAIN_NAME"
        }
        return cmds
    }

    fun buildTeardownCommands(fwMark: Int = DEFAULT_FWMARK): List<String> {
        val hexMark = "0x${fwMark.toString(16)}"
        return listOf(
            "iptables -t mangle -D PREROUTING -i wlan+ -j $CHAIN_NAME 2>/dev/null || true",
            "iptables -t mangle -D PREROUTING -i ap+ -j $CHAIN_NAME 2>/dev/null || true",
            "iptables -t mangle -D PREROUTING -j $CHAIN_NAME 2>/dev/null || true",
            "iptables -t mangle -F $CHAIN_NAME 2>/dev/null || true",
            "iptables -t mangle -X $CHAIN_NAME 2>/dev/null || true",
            "ip route del local 0.0.0.0/0 dev lo table 100 2>/dev/null || true",
            "ip rule del fwmark $hexMark table 100 2>/dev/null || true",
        )
    }

    suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            val proc = ProcessBuilder("su", "-c", "id")
                .redirectErrorStream(true)
                .start()
            try {
                val outRef = AtomicReference("")
                val reader = Thread {
                    runCatching { outRef.set(readBounded(proc.inputStream)) }
                }.apply {
                    isDaemon = true
                    start()
                }
                val finished = proc.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    return@runCatchingNonCancelable false
                }
                reader.join(2_000L)
                proc.exitValue() == 0 && outRef.get().contains("uid=0")
            } finally {
                proc.destroy()
            }
        }.getOrDefault(false)
    }

    suspend fun applyCommands(commands: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            val script = "set -e\n" + commands.joinToString("\n")
            val proc = ProcessBuilder("su", "-c", script)
                .redirectErrorStream(true)
                .start()
            try {
                val outRef = AtomicReference("")
                val reader = Thread {
                    runCatching { outRef.set(readBounded(proc.inputStream).trim()) }
                }.apply {
                    isDaemon = true
                    start()
                }
                val finished = proc.waitFor(COMMAND_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!finished) {
                    proc.destroyForcibly()
                    error("su command timed out after ${COMMAND_TIMEOUT_SECONDS}s")
                }
                reader.join(2_000L)
                val exitCode = proc.exitValue()
                if (exitCode != 0) {
                    val out = outRef.get().trim()
                    error(out.ifBlank { "su exited with code $exitCode" })
                }
            } finally {
                proc.destroy()
            }
        }
    }

    private fun readBounded(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        stream.use { s ->
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                val remaining = MAX_OUTPUT_BYTES - total
                if (remaining <= 0) break
                val toWrite = minOf(n, remaining)
                out.write(buf, 0, toWrite)
                total += toWrite
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
