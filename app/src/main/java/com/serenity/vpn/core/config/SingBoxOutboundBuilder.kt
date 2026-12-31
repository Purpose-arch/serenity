package com.serenity.vpn.core.config

import java.util.Locale

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.parser.Base64AndUrl
import com.serenity.vpn.core.util.NetworkAddressUtil
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Builds individual `sing-box` outbound objects, TLS/REALITY/ECH/pinning blocks, and transports.
 */
internal object SingBoxOutboundBuilder {
    val SUPPORTED_OUTBOUND_PROTOCOLS = setOf(
        NodeProtocol.VLESS,
        NodeProtocol.VMESS,
        NodeProtocol.TROJAN,
        NodeProtocol.SHADOWSOCKS,
        NodeProtocol.HYSTERIA2,
        NodeProtocol.TUIC,
        NodeProtocol.ANYTLS,
        NodeProtocol.SHADOWTLS,
        NodeProtocol.NAIVE,
    )
    private val TCP_OUTBOUND_PROTOCOLS = setOf(
        NodeProtocol.VLESS,
        NodeProtocol.VMESS,
        NodeProtocol.TROJAN,
        NodeProtocol.SHADOWSOCKS,
        NodeProtocol.ANYTLS,
        NodeProtocol.SHADOWTLS,
    )
    private val REALITY_SAFE_FPS = setOf("chrome", "firefox", "safari")
    private val HY2_OBFS_TYPES = setOf("salamander", "gecko")
    private val TUIC_RELAY_MODES = setOf("native", "quic")
    private val XHTTP_MODES = setOf("auto", "packet-up", "stream-up", "stream-one")
    private val jsonParser = Json { ignoreUnknownKeys = true }

    private fun normalizeTransportPath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    fun JsonObjectBuilder.writeNodeOutbound(
        node: Node,
        outboundTag: String = node.tag,
        tlsFragment: Boolean = false,
        useSingBox115TlsFragment: Boolean = false,
        detourTag: String? = null,
    ) {
        val p = node.rawParams
        val auth = p["auth"].orEmpty()
        val sni = p["sni"].orEmpty().ifBlank {
            node.server.takeUnless { NetworkAddressUtil.isIpLiteral(it) }.orEmpty()
        }
        val security = p["security"].orEmpty().lowercase(Locale.ROOT)
        val netType = p["type"].orEmpty().ifBlank { node.transport }.lowercase(Locale.ROOT)

        put("type", node.protocol.name.lowercase(Locale.ROOT))
        put("tag", outboundTag)
        put("server", node.server)
        put("server_port", node.port)
        put("connect_timeout", "5s")
        if (!detourTag.isNullOrBlank() && detourTag != outboundTag) {
            put("detour", detourTag)
        }
        if (node.protocol in TCP_OUTBOUND_PROTOCOLS) {
            put("tcp_keep_alive", "60s")
            put("tcp_keep_alive_interval", "15s")
        }

        when (node.protocol) {
            NodeProtocol.VLESS -> {
                if (auth.isNotBlank()) put("uuid", auth)
                val isRawTcp = netType.isEmpty() || netType == "tcp" || netType == "raw"
                if (isRawTcp) {
                    p["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                }
                p["encryption"]?.takeIf { it.isNotBlank() && !it.equals("none", true) }?.let {
                    put("encryption", it)
                }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = security == "tls" || security == "reality",
                    tlsFragment = tlsFragment,
                    useSingBox115TlsFragment = useSingBox115TlsFragment,
                )
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.VMESS -> {
                if (auth.isNotBlank()) put("uuid", auth)
                put("security", p["scy"].orEmpty().ifBlank { "auto" })
                p["aid"]?.toIntOrNull()?.let { put("alter_id", it.coerceAtLeast(0)) }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = security == "tls",
                    tlsFragment = tlsFragment,
                    useSingBox115TlsFragment = useSingBox115TlsFragment,
                )
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.TROJAN -> {
                if (auth.isNotBlank()) put("password", auth)
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = tlsFragment,
                    useSingBox115TlsFragment = useSingBox115TlsFragment,
                )
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.ANYTLS -> {
                if (auth.isNotBlank()) put("password", auth)
                p["idle_session_check_interval"]?.takeIf { it.isNotBlank() }?.let {
                    put("idle_session_check_interval", it)
                }
                p["idle_session_timeout"]?.takeIf { it.isNotBlank() }?.let {
                    put("idle_session_timeout", it)
                }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = tlsFragment,
                    useSingBox115TlsFragment = useSingBox115TlsFragment,
                )
            }
            NodeProtocol.SHADOWTLS -> {
                val version = p["version"]?.toIntOrNull()?.takeIf { it in 1..3 } ?: 3
                put("version", version)
                if (auth.isNotBlank()) put("password", auth)
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = tlsFragment,
                    useSingBox115TlsFragment = useSingBox115TlsFragment,
                )
            }
            NodeProtocol.SHADOWSOCKS -> {
                val decoded = if (auth.contains(':')) {
                    auth
                } else {
                    Base64AndUrl.decodeFlexibleBase64(auth)?.takeIf { it.contains(':') } ?: auth
                }
                val sep = decoded.indexOf(':')
                if (sep > 0) {
                    put("method", decoded.substring(0, sep))
                    put("password", decoded.substring(sep + 1))
                } else if (decoded.isNotBlank()) {
                    p["method"]?.takeIf { it.isNotBlank() }?.let { method ->
                        put("method", method)
                        put("password", decoded)
                    }
                }
                val pluginRaw = p["plugin"].orEmpty().trim()
                if (pluginRaw.isNotEmpty()) {
                    val semiIdx = pluginRaw.indexOf(';')
                    val pluginName = if (semiIdx >= 0) pluginRaw.substring(0, semiIdx).trim() else pluginRaw
                    val pluginOpts = if (semiIdx >= 0) pluginRaw.substring(semiIdx + 1).trim() else p["plugin-opts"].orEmpty().trim()
                    if (pluginName.isNotEmpty()) {
                        put("plugin", pluginName)
                        if (pluginOpts.isNotEmpty()) put("plugin_opts", pluginOpts)
                    }
                }
            }
            NodeProtocol.HYSTERIA2 -> {
                if (auth.isNotBlank()) put("password", auth)
                val serverPorts = parseHysteria2ServerPorts(p["mport"].orEmpty())
                if (serverPorts.isNotEmpty()) {
                    putJsonArray("server_ports") { serverPorts.forEach { add(it) } }
                }
                parseMbps(p["up"]).takeIf { it != null && it > 0 }?.let { put("up_mbps", it) }
                parseMbps(p["down"]).takeIf { it != null && it > 0 }?.let { put("down_mbps", it) }
                val obfsType = p["obfs"].orEmpty().trim().lowercase(Locale.ROOT)
                val obfsPass = p["obfs-password"].orEmpty()
                if (obfsType in HY2_OBFS_TYPES && obfsPass.isNotBlank()) {
                    putJsonObject("obfs") {
                        put("type", obfsType)
                        put("password", obfsPass)
                    }
                }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = tlsFragment,
                    isQuic = true,
                )
            }
            NodeProtocol.TUIC -> {
                val sep = auth.indexOf(':')
                if (sep > 0) {
                    put("uuid", auth.substring(0, sep))
                    put("password", auth.substring(sep + 1))
                } else if (auth.isNotBlank()) {
                    put("uuid", auth)
                }
                p["congestion_control"]?.takeIf { it.isNotBlank() }?.let {
                    put("congestion_control", it)
                }
                val relayMode = p["udp_relay_mode"].orEmpty().trim().lowercase(Locale.ROOT)
                if (relayMode in TUIC_RELAY_MODES) {
                    put("udp_relay_mode", relayMode)
                }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = tlsFragment,
                    isQuic = true,
                )
            }
            NodeProtocol.NAIVE -> {
                val sep = auth.indexOf(':')
                if (sep > 0) {
                    put("username", auth.substring(0, sep))
                    put("password", auth.substring(sep + 1))
                } else {
                    p["username"]?.takeIf { it.isNotBlank() }?.let { put("username", it) }
                    p["password"]?.takeIf { it.isNotBlank() }?.let { put("password", it) }
                }
                if (p["quic"] == "true" || p["quic"] == "1" || p["naive_proto"].equals("quic", ignoreCase = true)) {
                    put("quic", true)
                }
                p["quic_congestion_control"]?.takeIf { it.isNotBlank() }?.let {
                    put("quic_congestion_control", it)
                }
                writeTlsIfNeeded(
                    p = p,
                    sni = sni,
                    security = security,
                    forceTls = true,
                    tlsFragment = false,
                    isQuic = true,
                )
            }
            NodeProtocol.WIREGUARD,
            NodeProtocol.AMNEZIAWG,
            NodeProtocol.MIERU,
            -> Unit
        }
    }

    private fun JsonObjectBuilder.writeTlsIfNeeded(
        p: Map<String, String>,
        sni: String,
        security: String,
        forceTls: Boolean,
        tlsFragment: Boolean = false,
        isQuic: Boolean = false,
        useSingBox115TlsFragment: Boolean = false,
    ) {
        if (!forceTls && security != "tls" && security != "reality") return
        val pinRaw = p["pcs"]?.takeIf { it.isNotBlank() }
            ?: p["pinnedPeerCertSha256"]?.takeIf { it.isNotBlank() }
        val rawPins = pinRaw.orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val pinList = rawPins.mapNotNull(::normalizeCertPinToBase64)
        // Never silently disable TLS certificate verification when a pin (`pcs`) was supplied.
        val hasPin = pinList.isNotEmpty()
        val hadPinParam = rawPins.isNotEmpty()
        val insecure = !hadPinParam && (
            p["insecure"] == "1" || p["insecure"].equals("true", true) ||
                p["allowInsecure"] == "1" || p["allowInsecure"].equals("true", true)
            )
        val rawFp = p["fp"].orEmpty().trim().lowercase(Locale.ROOT)
        val fp = when {
            isQuic -> ""
            security == "reality" -> if (rawFp in REALITY_SAFE_FPS) rawFp else "firefox"
            else -> rawFp.ifBlank { "firefox" }
        }
        val alpnList = p["alpn"].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val pbk = p["pbk"].orEmpty().trim()
        val sid = sanitizeRealityShortId(p["sid"].orEmpty())
        val echConfig = p["ech"].orEmpty().trim()

        putJsonObject("tls") {
            put("enabled", true)
            if (sni.isNotBlank()) put("server_name", sni)
            if (insecure) put("insecure", true)
            if (hasPin) {
                val field = if (useSingBox115TlsFragment) {
                    "certificate_sha256"
                } else {
                    "certificate_public_key_sha256"
                }
                putJsonArray(field) { pinList.forEach { add(it) } }
            }
            if (alpnList.isNotEmpty()) {
                putJsonArray("alpn") { alpnList.forEach { add(it) } }
            }
            if (echConfig.isNotBlank()) {
                putJsonObject("ech") {
                    put("enabled", true)
                    putJsonArray("config") { add(echConfig) }
                }
            }
            if (tlsFragment && !isQuic) {
                if (useSingBox115TlsFragment) {
                    put("fragment", "disorder")
                    put("fragment_fallback_delay", "500ms")
                } else {
                    put("fragment", true)
                    put("fragment_fallback_delay", "500ms")
                    if (security == "reality") {
                        put("record_fragment", true)
                    }
                }
            }
            if (fp.isNotBlank()) {
                putJsonObject("utls") {
                    put("enabled", true)
                    put("fingerprint", fp)
                }
            }
            if (security == "reality" && pbk.isNotBlank()) {
                putJsonObject("reality") {
                    put("enabled", true)
                    put("public_key", pbk)
                    if (sid.isNotBlank()) put("short_id", sid)
                }
            }
        }
    }

    private fun sanitizeRealityShortId(raw: String): String {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty() || clean.length > 16) return ""
        return if (clean.all { it in '0'..'9' || it in 'a'..'f' }) clean else ""
    }

    /**
     * Converts a 32-byte SHA-256 pin from hex (with or without colons) or Base64/Base64URL
     * into standard Base64 as required by `sing-box` `tls.certificate_public_key_sha256`.
     * Returns `null` for malformed pins so one bad URI cannot break config decoding.
     */
    internal fun normalizeCertPinToBase64(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        val hexCandidate = clean.replace(":", "").replace("-", "").replace(" ", "")
        if (hexCandidate.length == 64 && hexCandidate.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            val bytes = ByteArray(32) { i ->
                hexCandidate.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return java.util.Base64.getEncoder().encodeToString(bytes)
        }
        val decoded = runCatching { java.util.Base64.getDecoder().decode(clean) }.getOrNull()
            ?: runCatching { java.util.Base64.getUrlDecoder().decode(clean) }.getOrNull()
            ?: return null
        if (decoded.size != 32) return null
        return java.util.Base64.getEncoder().encodeToString(decoded)
    }

    private fun parseHysteria2ServerPorts(mport: String): List<String> {
        if (mport.isBlank()) return emptyList()
        return mport.split(',').mapNotNull { token ->
            val part = token.trim()
            if (part.isEmpty()) return@mapNotNull null
            val range = part.split('-')
            when (range.size) {
                1 -> range[0].toIntOrNull()?.takeIf { it in 1..65535 }?.let { "$it:$it" }
                2 -> {
                    val start = range[0].toIntOrNull()?.takeIf { it in 1..65535 }
                    val end = range[1].toIntOrNull()?.takeIf { it in 1..65535 }
                    if (start != null && end != null && start <= end) "$start:$end" else null
                }
                else -> null
            }
        }
    }

    private fun parseMbps(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.trim().takeWhile { it.isDigit() }
        return digits.toIntOrNull()
    }

    private fun JsonObjectBuilder.writeTransportIfNeeded(
        p: Map<String, String>,
        netType: String,
    ) {
        val path = normalizeTransportPath(p["path"].orEmpty())
        val host = p["host"].orEmpty()
        val serviceName = p["serviceName"].orEmpty().ifBlank { p["path"].orEmpty().trimStart('/') }
        when (netType) {
            "xhttp", "splithttp" -> putJsonObject("transport") {
                put("type", "xhttp")
                val mode = p["mode"].orEmpty().trim().lowercase(Locale.ROOT)
                put("mode", if (mode in XHTTP_MODES) mode else "auto")
                if (host.isNotBlank()) put("host", host)
                put("path", path.ifBlank { "/" })
                put("x_padding_bytes", p["x_padding_bytes"]?.takeIf { it.isNotBlank() } ?: "100-1000")
                val noGrpc = p["no_grpc_header"] == "true" || p["no_grpc_header"] == "1"
                if (noGrpc) put("no_grpc_header", true)
                p["xmux"]?.takeIf { it.isNotBlank() }?.let { rawXmux ->
                    runCatching { jsonParser.parseToJsonElement(rawXmux).jsonObject }
                        .getOrNull()
                        ?.let { put("xmux", it) }
                }
            }
            "ws" -> putJsonObject("transport") {
                put("type", "ws")
                if (path.isNotBlank()) put("path", path)
                if (host.isNotBlank()) {
                    putJsonObject("headers") { put("Host", host) }
                }
            }
            "grpc" -> putJsonObject("transport") {
                put("type", "grpc")
                if (serviceName.isNotBlank()) put("service_name", serviceName)
            }
            "httpupgrade" -> putJsonObject("transport") {
                put("type", "httpupgrade")
                if (path.isNotBlank()) put("path", path)
                if (host.isNotBlank()) put("host", host)
            }
            "http", "h2" -> putJsonObject("transport") {
                put("type", "http")
                if (path.isNotBlank()) put("path", path)
                if (host.isNotBlank()) {
                    putJsonArray("host") { add(host) }
                }
            }
            "tcp", "raw", "" -> {
                if (p["headerType"].equals("http", ignoreCase = true)) {
                    putJsonObject("transport") {
                        put("type", "http")
                        if (path.isNotBlank()) put("path", path)
                        if (host.isNotBlank()) {
                            putJsonArray("host") { add(host) }
                        }
                    }
                }
            }
        }
    }
}
