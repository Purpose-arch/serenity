package com.serenity.vpn.vpn.privileged

import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.BufferedReader
import java.io.InputStreamReader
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
                val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
                proc.waitFor() == 0 && out.contains("uid=0")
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
                val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText().trim() }
                val exitCode = proc.waitFor()
                if (exitCode != 0) {
                    error(out.ifBlank { "su exited with code $exitCode" })
                }
            } finally {
                proc.destroy()
            }
        }
    }
}
