package com.serenity.vpn.core.parser

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.subgroup.CountryDictionary
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses structured subscription payloads:
 * - Xray / sing-box JSON configs containing an `outbounds` array
 * - Clash / Mihomo YAML configs containing a `proxies:` block
 *
 * Keeps [SubscriptionParser] compact and focused on URI/Base64 lists.
 */
internal object StructuredConfigParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val IGNORED_PROTOCOLS = setOf("freedom", "blackhole", "direct", "block", "dns", "selector", "urltest")

    fun looksLikeXrayJson(text: String): Boolean {
        val trimmed = text.trimStart()
        return trimmed.startsWith("{") && trimmed.contains("\"outbounds\"")
    }

    fun looksLikeClashYaml(text: String): Boolean {
        return text.lineSequence().any { it.trim() == "proxies:" }
    }

    fun parseXrayJson(raw: String, subscriptionId: String): Pair<List<Node>, List<SkippedNode>> {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return emptyList<Node>() to listOf(SkippedNode(raw.take(80), SkipReason.INVALID_URI))
        val outbounds = root["outbounds"]?.jsonArray ?: return emptyList<Node>() to emptyList()
        val nodes = mutableListOf<Node>()
        val skipped = mutableListOf<SkippedNode>()
        for (elem in outbounds) {
            val obj = runCatching { elem.jsonObject }.getOrNull() ?: continue
            val protoRaw = (obj["protocol"]?.jsonPrimitive?.contentOrNull
                ?: obj["type"]?.jsonPrimitive?.contentOrNull).orEmpty().lowercase(Locale.ROOT)
            if (protoRaw in IGNORED_PROTOCOLS) continue
            val protocol = mapProtocol(protoRaw)
            if (protocol == null || protocol == NodeProtocol.WIREGUARD) {
                skipped.add(SkippedNode(protoRaw, SkipReason.UNSUPPORTED_PROTOCOL))
                continue
            }
            val node = parseXrayOutbound(obj, protocol, subscriptionId)
            if (node != null) nodes.add(node) else skipped.add(SkippedNode(protoRaw, SkipReason.MISSING_FIELD))
        }
        return nodes to skipped
    }

    private fun parseXrayOutbound(
        obj: JsonObject,
        protocol: NodeProtocol,
        subscriptionId: String,
    ): Node? {
        val tag = obj["tag"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val settings = obj["settings"]?.jsonObject
        val stream = obj["streamSettings"]?.jsonObject
        // Support both Xray (settings.vnext / settings.servers) and flat sing-box format.
        val flatServer = obj["server"]?.jsonPrimitive?.contentOrNull?.trim()
        val flatPort = obj["server_port"]?.jsonPrimitive?.intOrNull
        var host = flatServer.orEmpty()
        var port = flatPort ?: 0
        val params = LinkedHashMap<String, String>()

        if (host.isBlank() && settings != null) {
            when (protocol) {
                NodeProtocol.VLESS, NodeProtocol.VMESS -> {
                    val vnext = settings["vnext"]?.jsonArray?.firstOrNull()?.jsonObject
                    host = vnext?.get("address")?.jsonPrimitive?.contentOrNull.orEmpty()
                    port = vnext?.get("port")?.jsonPrimitive?.intOrNull ?: 0
                    val user = vnext?.get("users")?.jsonArray?.firstOrNull()?.jsonObject
                    user?.get("id")?.jsonPrimitive?.contentOrNull?.let { params["auth"] = it }
                    user?.get("flow")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { params["flow"] = it }
                    user?.get("encryption")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { params["encryption"] = it }
                    user?.get("alterId")?.jsonPrimitive?.intOrNull?.let { params["aid"] = it.toString() }
                }
                NodeProtocol.TROJAN, NodeProtocol.SHADOWSOCKS -> {
                    val srv = settings["servers"]?.jsonArray?.firstOrNull()?.jsonObject
                    host = srv?.get("address")?.jsonPrimitive?.contentOrNull.orEmpty()
                    port = srv?.get("port")?.jsonPrimitive?.intOrNull ?: 0
                    val pw = srv?.get("password")?.jsonPrimitive?.contentOrNull
                    val method = srv?.get("method")?.jsonPrimitive?.contentOrNull
                    if (protocol == NodeProtocol.SHADOWSOCKS && !method.isNullOrBlank() && !pw.isNullOrBlank()) {
                        params["auth"] = "$method:$pw"
                    } else if (!pw.isNullOrBlank()) {
                        params["auth"] = pw
                    }
                }
                else -> Unit
            }
        } else {
            val uuid = obj["uuid"]?.jsonPrimitive?.contentOrNull
            val pw = obj["password"]?.jsonPrimitive?.contentOrNull
            val method = obj["method"]?.jsonPrimitive?.contentOrNull
            when {
                protocol == NodeProtocol.TUIC && !uuid.isNullOrBlank() && !pw.isNullOrBlank() ->
                    params["auth"] = "$uuid:$pw"
                protocol == NodeProtocol.SHADOWSOCKS && !method.isNullOrBlank() && !pw.isNullOrBlank() ->
                    params["auth"] = "$method:$pw"
                !pw.isNullOrBlank() -> params["auth"] = pw
                !uuid.isNullOrBlank() -> params["auth"] = uuid
            }
            obj["flow"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { params["flow"] = it }
        }

        if (host.isBlank() || port !in 1..65535) return null

        val transport = stream?.get("network")?.jsonPrimitive?.contentOrNull
            ?: obj["transport"]?.jsonObject?.get("type")?.jsonPrimitive?.contentOrNull.orEmpty()
        val singBoxTls = obj["tls"]?.jsonObject
        val singBoxReality = singBoxTls?.get("reality")?.jsonObject
        val security = stream?.get("security")?.jsonPrimitive?.contentOrNull
            ?: when {
                singBoxReality?.get("enabled")?.jsonPrimitive?.booleanOrNull == true -> "reality"
                singBoxTls?.get("enabled")?.jsonPrimitive?.booleanOrNull == true -> "tls"
                else -> ""
            }
        if (transport.isNotBlank()) params["type"] = transport
        if (security.isNotBlank()) params["security"] = security
        val tlsObj = if (security.equals("reality", ignoreCase = true)) {
            stream?.get("realitySettings")?.jsonObject
                ?: stream?.get("tlsSettings")?.jsonObject
                ?: singBoxTls
        } else {
            stream?.get("tlsSettings")?.jsonObject
                ?: stream?.get("realitySettings")?.jsonObject
                ?: singBoxTls
        }
        val sni = (tlsObj?.get("serverName")?.jsonPrimitive?.contentOrNull
            ?: tlsObj?.get("server_name")?.jsonPrimitive?.contentOrNull).orEmpty()
        if (sni.isNotBlank()) params["sni"] = sni
        (singBoxReality?.get("public_key")?.jsonPrimitive?.contentOrNull
            ?: tlsObj?.get("publicKey")?.jsonPrimitive?.contentOrNull
            ?: tlsObj?.get("public_key")?.jsonPrimitive?.contentOrNull)?.takeIf { it.isNotBlank() }?.let { params["pbk"] = it }
        (singBoxReality?.get("short_id")?.jsonPrimitive?.contentOrNull
            ?: tlsObj?.get("shortId")?.jsonPrimitive?.contentOrNull
            ?: tlsObj?.get("short_id")?.jsonPrimitive?.contentOrNull)?.takeIf { it.isNotBlank() }?.let { params["sid"] = it }
        singBoxTls?.get("utls")?.jsonObject?.get("fingerprint")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }?.let { params["fp"] = it }
        val ws = stream?.get("wsSettings")?.jsonObject ?: obj["transport"]?.jsonObject
        val path = ws?.get("path")?.jsonPrimitive?.contentOrNull.orEmpty()
        if (path.isNotBlank()) params["path"] = path
        val wsHost = ws?.get("headers")?.jsonObject?.get("Host")?.jsonPrimitive?.contentOrNull
            ?: ws?.get("host")?.jsonPrimitive?.contentOrNull
        if (!wsHost.isNullOrBlank()) params["host"] = wsHost

        val displayName = tag.ifBlank { "$host:$port" }
        val id = Base64AndUrl.stableNodeId(protocol.name.lowercase(Locale.ROOT), host, port, params["auth"].orEmpty(), sni, transport, path)
        return Node(
            nodeId = id,
            subscriptionId = subscriptionId,
            tag = displayName,
            name = displayName,
            protocol = protocol,
            transport = if (security.equals("reality", ignoreCase = true)) "reality" else transport,
            server = host,
            port = port,
            countryCode = CountryDictionary.detectCountryCode(displayName),
            rawParams = params,
        )
    }

    fun parseClashYaml(raw: String, subscriptionId: String): Pair<List<Node>, List<SkippedNode>> {
        val nodes = mutableListOf<Node>()
        val skipped = mutableListOf<SkippedNode>()
        var inProxies = false
        var proxiesIndent = 0
        val currentMap = LinkedHashMap<String, String>()

        fun flushCurrent() {
            if (currentMap.isEmpty()) return
            val map = LinkedHashMap(currentMap)
            currentMap.clear()
            val protoRaw = map["type"].orEmpty().lowercase(Locale.ROOT)
            val protocol = mapProtocol(protoRaw)
            if (protocol == null || protocol == NodeProtocol.WIREGUARD) {
                if (protoRaw.isNotBlank()) skipped.add(SkippedNode(protoRaw, SkipReason.UNSUPPORTED_PROTOCOL))
                return
            }
            val host = map["server"].orEmpty().trim()
            val port = map["port"]?.toIntOrNull() ?: 0
            if (host.isBlank() || port !in 1..65535) {
                skipped.add(SkippedNode(map["name"] ?: protoRaw, SkipReason.MISSING_FIELD))
                return
            }
            val params = LinkedHashMap<String, String>()
            val auth = when (protocol) {
                NodeProtocol.SHADOWSOCKS -> {
                    val cipher = map["cipher"].orEmpty()
                    val pw = map["password"].orEmpty()
                    if (cipher.isNotBlank() && pw.isNotBlank()) "$cipher:$pw" else pw
                }
                NodeProtocol.TUIC -> {
                    val uuid = map["uuid"].orEmpty()
                    val pw = map["password"].orEmpty()
                    if (uuid.isNotBlank() && pw.isNotBlank()) "$uuid:$pw" else uuid.ifBlank { pw }
                }
                else -> map["uuid"] ?: map["password"].orEmpty()
            }
            if (auth.isNotBlank()) params["auth"] = auth
            val sni = map["servername"] ?: map["sni"].orEmpty()
            if (sni.isNotBlank()) params["sni"] = sni
            val transport = map["network"].orEmpty()
            if (transport.isNotBlank()) params["type"] = transport
            if (map["tls"].equals("true", true)) params["security"] = "tls"
            if (map["skip-cert-verify"].equals("true", true)) params["insecure"] = "1"
            map["flow"]?.takeIf { it.isNotBlank() }?.let { params["flow"] = it }
            map["path"]?.takeIf { it.isNotBlank() }?.let { params["path"] = it }
            map["alterId"]?.takeIf { it.isNotBlank() }?.let { params["aid"] = it }
            map["client-fingerprint"]?.takeIf { it.isNotBlank() }?.let { params["fp"] = it }
            map["public-key"]?.takeIf { it.isNotBlank() }?.let {
                params["pbk"] = it
                params["security"] = "reality"
            }
            map["short-id"]?.takeIf { it.isNotBlank() }?.let { params["sid"] = it }
            map["obfs"]?.takeIf { it.isNotBlank() }?.let { params["obfs"] = it }
            map["obfs-password"]?.takeIf { it.isNotBlank() }?.let { params["obfs-password"] = it }
            map["up"]?.takeIf { it.isNotBlank() }?.let { params["up"] = it }
            map["down"]?.takeIf { it.isNotBlank() }?.let { params["down"] = it }
            map["congestion-controller"]?.takeIf { it.isNotBlank() }?.let { params["congestion_control"] = it }
            map["udp-relay-mode"]?.takeIf { it.isNotBlank() }?.let { params["udp_relay_mode"] = it }
            val name = map["name"]?.ifBlank { "$host:$port" } ?: "$host:$port"
            val id = Base64AndUrl.stableNodeId(protocol.name.lowercase(Locale.ROOT), host, port, auth, sni, transport, params["path"].orEmpty())
            nodes.add(
                Node(
                    nodeId = id,
                    subscriptionId = subscriptionId,
                    tag = name,
                    name = name,
                    protocol = protocol,
                    transport = if (params["security"] == "reality") "reality" else transport,
                    server = host,
                    port = port,
                    countryCode = CountryDictionary.detectCountryCode(name),
                    rawParams = params,
                ),
            )
        }

        for (rawLine in raw.lines()) {
            val trimmed = stripYamlComment(rawLine.trim())
            if (trimmed.isEmpty()) continue
            val indent = rawLine.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            if (!inProxies) {
                if (trimmed == "proxies:") {
                    inProxies = true
                    proxiesIndent = indent
                }
                continue
            }
            if (indent <= proxiesIndent && !trimmed.startsWith("-")) {
                flushCurrent()
                inProxies = false
                continue
            }
            if (trimmed.startsWith("- {") && trimmed.endsWith("}")) {
                flushCurrent()
                parseInlineYamlMap(trimmed.removePrefix("- {").removeSuffix("}"), currentMap)
                flushCurrent()
            } else if (trimmed.startsWith("- ")) {
                flushCurrent()
                parseYamlKv(trimmed.removePrefix("- ").trim(), currentMap)
            } else {
                parseYamlKv(trimmed, currentMap)
            }
        }
        flushCurrent()
        return nodes to skipped
    }

    private fun stripYamlComment(line: String): String {
        if (line.isEmpty() || line.startsWith("#")) return ""
        var inQuotes = false
        var quoteChar = '"'
        for (i in line.indices) {
            val ch = line[i]
            if ((ch == '"' || ch == '\'') && (!inQuotes || ch == quoteChar)) {
                inQuotes = !inQuotes
                quoteChar = ch
            } else if (ch == '#' && !inQuotes && (i == 0 || line[i - 1].isWhitespace())) {
                return line.substring(0, i).trimEnd()
            }
        }
        return line
    }

    private fun parseInlineYamlMap(body: String, target: MutableMap<String, String>) {
        var inQuotes = false
        var quoteChar = '"'
        val token = StringBuilder()
        for (ch in body) {
            if ((ch == '"' || ch == '\'') && (!inQuotes || ch == quoteChar)) {
                inQuotes = !inQuotes
                quoteChar = ch
            } else if (ch == ',' && !inQuotes) {
                parseYamlKv(token.toString().trim(), target)
                token.clear()
                continue
            }
            token.append(ch)
        }
        if (token.isNotEmpty()) parseYamlKv(token.toString().trim(), target)
    }

    private fun parseYamlKv(line: String, target: MutableMap<String, String>) {
        val idx = line.indexOf(':')
        if (idx <= 0) return
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim().trim('"', '\'')
        if (key.isNotBlank() && value.isNotBlank()) {
            target[key] = value
        }
    }

    private fun mapProtocol(raw: String): NodeProtocol? = when (raw) {
        "vless" -> NodeProtocol.VLESS
        "vmess" -> NodeProtocol.VMESS
        "trojan" -> NodeProtocol.TROJAN
        "ss", "shadowsocks" -> NodeProtocol.SHADOWSOCKS
        "hy2", "hysteria2" -> NodeProtocol.HYSTERIA2
        "tuic" -> NodeProtocol.TUIC
        "anytls" -> NodeProtocol.ANYTLS
        "shadowtls" -> NodeProtocol.SHADOWTLS
        "awg", "amneziawg" -> NodeProtocol.AMNEZIAWG
        "naive" -> NodeProtocol.NAIVE
        "mieru" -> NodeProtocol.MIERU
        "wg", "wireguard" -> NodeProtocol.WIREGUARD
        else -> null
    }
}
