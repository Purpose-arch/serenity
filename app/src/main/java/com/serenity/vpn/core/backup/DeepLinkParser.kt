package com.serenity.vpn.core.backup

import com.serenity.vpn.core.rules.CustomRouteRuleEngine
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/**
 * Safely parses incoming deep links (`serenity://install-config?url=...` and proxy URIs) (`P3-01`).
 * Always enforces SSRF checks on remote subscription URLs before surfacing a confirmation prompt.
 */
sealed interface DeepLinkAction {
    data class InstallSubscription(val url: String, val name: String?) : DeepLinkAction
    data class ImportProxyUri(val uri: String) : DeepLinkAction
}

object DeepLinkParser {
    private val SUPPORTED_PROXY_SCHEMES = setOf(
        "vless",
        "vmess",
        "trojan",
        "ss",
        "hy2",
        "hysteria2",
        "tuic",
        "anytls",
        "shadowtls",
        "awg",
        "amneziawg",
        "naive",
        "naive+https",
        "naive+quic",
        "mieru",
    )

    fun parse(rawUri: String?): DeepLinkAction? {
        val trimmed = rawUri?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val scheme = trimmed.substringBefore("://", missingDelimiterValue = "").lowercase(Locale.ROOT)
        if (scheme.isEmpty()) return null

        if (scheme in SUPPORTED_PROXY_SCHEMES) {
            return DeepLinkAction.ImportProxyUri(trimmed)
        }

        if (scheme == "serenity") {
            val sanitized = trimmed.replace(" ", "%20")
            val uri = runCatching { URI(sanitized) }.getOrNull() ?: return null
            if (!uri.host.equals("install-config", ignoreCase = true)) return null
            val params = parseQueryParams(uri.rawQuery.orEmpty())
            val remoteUrl = params["url"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (!CustomRouteRuleEngine.isSafeRemoteRuleSetUrl(remoteUrl)) return null
            val name = params["name"]?.trim()?.takeIf { it.isNotEmpty() }
            return DeepLinkAction.InstallSubscription(url = remoteUrl, name = name)
        }

        return null
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in rawQuery.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            runCatching {
                val safeValue = value.replace("+", "%2B")
                result[URLDecoder.decode(key, "UTF-8")] = URLDecoder.decode(safeValue, "UTF-8")
            }
        }
        return result
    }
}
