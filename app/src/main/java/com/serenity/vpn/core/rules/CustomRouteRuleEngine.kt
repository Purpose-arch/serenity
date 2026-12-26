package com.serenity.vpn.core.rules

import java.util.Locale

import com.serenity.vpn.core.model.CustomRouteRule
import com.serenity.vpn.core.model.RouteRuleAction
import com.serenity.vpn.core.model.RouteRuleMatchType
import java.net.InetAddress
import java.net.URI
import java.util.UUID

/**
 * Validation, SSRF guard, and Clash YAML `rules:` converter for user-defined routing rules (`P2-02`).
 */
object CustomRouteRuleEngine {
    private val IPV4_CIDR_REGEX = Regex("^(\\d{1,3}\\.){3}\\d{1,3}/(\\d{1,2})$")
    private val IPV6_CIDR_REGEX = Regex("^[0-9a-fA-F:]+/(\\d{1,3})$")

    fun isValidRuleValue(matchType: RouteRuleMatchType, rawValue: String): Boolean {
        val value = rawValue.trim()
        if (value.isEmpty() || value.any { it.isWhitespace() }) return false
        return when (matchType) {
            RouteRuleMatchType.IP_CIDR -> isValidCidr(value)
            RouteRuleMatchType.DOMAIN,
            RouteRuleMatchType.DOMAIN_SUFFIX,
            RouteRuleMatchType.DOMAIN_KEYWORD,
            RouteRuleMatchType.PACKAGE_NAME,
            -> true
        }
    }

    fun isValidCidr(raw: String): Boolean {
        val v = raw.trim()
        if (IPV4_CIDR_REGEX.matches(v)) {
            val (ip, prefixStr) = v.split("/", limit = 2)
            val prefix = prefixStr.toIntOrNull() ?: return false
            if (prefix !in 0..32) return false
            return ip.split(".").all { octet ->
                val num = octet.toIntOrNull() ?: return false
                num in 0..255
            }
        }
        if (IPV6_CIDR_REGEX.matches(v)) {
            val prefix = v.substringAfter("/").toIntOrNull() ?: return false
            return prefix in 0..128
        }
        return false
    }

    /**
     * Blocks loopback, RFC1918 private networks, link-local, and non-HTTPS/HTTP schemes
     * to prevent SSRF when fetching remote `.srs` rule-set URLs.
     */
    fun isSafeRemoteRuleSetUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trim('[', ']')?.takeIf { it.isNotBlank() } ?: return false
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan")) return false
        val isIpLiteral = host.all { it.isDigit() || it == '.' || it == ':' || it in 'a'..'f' }
        if (isIpLiteral) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
            if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress) {
                return false
            }
            val bytes = addr.address
            if (bytes.size == 4) {
                val b0 = bytes[0].toInt() and 0xFF
                val b1 = bytes[1].toInt() and 0xFF
                if (b0 == 10 || b0 == 127) return false
                if (b0 == 192 && b1 == 168) return false
                if (b0 == 169 && b1 == 254) return false
                if (b0 == 172 && b1 in 16..31) return false
            }
        }
        return true
    }

    /**
     * Converts common Clash/Mihomo `rules:` lines into [CustomRouteRule] entries.
     * Supports `DOMAIN`, `DOMAIN-SUFFIX`, `DOMAIN-KEYWORD`, `IP-CIDR`, `IP-CIDR6`, `PACKAGE-NAME`.
     */
    fun parseClashRules(yaml: String): List<CustomRouteRule> {
        val result = mutableListOf<CustomRouteRule>()
        var inRules = false
        for (rawLine in yaml.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line == "rules:") {
                inRules = true
                continue
            }
            if (inRules && !line.startsWith("-")) {
                if (line.endsWith(":")) break else continue
            }
            val entry = if (line.startsWith("-")) line.removePrefix("-").trim().trim('"', '\'') else continue
            val parts = entry.split(",").map { it.trim() }
            if (parts.size < 3) continue
            val type = when (parts[0].uppercase(Locale.ROOT)) {
                "DOMAIN" -> RouteRuleMatchType.DOMAIN
                "DOMAIN-SUFFIX" -> RouteRuleMatchType.DOMAIN_SUFFIX
                "DOMAIN-KEYWORD" -> RouteRuleMatchType.DOMAIN_KEYWORD
                "IP-CIDR", "IP-CIDR6" -> RouteRuleMatchType.IP_CIDR
                "PACKAGE-NAME" -> RouteRuleMatchType.PACKAGE_NAME
                else -> continue
            }
            val value = parts[1]
            if (!isValidRuleValue(type, value)) continue
            val rawAction = parts[2].uppercase(Locale.ROOT)
            val action = when {
                rawAction == "DIRECT" -> RouteRuleAction.DIRECT
                rawAction == "REJECT" || rawAction == "BLOCK" -> RouteRuleAction.BLOCK
                rawAction == "PROXY" || rawAction == "SELECT" || rawAction == "AUTO" -> RouteRuleAction.PROXY
                else -> RouteRuleAction.PROXY
            }
            result.add(
                CustomRouteRule(
                    id = "cr_${UUID.randomUUID().toString().take(8)}",
                    enabled = true,
                    matchType = type,
                    value = value,
                    action = action,
                ),
            )
        }
        return result
    }

    /** Returns rules ordered with `BLOCK` taking highest priority before `DIRECT`/`PROXY`. */
    fun sortByPriority(rules: List<CustomRouteRule>): List<CustomRouteRule> =
        rules.filter { it.enabled && isValidRuleValue(it.matchType, it.value) }
            .sortedBy {
                when (it.action) {
                    RouteRuleAction.BLOCK -> 0
                    RouteRuleAction.DIRECT -> 1
                    RouteRuleAction.PROXY -> 2
                }
            }
}
