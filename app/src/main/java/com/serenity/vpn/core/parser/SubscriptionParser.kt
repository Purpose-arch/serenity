package com.serenity.vpn.core.parser

import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.NodeProtocol
import com.serenity.vpn.core.subgroup.CountryDictionary
import java.net.URI
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

enum class SkipReason {
    UNSUPPORTED_PROTOCOL,
    MISSING_FIELD,
    INVALID_PORT,
    INVALID_URI,
}

data class SkippedNode(
    val raw: String,
    val reason: SkipReason,
)

data class SubscriptionMetadata(
    val title: String? = null,
    val usedBytes: Long? = null,
    val totalBytes: Long? = null,
    val expireTimestampSec: Long? = null,
    val updateIntervalHours: Int? = null,
    val requestsHwid: Boolean = false,
    val hasProviderRouting: Boolean = false,
    val updateAlways: Boolean = false,
)

data class ParsedSubscription(
    val nodes: List<Node>,
    val skipped: List<SkippedNode>,
    val metadata: SubscriptionMetadata,
)

/**
 * Universal subscription parser: handles raw/base64 URI lists, comments, userinfo, and HWID flags.
 * Broken nodes are quarantined into [ParsedSubscription.skipped] instead of aborting import.
 */
object SubscriptionParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val INVISIBLE_CHARS_REGEX = Regex("[\u200B\u200C\u200D\uFEFF\u00A0]")
    private val KNOWN_HWID_HEADERS = setOf(
        "hwid",
        "x-hwid",
        "x-device-hwid",
        "x-hwid-required",
        "hwid-required",
    )

    private fun stripInvisible(raw: String): String {
        for (i in raw.indices) {
            val ch = raw[i]
            if (ch == '\u200B' || ch == '\u200C' || ch == '\u200D' || ch == '\uFEFF' || ch == '\u00A0') {
                return INVISIBLE_CHARS_REGEX.replace(raw, "")
            }
        }
        return raw
    }

    fun parse(
        rawBody: String,
        subscriptionId: String,
        headers: Map<String, String> = emptyMap(),
    ): ParsedSubscription {
        val cleaned = stripInvisible(rawBody).trim()
        val wasBase64 = !looksLikeUriList(cleaned)
        val decodedBody = if (wasBase64) {
            Base64AndUrl.decodeFlexibleBase64(cleaned)?.let(::stripInvisible) ?: cleaned
        } else {
            cleaned
        }

        val headerMap = headers.entries.associate { (k, v) -> k.lowercase(Locale.ROOT) to v.trim() }
        var meta = extractHeaderMetadata(headerMap)

        if (StructuredConfigParser.looksLikeXrayJson(decodedBody)) {
            val (jsonNodes, jsonSkipped) = StructuredConfigParser.parseXrayJson(decodedBody, subscriptionId)
            return ParsedSubscription(
                nodes = deduplicateTags(jsonNodes.distinctBy { it.nodeId }),
                skipped = jsonSkipped,
                metadata = meta,
            )
        }
        if (StructuredConfigParser.looksLikeClashYaml(decodedBody)) {
            val (yamlNodes, yamlSkipped) = StructuredConfigParser.parseClashYaml(decodedBody, subscriptionId)
            return ParsedSubscription(
                nodes = deduplicateTags(yamlNodes.distinctBy { it.nodeId }),
                skipped = yamlSkipped,
                metadata = meta,
            )
        }

        val rawNodes = mutableListOf<Node>()
        val skipped = mutableListOf<SkippedNode>()

        for (rawLine in decodedBody.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith('#')) {
                meta = mergeCommentMetadata(meta, line.removePrefix("#").trim())
                continue
            }
            when (val res = parseUriLine(line, subscriptionId)) {
                is ParseLineResult.Ok -> rawNodes.add(res.node)
                is ParseLineResult.Skip -> skipped.add(SkippedNode(line, res.reason))
            }
        }

        return ParsedSubscription(
            nodes = deduplicateTags(rawNodes.distinctBy { it.nodeId }),
            skipped = skipped,
            metadata = meta,
        )
    }

    private fun looksLikeUriList(text: String): Boolean {
        return text.startsWith("#") || text.contains("://")
    }

    private fun extractHeaderMetadata(headers: Map<String, String>): SubscriptionMetadata {
        val (used, total, expire) = parseUserInfo(headers["subscription-userinfo"])
        val requestsHwid = headers.keys.any { it in KNOWN_HWID_HEADERS } ||
            headers["profile-web-page-url"]?.contains("hwid", ignoreCase = true) == true
        return SubscriptionMetadata(
            title = headers["profile-title"]?.let { decodeMaybeBase64(it) },
            usedBytes = used,
            totalBytes = total,
            expireTimestampSec = expire,
            updateIntervalHours = headers["profile-update-interval"]?.toIntOrNull(),
            requestsHwid = requestsHwid,
            hasProviderRouting = !headers["routing"].isNullOrBlank(),
            updateAlways = headers["update-always"].equals("true", ignoreCase = true),
        )
    }

    private fun mergeCommentMetadata(base: SubscriptionMetadata, comment: String): SubscriptionMetadata {
        val idx = comment.indexOf(':')
        if (idx <= 0) return base
        val key = comment.substring(0, idx).trim().lowercase(Locale.ROOT)
        val value = comment.substring(idx + 1).trim()
        return when (key) {
            "subscription-userinfo" -> {
                val (used, total, expire) = parseUserInfo(value)
                base.copy(
                    usedBytes = used ?: base.usedBytes,
                    totalBytes = total ?: base.totalBytes,
                    expireTimestampSec = expire ?: base.expireTimestampSec,
                )
            }
            "profile-title" -> base.copy(title = base.title ?: decodeMaybeBase64(value))
            "profile-update-interval" -> base.copy(updateIntervalHours = value.toIntOrNull() ?: base.updateIntervalHours)
            "routing" -> base.copy(hasProviderRouting = true)
            "update-always" -> base.copy(updateAlways = value.equals("true", ignoreCase = true))
            in KNOWN_HWID_HEADERS -> base.copy(requestsHwid = true)
            else -> base
        }
    }

    private fun decodeMaybeBase64(value: String): String {
        if (!value.startsWith("base64:")) return value
        return Base64AndUrl.decodeFlexibleBase64(value.removePrefix("base64:")) ?: value
    }

    private fun parseUserInfo(raw: String?): Triple<Long?, Long?, Long?> {
        if (raw.isNullOrBlank()) return Triple(null, null, null)
        var upload = 0L
        var download = 0L
        var hasTraffic = false
        var total: Long? = null
        var expire: Long? = null
        for (part in raw.split(';')) {
            val kv = part.trim().split('=', limit = 2)
            if (kv.size != 2) continue
            val k = kv[0].trim().lowercase(Locale.ROOT)
            val v = kv[1].trim().toLongOrNull() ?: continue
            when (k) {
                "upload" -> { upload = v.coerceAtLeast(0L); hasTraffic = true }
                "download" -> { download = v.coerceAtLeast(0L); hasTraffic = true }
                "total" -> total = v.coerceAtLeast(0L)
                "expire" -> expire = v.coerceAtLeast(0L)
            }
        }
        return Triple(if (hasTraffic) upload + download else null, total, expire)
    }

    private sealed interface ParseLineResult {
        data class Ok(val node: Node) : ParseLineResult
        data class Skip(val reason: SkipReason) : ParseLineResult
    }

    private fun parseUriLine(line: String, subscriptionId: String): ParseLineResult {
        val scheme = line.substringBefore("://", "").lowercase(Locale.ROOT)
        return when (scheme) {
            "vless" -> parseGenericUri(line, subscriptionId, NodeProtocol.VLESS)
            "trojan" -> parseGenericUri(line, subscriptionId, NodeProtocol.TROJAN)
            "hysteria2", "hy2" -> parseGenericUri(line, subscriptionId, NodeProtocol.HYSTERIA2)
            "tuic" -> parseGenericUri(line, subscriptionId, NodeProtocol.TUIC)
            "ss" -> parseGenericUri(line, subscriptionId, NodeProtocol.SHADOWSOCKS)
            "anytls" -> parseGenericUri(line, subscriptionId, NodeProtocol.ANYTLS)
            "shadowtls" -> parseGenericUri(line, subscriptionId, NodeProtocol.SHADOWTLS)
            "awg", "amneziawg" -> parseGenericUri(line, subscriptionId, NodeProtocol.AMNEZIAWG)
            "naive", "naive+https", "naive+quic" -> parseGenericUri(line, subscriptionId, NodeProtocol.NAIVE)
            "mieru" -> parseGenericUri(line, subscriptionId, NodeProtocol.MIERU)
            // WireGuard outbounds were removed in sing-box 1.14+; quarantine instead of counting as active.
            "wg", "wireguard" -> ParseLineResult.Skip(SkipReason.UNSUPPORTED_PROTOCOL)
            "vmess" -> parseVmess(line, subscriptionId)
            else -> ParseLineResult.Skip(SkipReason.UNSUPPORTED_PROTOCOL)
        }
    }

    private fun parseGenericUri(
        line: String,
        subscriptionId: String,
        protocol: NodeProtocol,
    ): ParseLineResult {
        val rawScheme = line.substringBefore("://", "").lowercase(Locale.ROOT)
        val expandedLine = when {
            protocol == NodeProtocol.SHADOWSOCKS -> expandLegacyShadowsocks(line)
            rawScheme.startsWith("naive+") -> line.replaceFirst(rawScheme, "naive", ignoreCase = true)
            else -> line
        }
        val sanitized = sanitizeUri(expandedLine)
        val uri = runCatching { URI(sanitized) }.getOrNull()
            ?: return ParseLineResult.Skip(SkipReason.INVALID_URI)
        val host = uri.host?.trim('[', ']')?.takeIf { it.isNotBlank() }
            ?: return ParseLineResult.Skip(SkipReason.MISSING_FIELD)
        val port = uri.port
        if (port !in 1..65535) return ParseLineResult.Skip(SkipReason.INVALID_PORT)
        val params = Base64AndUrl.parseQueryParams(uri.rawQuery)
        val rawAuth = uri.rawUserInfo.orEmpty()
        val normalizedAuth = if (protocol == NodeProtocol.SHADOWSOCKS) {
            rawAuth.split(':', limit = 2).joinToString(":") { Base64AndUrl.decodeFragment(it) }
        } else {
            Base64AndUrl.decodeFragment(rawAuth)
        }
        val sni = params["sni"].orEmpty()
            .ifBlank { params["peer"].orEmpty() }
            .ifBlank { params["servername"].orEmpty() }
        val transport = params["security"]?.takeIf { it == "reality" } ?: params["type"].orEmpty()
        val path = params["path"].orEmpty()
        val rawName = Base64AndUrl.decodeFragment(uri.rawFragment).ifBlank { "$host:$port" }
        val id = Base64AndUrl.stableNodeId(protocol.name.lowercase(Locale.ROOT), host, port, normalizedAuth, sni, transport, path)
        val storedParams = LinkedHashMap<String, String>().apply {
            putAll(params)
            if (sni.isNotBlank() && params["sni"].isNullOrBlank()) put("sni", sni)
            if (normalizedAuth.isNotBlank()) put("auth", normalizedAuth)
            if (rawScheme == "naive+quic") put("naive_proto", "quic")
            else if (rawScheme == "naive+https") put("naive_proto", "https")
            val pin = params["pcs"]?.takeIf { it.isNotBlank() }
                ?: params["pinnedPeerCertSha256"]?.takeIf { it.isNotBlank() }
            if (!pin.isNullOrBlank()) put("pcs", pin)
        }
        return ParseLineResult.Ok(
            Node(
                nodeId = id,
                subscriptionId = subscriptionId,
                tag = rawName,
                name = rawName,
                protocol = protocol,
                transport = transport,
                server = host,
                port = port,
                countryCode = CountryDictionary.detectCountryCode(rawName),
                rawParams = storedParams,
            ),
        )
    }

    /**
     * Expands legacy Shadowsocks `ss://BASE64(method:password@host:port)#remark`
     * into SIP002 form so [URI] can parse host/port/userinfo consistently.
     */
    private fun expandLegacyShadowsocks(line: String): String {
        val afterScheme = line.substringAfter("://", line)
        val fragmentIdx = afterScheme.indexOf('#')
        val mainPart = if (fragmentIdx >= 0) afterScheme.substring(0, fragmentIdx) else afterScheme
        val fragment = if (fragmentIdx >= 0) afterScheme.substring(fragmentIdx) else ""
        if (mainPart.contains('@')) return line
        val decoded = Base64AndUrl.decodeFlexibleBase64(mainPart) ?: return line
        val atIdx = decoded.lastIndexOf('@')
        if (atIdx <= 0) return line
        val rawUserInfo = Base64AndUrl.decodeFragment(decoded.substring(0, atIdx))
        val encodedUserInfo = rawUserInfo.split(':', limit = 2).joinToString(":") { part ->
            java.net.URLEncoder.encode(part, "UTF-8").replace("+", "%20")
        }
        val hostPort = decoded.substring(atIdx + 1)
        return "ss://$encodedUserInfo@$hostPort$fragment"
    }

    /**
     * Percent-encodes raw spaces and RFC 3986 illegal fragment characters so `java.net.URI`
     * does not reject real-world proxy links with human-readable node remarks.
     */
    private fun sanitizeUri(raw: String): String {
        val hashIdx = raw.indexOf('#')
        if (hashIdx < 0) return raw.replace(" ", "%20")
        val prefix = raw.substring(0, hashIdx).replace(" ", "%20")
        val fragment = encodeIllegalFragmentChars(raw.substring(hashIdx + 1))
        return "$prefix#$fragment"
    }

    private fun encodeIllegalFragmentChars(fragment: String): String {
        val out = StringBuilder(fragment.length)
        for (ch in fragment) {
            when (ch) {
                ' ' -> out.append("%20")
                '[' -> out.append("%5B")
                ']' -> out.append("%5D")
                '{' -> out.append("%7B")
                '}' -> out.append("%7D")
                '|' -> out.append("%7C")
                '\\' -> out.append("%5C")
                '^' -> out.append("%5E")
                '"' -> out.append("%22")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }

    private fun parseVmess(line: String, subscriptionId: String): ParseLineResult {
        val payload = Base64AndUrl.decodeFlexibleBase64(line.substringAfter("://", line))
            ?: return ParseLineResult.Skip(SkipReason.INVALID_URI)
        val obj = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull()
            ?: return ParseLineResult.Skip(SkipReason.INVALID_URI)
        val host = (obj["add"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return ParseLineResult.Skip(SkipReason.MISSING_FIELD)
        val portPrimitive = obj["port"] as? JsonPrimitive
            ?: return ParseLineResult.Skip(SkipReason.INVALID_PORT)
        val port = portPrimitive.intOrNull
            ?: portPrimitive.contentOrNull?.toIntOrNull()
            ?: return ParseLineResult.Skip(SkipReason.INVALID_PORT)
        if (port !in 1..65535) return ParseLineResult.Skip(SkipReason.INVALID_PORT)
        val auth = (obj["id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val sni = (obj["sni"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val transport = (obj["net"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val path = (obj["path"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val rawName = (obj["ps"] as? JsonPrimitive)?.contentOrNull?.ifBlank { "$host:$port" } ?: "$host:$port"
        val id = Base64AndUrl.stableNodeId("vmess", host, port, auth, sni, transport, path)
        val storedParams = LinkedHashMap<String, String>().apply {
            if (auth.isNotBlank()) put("auth", auth)
            if (sni.isNotBlank()) put("sni", sni)
            if (transport.isNotBlank()) put("type", transport)
            if (path.isNotBlank()) put("path", path)
            (obj["host"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("host", it) }
            (obj["tls"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("security", it) }
            (obj["scy"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("scy", it) }
            val aidPrimitive = obj["aid"] as? JsonPrimitive
            val aid = aidPrimitive?.intOrNull?.coerceAtLeast(0)?.toString()
                ?: aidPrimitive?.contentOrNull?.toIntOrNull()?.coerceAtLeast(0)?.toString()
            if (aid != null) put("aid", aid)
            (obj["alpn"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("alpn", it) }
            (obj["fp"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { put("fp", it) }
        }
        return ParseLineResult.Ok(
            Node(
                nodeId = id,
                subscriptionId = subscriptionId,
                tag = rawName,
                name = rawName,
                protocol = NodeProtocol.VMESS,
                transport = transport,
                server = host,
                port = port,
                countryCode = CountryDictionary.detectCountryCode(rawName),
                rawParams = storedParams,
            ),
        )
    }

    private fun deduplicateTags(nodes: List<Node>): List<Node> {
        val used = HashSet<String>()
        return nodes.map { node ->
            if (used.add(node.tag)) {
                node
            } else {
                var suffix = 2
                var candidate = "${node.tag} #$suffix"
                while (!used.add(candidate)) {
                    suffix++
                    candidate = "${node.tag} #$suffix"
                }
                node.copy(tag = candidate)
            }
        }
    }
}
