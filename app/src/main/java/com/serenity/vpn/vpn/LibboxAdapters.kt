package com.serenity.vpn.vpn

import android.util.Log
import io.nekohasekai.libbox.CommandClientHandler
import io.nekohasekai.libbox.ConnectionEvents
import io.nekohasekai.libbox.DnsQuery
import io.nekohasekai.libbox.Libbox
import io.nekohasekai.libbox.LogIterator
import io.nekohasekai.libbox.NetworkInterface
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.OutboundGroupItemIterator
import io.nekohasekai.libbox.OutboundGroupIterator
import io.nekohasekai.libbox.StatusMessage
import io.nekohasekai.libbox.StringIterator
import org.json.JSONObject

private val ANSI_ESCAPE_REGEX = Regex("\u001B\\[[0-9;]*[a-zA-Z]")

internal fun stripLibboxAnsi(raw: String): String =
    if (raw.contains('\u001B')) ANSI_ESCAPE_REGEX.replace(raw, "") else raw

/**
 * Shared standalone `CommandClient` helper so outbound selection always flushes stale
 * connections/DNS and disconnects the client reliably.
 */
internal object LibboxCommandHelper {
    fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> = runCatching {
        val client = Libbox.newStandaloneCommandClient()
        try {
            client.selectOutbound(groupTag, outboundTag)
            runCatching { client.closeConnections() }
            runCatching { client.clearDNSCache() }
        } finally {
            runCatching { client.disconnect() }
        }
    }

    /** Switches a selector without tearing down connections or DNS cache (used on tunnel start). */
    fun selectOutboundSilent(groupTag: String, outboundTag: String): Result<Unit> = runCatching {
        val client = Libbox.newStandaloneCommandClient()
        try {
            client.selectOutbound(groupTag, outboundTag)
        } finally {
            runCatching { client.disconnect() }
        }
    }
}

/**
 * Availability-only bridge for the UI process so [com.serenity.vpn.ui.state.SerenityStateHolder]
 * knows `libbox.aar` is bundled without starting a [io.nekohasekai.libbox.CommandServer] outside `:bg`.
 */
class LibboxAvailabilityBridge : VpnCoreBridge {
    override val isAvailable: Boolean = true
    override val managesTun: Boolean = true

    override fun checkConfig(configJson: String): Result<Unit> = runCatching {
        Libbox.checkConfig(configJson)
    }

    override fun start(configJson: String, tunFd: Int): Result<Unit> =
        Result.failure(IllegalStateException("LibboxVpnCoreBridge must run inside SereneVpnService"))

    override fun selectOutbound(groupTag: String, outboundTag: String): Result<Unit> =
        LibboxCommandHelper.selectOutbound(groupTag, outboundTag)

    override fun stop() = Unit

    override fun freeOsMemory() = Unit
}

internal fun logSanitizedOutboundSummary(logTag: String, configJson: String) {
    runCatching {
        val root = JSONObject(configJson)
        val outbounds = root.optJSONArray("outbounds") ?: return
        val seen = LinkedHashMap<String, Pair<Int, String>>()
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.optJSONObject(i) ?: continue
            val type = ob.optString("type")
            if (type in setOf("selector", "urltest", "direct", "block", "dns")) continue
            val tls = ob.optJSONObject("tls")
            val tr = ob.optJSONObject("transport")
            val trType = tr?.optString("type").orEmpty().ifBlank { "none" }
            val trMode = tr?.optString("mode").orEmpty()
            val trPath = if (tr?.optString("path").orEmpty().isNotBlank()) "path" else "nopath"
            val trHost = if (tr?.optString("host").orEmpty().isNotBlank() || tr?.optJSONObject("headers")?.has("Host") == true) "host" else "nohost"
            val hasSni = if (tls?.optString("server_name").orEmpty().isNotBlank()) "sni" else "nosni"
            val alpn = tls?.optJSONArray("alpn")?.let { arr ->
                (0 until arr.length()).joinToString(",") { arr.optString(it) }
            }.orEmpty()
            val fp = tls?.optJSONObject("utls")?.optString("fingerprint").orEmpty()
            val reality = if (tls?.optJSONObject("reality")?.optBoolean("enabled") == true) "reality" else "tls"
            val flow = ob.optString("flow")
            val hasEnc = ob.optString("encryption").isNotBlank()
            val insecure = tls?.optBoolean("insecure") == true
            val sig = "type=$type tr=$trType($trMode,$trPath,$trHost) sec=${if (tls != null) "$reality/$hasSni/insec=$insecure/alpn=$alpn/fp=$fp" else "plain"} flow=$flow enc=$hasEnc port=${ob.optInt("server_port")}"
            val prev = seen[sig]
            if (prev == null) {
                seen[sig] = 1 to ob.optString("tag")
            } else {
                seen[sig] = (prev.first + 1) to prev.second
            }
        }
        for ((sig, info) in seen) {
            Log.i(logTag, "CFG_SHAPE x${info.first} $sig sample=${info.second}")
        }
    }
}

internal fun createLibboxLogClientHandler(
    logTag: String,
    onOutboundStatusUpdated: (selectedTag: String?, delaysByTag: Map<String, Int>) -> Unit,
): CommandClientHandler = object : CommandClientHandler {
    override fun clearLogs() = Unit
    override fun connected() {
        Log.i(logTag, "log stream connected")
    }
    override fun disconnected(message: String) {
        val clean = stripLibboxAnsi(message)
        if (clean.isNotBlank()) Log.i(logTag, "log stream disconnected: $clean")
    }
    override fun initializeClashMode(modeList: StringIterator, currentMode: String) = Unit
    override fun setDefaultLogLevel(level: Int) = Unit
    override fun updateClashMode(newMode: String) = Unit
    override fun writeConnectionEvents(events: ConnectionEvents) = Unit
    override fun writeDNSQuery(query: DnsQuery) = Unit
    override fun writeGroups(groups: OutboundGroupIterator) {
        runCatching {
            var proxySelected: String? = null
            val urltestSelectedByTag = LinkedHashMap<String, String>()
            val delays = LinkedHashMap<String, Int>()
            while (groups.hasNext()) {
                val group = groups.next()
                val groupTag = group.tag.orEmpty()
                val sel = group.selected.orEmpty()
                if (groupTag == "proxy" && sel.isNotBlank()) {
                    proxySelected = sel
                } else if (group.type == "urltest" && groupTag.isNotBlank() && sel.isNotBlank()) {
                    urltestSelectedByTag[groupTag] = sel
                }
                val items = group.items
                while (items != null && items.hasNext()) {
                    val item = items.next()
                    val tag = item.tag.orEmpty()
                    val delay = item.urlTestDelay
                    if (tag.isNotBlank() && delay > 0) {
                        delays[tag] = delay
                    }
                }
            }
            // In AUTO_URLTEST mode, proxy.selected holds the urltest group tag (e.g. "auto_all"),
            // so dereference it to the actual member node tag before broadcasting to the UI.
            val selectedTag = when {
                proxySelected != null && proxySelected in urltestSelectedByTag ->
                    urltestSelectedByTag[proxySelected]
                proxySelected != null -> proxySelected
                else -> urltestSelectedByTag.values.firstOrNull()
            }
            if (selectedTag != null || delays.isNotEmpty()) {
                onOutboundStatusUpdated(selectedTag, delays)
            }
        }
    }
    override fun writeLogs(messageList: LogIterator) {
        while (messageList.hasNext()) {
            val entry = messageList.next()
            val msg = stripLibboxAnsi(entry.message)
            if (msg.isNotBlank()) {
                if (entry.level <= 2) Log.e(logTag, msg) else Log.i(logTag, msg)
            }
        }
    }
    override fun writeOutbounds(outbounds: OutboundGroupItemIterator) = Unit
    override fun writeStatus(message: StatusMessage) = Unit
}

internal class ListStringIterator(items: List<String>) : StringIterator {
    private val iterator = items.iterator()
    private val size = items.size
    override fun hasNext(): Boolean = iterator.hasNext()
    override fun len(): Int = size
    override fun next(): String = iterator.next()
}

internal class ListNetworkInterfaceIterator(items: List<NetworkInterface>) : NetworkInterfaceIterator {
    private val iterator = items.iterator()
    override fun hasNext(): Boolean = iterator.hasNext()
    override fun next(): NetworkInterface = iterator.next()
}
