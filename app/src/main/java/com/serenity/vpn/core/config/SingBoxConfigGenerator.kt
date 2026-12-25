package com.serenity.vpn.core.config

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.parser.Base64AndUrl
import com.serenity.vpn.core.util.NetworkAddressUtil
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Deterministic `sing-box 1.14+` JSON generator:
 * - Full protocol outbounds (`vless`, `vmess`, `trojan`, `shadowsocks`, `hysteria2`, `tuic`)
 *   with TLS, Reality (defaulting uTLS to `firefox`), optional TLS fragmentation, WS/gRPC/HTTPUpgrade/HTTP/XHTTP transports
 * - Skips legacy `wireguard` outbounds (removed in sing-box 1.14) so one WG link never breaks
 *   the whole subscription config
 * - Userspace `gvisor` TUN stack for universal Android kernel compatibility
 * - Safe FakeIP (disabled in DIRECT mode), private/LAN/captive-portal bypass, no IP in TLS SNI
 * - `auto_detect_interface` + `default_domain_resolver: local-dns` to prevent TUN loops
 * - Zero open local SOCKS/HTTP/Clash API ports
 */
object SingBoxConfigGenerator {
    private val compactJson = Json { prettyPrint = false }

    const val URL_TEST_ENDPOINT = "https://www.gstatic.com/generate_204"
    const val DEFAULT_URL_TEST_INTERVAL = "5m"
    const val DEFAULT_URL_TEST_IDLE_TIMEOUT = "30m"
    const val DEFAULT_URL_TEST_TOLERANCE_MS = 150

    private val SUPPORTED_OUTBOUND_PROTOCOLS = setOf(
        NodeProtocol.VLESS,
        NodeProtocol.VMESS,
        NodeProtocol.TROJAN,
        NodeProtocol.SHADOWSOCKS,
        NodeProtocol.HYSTERIA2,
        NodeProtocol.TUIC,
    )
    private val TCP_OUTBOUND_PROTOCOLS = setOf(
        NodeProtocol.VLESS,
        NodeProtocol.VMESS,
        NodeProtocol.TROJAN,
        NodeProtocol.SHADOWSOCKS,
    )
    private val REALITY_SAFE_FPS = setOf("chrome", "firefox", "safari")
    private val HY2_OBFS_TYPES = setOf("salamander", "gecko")
    private val TUIC_RELAY_MODES = setOf("native", "quic")
    private val XHTTP_MODES = setOf("auto", "packet-up", "stream-up", "stream-one")

    /**
     * Deterministically maps each supported node's `nodeId` to a collision-free outbound tag.
     * Ensures nodes sharing the same display name across subscriptions are never dropped
     * and that live `selectOutbound` calls always reference the exact running config tag.
     */
    fun resolveOutboundTags(
        allNodes: List<Node>,
        activeGroupTag: String,
    ): Map<String, String> {
        val uniqueNodes = allNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val reservedTags = hashSetOf("proxy", "direct", "block", "dns", "tun-in", "remote-dns", "local-dns", "fakeip", activeGroupTag)
        val tagMap = LinkedHashMap<String, String>(uniqueNodes.size)
        val usedTags = HashSet<String>(reservedTags)
        for (node in uniqueNodes) {
            val safeTag = if (node.tag !in reservedTags && usedTags.add(node.tag)) {
                node.tag
            } else {
                var suffix = 2
                var candidate = "${node.tag}_$suffix"
                while (!usedTags.add(candidate)) {
                    suffix++
                    candidate = "${node.tag}_$suffix"
                }
                candidate
            }
            tagMap[node.nodeId] = safeTag
        }
        return tagMap
    }

    fun generate(
        settings: AppSettings,
        activeGroupTag: String,
        activeGroupNodes: List<Node>,
        allNodes: List<Node>,
        bypassPackages: List<String> = emptyList(),
        localRulesDir: String,
        preferredDefaultTag: String? = null,
        urlTestIntervalMinutes: Int = 5,
        urlTestToleranceMs: Int = DEFAULT_URL_TEST_TOLERANCE_MS,
        includeOnlyActiveGroup: Boolean = false,
        useSingBox115TlsFragment: Boolean = false,
    ): String {
        val sourceNodes = if (includeOnlyActiveGroup && activeGroupNodes.isNotEmpty()) {
            val manualMatch = preferredDefaultTag?.let { pref ->
                allNodes.firstOrNull { it.tag == pref || it.nodeId == pref }
            }
            (activeGroupNodes + listOfNotNull(manualMatch)).distinctBy { it.nodeId }
        } else {
            allNodes
        }
        val uniqueNodes = sourceNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val tagMap = resolveOutboundTags(uniqueNodes, activeGroupTag)
        val groupCandidates = activeGroupNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val nonDeadCandidates = groupCandidates.filter { it.latencyMs == null || it.latencyMs > 0 }
        val orderedGroupCandidates = (if (nonDeadCandidates.isNotEmpty()) nonDeadCandidates else groupCandidates)
            .sortedBy { node ->
                val ms = node.latencyMs
                when {
                    ms != null && ms > 0 -> ms
                    ms == null -> Int.MAX_VALUE - 1
                    else -> Int.MAX_VALUE
                }
            }
        val uniqueGroupTags = orderedGroupCandidates
            .mapNotNull { tagMap[it.nodeId] }
            .distinct()
        val safeMtu = settings.tunMtu.coerceIn(1280, 1500)
        val useFakeIp = settings.fakeIpEnabled && settings.routeMode != RouteMode.DIRECT
        val hasBlockedGeoip = localRulesDir.isNotBlank() && com.serenity.vpn.core.rules.RuleSetValidator.isValidSrsFile(File(localRulesDir, "russia-blocked-geoip.srs"))
        val hasAntizapret = localRulesDir.isNotBlank() && com.serenity.vpn.core.rules.RuleSetValidator.isValidSrsFile(File(localRulesDir, "antizapret.srs"))
        val hasRussiaDomains = localRulesDir.isNotBlank() && com.serenity.vpn.core.rules.RuleSetValidator.isValidSrsFile(File(localRulesDir, "russia-domains.srs"))
        val hasAnyRuleSet = hasBlockedGeoip || hasAntizapret || hasRussiaDomains
        val cleanBypassPackages = bypassPackages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val preferredMapped = preferredDefaultTag?.let { pref ->
            uniqueNodes.firstOrNull { it.tag == pref || it.nodeId == pref }?.let { tagMap[it.nodeId] }
        }
        val defaultTag = when {
            preferredMapped != null -> preferredMapped
            uniqueGroupTags.isNotEmpty() -> activeGroupTag
            else -> uniqueNodes.firstOrNull()?.let { tagMap[it.nodeId] } ?: "direct"
        }

        val strategy = when (settings.ipv6Mode) {
            Ipv6Mode.OFF -> "ipv4_only"
            Ipv6Mode.PREFER_IPV4 -> "prefer_ipv4"
            Ipv6Mode.AUTO -> "prefer_ipv6"
            Ipv6Mode.ON -> "ipv6_only"
        }

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
            }

            putJsonObject("experimental") {
                putJsonObject("cache_file") {
                    put("enabled", true)
                    put("path", "cache.db")
                    put("store_fakeip", useFakeIp)
                    put("store_dns", true)
                }
            }

            putJsonObject("dns") {
                put("strategy", strategy)
                put("timeout", "2s")
                put("cache_capacity", 4096)
                putJsonObject("optimistic") {
                    put("enabled", true)
                    put("timeout", "3d")
                }
                putJsonArray("servers") {
                    addJsonObject {
                        put("tag", "remote-dns")
                        put("type", "https")
                        put("server", "1.1.1.1")
                        put("server_port", 443)
                        put("path", "/dns-query")
                        put("detour", "proxy")
                    }
                    addJsonObject {
                        put("tag", "local-dns")
                        put("type", "local")
                    }
                    if (useFakeIp) {
                        addJsonObject {
                            put("tag", "fakeip")
                            put("type", "fakeip")
                            put("inet4_range", "198.18.0.0/15")
                            put("inet6_range", "2001:2::/48")
                        }
                    }
                }
                putJsonArray("rules") {
                    addJsonObject {
                        putJsonArray("domain_suffix") {
                            add(".local")
                            add(".lan")
                            add(".home.arpa")
                            add(".in-addr.arpa")
                            add(".ip6.arpa")
                            add("localhost")
                            add("connectivitycheck.gstatic.com")
                            add("captive.apple.com")
                        }
                        put("server", "local-dns")
                    }
                    if (settings.routeMode == RouteMode.RULE) {
                        if (hasRussiaDomains) {
                            addJsonObject {
                                putJsonArray("rule_set") {
                                    add("russia-domains")
                                }
                                put("server", "local-dns")
                            }
                        } else {
                            addJsonObject {
                                putJsonArray("domain_suffix") {
                                    add(".ru")
                                    add(".su")
                                    add(".xn--p1ai")
                                }
                                put("server", "local-dns")
                            }
                        }
                    }
                    if (useFakeIp) {
                        addJsonObject {
                            putJsonArray("query_type") {
                                add("A")
                                add("AAAA")
                            }
                            put("server", "fakeip")
                        }
                        addJsonObject {
                            putJsonArray("query_type") {
                                add("HTTPS")
                                add("SVCB")
                            }
                            put("action", "predefined")
                            put("rcode", "NOERROR")
                        }
                    }
                }
                put("final", if (settings.routeMode == RouteMode.DIRECT) "local-dns" else "remote-dns")
            }

            putJsonArray("inbounds") {
                addJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("mtu", safeMtu)
                    put("stack", "gvisor")
                    put("auto_route", true)
                    put("strict_route", false)
                    putJsonArray("address") {
                        add("172.19.0.1/30")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fdfe:dcba:9876::1/126")
                        }
                    }
                    putJsonArray("route_exclude_address") {
                        add("10.0.0.0/8")
                        add("192.168.0.0/16")
                        add("169.254.0.0/16")
                        add("224.0.0.0/4")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fe80::/10")
                            add("ff00::/8")
                        }
                    }
                }
            }

            putJsonArray("outbounds") {
                addJsonObject {
                    put("type", "selector")
                    put("tag", "proxy")
                    putJsonArray("outbounds") {
                        if (uniqueGroupTags.isNotEmpty()) {
                            add(activeGroupTag)
                        }
                        uniqueNodes.forEach { add(tagMap[it.nodeId] ?: it.tag) }
                        if (uniqueNodes.isEmpty()) add("direct")
                    }
                    put("default", defaultTag)
                }

                if (uniqueGroupTags.isNotEmpty()) {
                    val safeInterval = "${urlTestIntervalMinutes.coerceIn(1, 1440)}m"
                    val safeTolerance = urlTestToleranceMs.coerceIn(10, 5000)
                    addJsonObject {
                        put("type", "urltest")
                        put("tag", activeGroupTag)
                        putJsonArray("outbounds") {
                            uniqueGroupTags.forEach { add(it) }
                        }
                        put("url", URL_TEST_ENDPOINT)
                        put("interval", safeInterval)
                        put("idle_timeout", DEFAULT_URL_TEST_IDLE_TIMEOUT)
                        put("tolerance", safeTolerance)
                        put("interrupt_exist_connections", false)
                    }
                }

                uniqueNodes.forEach { node ->
                    addJsonObject {
                        writeNodeOutbound(
                            node,
                            outboundTag = tagMap[node.nodeId] ?: node.tag,
                            tlsFragment = settings.tlsFragmentEnabled,
                            useSingBox115TlsFragment = useSingBox115TlsFragment,
                        )
                    }
                }

                addJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                }
            }

            putJsonObject("route") {
                put("auto_detect_interface", true)
                put("default_domain_resolver", "local-dns")
                if (hasAnyRuleSet) {
                    putJsonArray("rule_set") {
                        if (hasBlockedGeoip) {
                            addJsonObject {
                                put("type", "local")
                                put("tag", "russia-blocked-geoip")
                                put("format", "binary")
                                put("path", "$localRulesDir/russia-blocked-geoip.srs")
                            }
                        }
                        if (hasAntizapret) {
                            addJsonObject {
                                put("type", "local")
                                put("tag", "antizapret")
                                put("format", "binary")
                                put("path", "$localRulesDir/antizapret.srs")
                            }
                        }
                        if (hasRussiaDomains) {
                            addJsonObject {
                                put("type", "local")
                                put("tag", "russia-domains")
                                put("format", "binary")
                                put("path", "$localRulesDir/russia-domains.srs")
                            }
                        }
                    }
                }

                putJsonArray("rules") {
                    addJsonObject {
                        put("action", "sniff")
                        put("timeout", "150ms")
                    }
                    addJsonObject {
                        put("protocol", "dns")
                        put("action", "hijack-dns")
                    }
                    addJsonObject {
                        put("port", 53)
                        put("action", "hijack-dns")
                    }
                    addJsonObject {
                        put("ip_is_private", true)
                        put("outbound", "direct")
                    }
                    if (cleanBypassPackages.isNotEmpty()) {
                        addJsonObject {
                            putJsonArray("package_name") {
                                cleanBypassPackages.forEach { add(it) }
                            }
                            put("outbound", "direct")
                        }
                    }
                    if (settings.antiQuicEnabled && settings.routeMode != RouteMode.DIRECT) {
                        addJsonObject {
                            put("protocol", "quic")
                            put("action", "reject")
                        }
                    }
                    if (settings.routeMode == RouteMode.RULE) {
                        if (hasBlockedGeoip || hasAntizapret) {
                            addJsonObject {
                                putJsonArray("rule_set") {
                                    if (hasBlockedGeoip) add("russia-blocked-geoip")
                                    if (hasAntizapret) add("antizapret")
                                }
                                put("outbound", "proxy")
                            }
                        }
                        if (hasRussiaDomains) {
                            addJsonObject {
                                putJsonArray("rule_set") {
                                    add("russia-domains")
                                }
                                put("outbound", "direct")
                            }
                        } else {
                            addJsonObject {
                                putJsonArray("domain_suffix") {
                                    add(".ru")
                                    add(".su")
                                    add(".xn--p1ai")
                                }
                                put("outbound", "direct")
                            }
                        }
                    }
                }

                put(
                    "final",
                    when (settings.routeMode) {
                        RouteMode.GLOBAL -> "proxy"
                        RouteMode.RULE -> "proxy"
                        RouteMode.DIRECT -> "direct"
                    },
                )
            }
        }
        return compactJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun JsonObjectBuilder.writeNodeOutbound(
        node: Node,
        outboundTag: String = node.tag,
        tlsFragment: Boolean = false,
        useSingBox115TlsFragment: Boolean = false,
    ) {
        val p = node.rawParams
        val auth = p["auth"].orEmpty()
        val sni = p["sni"].orEmpty().ifBlank {
            node.server.takeUnless { NetworkAddressUtil.isIpLiteral(it) }.orEmpty()
        }
        val security = p["security"].orEmpty().lowercase()
        val netType = p["type"].orEmpty().ifBlank { node.transport }.lowercase()

        put("type", node.protocol.name.lowercase())
        put("tag", outboundTag)
        put("server", node.server)
        put("server_port", node.port)
        put("connect_timeout", "5s")
        if (node.protocol in TCP_OUTBOUND_PROTOCOLS) {
            put("tcp_keep_alive", "60s")
            put("tcp_keep_alive_interval", "15s")
        }

        when (node.protocol) {
            NodeProtocol.VLESS -> {
                if (auth.isNotBlank()) put("uuid", auth)
                val isRawTcp = netType.isEmpty() || netType == "tcp"
                if (isRawTcp) {
                    p["flow"]?.takeIf { it.isNotBlank() }?.let { put("flow", it) }
                }
                p["encryption"]?.takeIf { it.isNotBlank() && !it.equals("none", true) }?.let {
                    put("encryption", it)
                }
                writeTlsIfNeeded(p, sni, security, forceTls = security == "tls" || security == "reality", tlsFragment = tlsFragment, useSingBox115TlsFragment = useSingBox115TlsFragment)
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.VMESS -> {
                if (auth.isNotBlank()) put("uuid", auth)
                put("security", p["scy"].orEmpty().ifBlank { "auto" })
                p["aid"]?.toIntOrNull()?.let { put("alter_id", it) }
                writeTlsIfNeeded(p, sni, security, forceTls = security == "tls", tlsFragment = tlsFragment, useSingBox115TlsFragment = useSingBox115TlsFragment)
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.TROJAN -> {
                if (auth.isNotBlank()) put("password", auth)
                writeTlsIfNeeded(p, sni, security, forceTls = true, tlsFragment = tlsFragment, useSingBox115TlsFragment = useSingBox115TlsFragment)
                writeTransportIfNeeded(p, netType)
            }
            NodeProtocol.SHADOWSOCKS -> {
                val decoded = if (auth.contains(':')) auth else {
                    Base64AndUrl.decodeFlexibleBase64(auth)?.takeIf { it.contains(':') } ?: auth
                }
                val sep = decoded.indexOf(':')
                if (sep > 0) {
                    put("method", decoded.substring(0, sep))
                    put("password", decoded.substring(sep + 1))
                } else if (decoded.isNotBlank()) {
                    put("password", decoded)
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
                val obfsType = p["obfs"].orEmpty().trim().lowercase()
                val obfsPass = p["obfs-password"].orEmpty()
                if (obfsType in HY2_OBFS_TYPES && obfsPass.isNotBlank()) {
                    putJsonObject("obfs") {
                        put("type", obfsType)
                        put("password", obfsPass)
                    }
                }
                writeTlsIfNeeded(p, sni, security, forceTls = true, tlsFragment = tlsFragment, isQuic = true)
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
                val relayMode = p["udp_relay_mode"].orEmpty().trim().lowercase()
                if (relayMode in TUIC_RELAY_MODES) {
                    put("udp_relay_mode", relayMode)
                }
                writeTlsIfNeeded(p, sni, security, forceTls = true, tlsFragment = tlsFragment, isQuic = true)
            }
            NodeProtocol.WIREGUARD -> Unit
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
        // Never silently disable TLS certificate verification when a pin (`pcs`) is present.
        val hasPin = !p["pcs"].isNullOrBlank()
        val insecure = !hasPin && (
            p["insecure"] == "1" || p["insecure"].equals("true", true) ||
                p["allowInsecure"] == "1" || p["allowInsecure"].equals("true", true)
            )
        val rawFp = p["fp"].orEmpty().trim().lowercase()
        // In sing-box-lx, Xray >= 26.9.8 REALITY requires the hybrid X25519MLKEM768 key share,
        // which is only emitted on chrome, firefox, and safari uTLS fingerprints (not edge/qq).
        // uTLS fingerprints apply to TCP-TLS only; QUIC (Hysteria2/TUIC) ignores/rejects them.
        val fp = when {
            isQuic -> ""
            security == "reality" -> if (rawFp in REALITY_SAFE_FPS) rawFp else "firefox"
            else -> rawFp.ifBlank { "firefox" }
        }
        val alpnList = p["alpn"].orEmpty().split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val pbk = p["pbk"].orEmpty().trim()
        val sid = sanitizeRealityShortId(p["sid"].orEmpty())

        putJsonObject("tls") {
            put("enabled", true)
            if (sni.isNotBlank()) put("server_name", sni)
            if (insecure) put("insecure", true)
            if (alpnList.isNotEmpty()) {
                putJsonArray("alpn") { alpnList.forEach { add(it) } }
            }
            // sing-box 1.15+ replaces boolean fragment/record_fragment with string modes (segment/disorder/record).
            // Keep 1.14 boolean format as default until libbox.aar is upgraded to 1.15+.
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

    /**
     * Validates REALITY `short_id`: must be hex up to 16 chars (8 bytes).
     * sing-box-lx rejects longer short_ids as a configuration error.
     */
    private fun sanitizeRealityShortId(raw: String): String {
        val clean = raw.trim().lowercase()
        if (clean.isEmpty() || clean.length > 16) return ""
        return if (clean.all { it in '0'..'9' || it in 'a'..'f' }) clean else ""
    }

    /**
     * Converts Hysteria2 URI `mport` (`20000-40000,443`) to sing-box `server_ports` (`["20000:40000","443"]`).
     */
    private fun parseHysteria2ServerPorts(mport: String): List<String> {
        if (mport.isBlank()) return emptyList()
        return mport.split(',').mapNotNull { token ->
            val part = token.trim()
            if (part.isEmpty()) return@mapNotNull null
            val range = part.split('-')
            when (range.size) {
                1 -> range[0].toIntOrNull()?.takeIf { it in 1..65535 }?.toString()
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
        val path = p["path"].orEmpty()
        val host = p["host"].orEmpty()
        val serviceName = p["serviceName"].orEmpty()
        when (netType) {
            "xhttp", "splithttp" -> putJsonObject("transport") {
                put("type", "xhttp")
                val mode = p["mode"].orEmpty().trim().lowercase()
                if (mode in XHTTP_MODES) {
                    put("mode", mode)
                } else {
                    put("mode", "auto")
                }
                if (host.isNotBlank()) put("host", host)
                put("path", path.ifBlank { "/" })
                put("x_padding_bytes", p["x_padding_bytes"]?.takeIf { it.isNotBlank() } ?: "100-1000")
                val noGrpc = p["no_grpc_header"] == "true" || p["no_grpc_header"] == "1"
                if (noGrpc) put("no_grpc_header", true)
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
            "tcp", "" -> {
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
