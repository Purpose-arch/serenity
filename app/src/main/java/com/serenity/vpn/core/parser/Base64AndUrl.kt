package com.serenity.vpn.core.parser

import java.util.Locale

import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

object Base64AndUrl {
    /**
     * Decodes standard or URL-safe Base64 with optional missing padding,
     * stripping BOM, line breaks, ASCII spaces, and non-breaking spaces.
     */
    fun decodeFlexibleBase64(input: String): String? {
        val clean = input
            .removePrefix("\uFEFF")
            .replace("\r", "")
            .replace("\n", "")
            .replace("\t", "")
            .replace(" ", "")
            .replace("\u00A0", "")
            .trim()
        if (clean.isEmpty()) return null
        val normalized = clean.replace('-', '+').replace('_', '/')
        val padded = when (normalized.length % 4) {
            2 -> "$normalized=="
            3 -> "$normalized="
            else -> normalized
        }
        return runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull()
    }

    /**
     * Safely decodes `#fragment` up to 2 iterations to fix double percent-encoding,
     * while preserving literal `+` characters (e.g., `EU+US` or `100M+`).
     */
    fun decodeFragment(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var current: String = raw
        repeat(2) {
            val protected = current.replace("+", "%2B")
            val decoded = runCatching { URLDecoder.decode(protected, "UTF-8") }.getOrDefault(current)
            if (decoded == current) return current
            current = decoded
        }
        return current
    }

    fun stableNodeId(
        protocol: String,
        server: String,
        port: Int,
        authId: String,
        sni: String,
        transport: String,
        path: String,
    ): String {
        val normProto = protocol.trim().lowercase(Locale.ROOT)
        val normServer = server.trim().lowercase(Locale.ROOT)
        val normSni = sni.trim().lowercase(Locale.ROOT)
        val normTransport = transport.trim().lowercase(Locale.ROOT)
        val material = "$normProto|$normServer|$port|$authId|$normSni|$normTransport|$path"
        val digest = MessageDigest.getInstance("SHA-256").digest(material.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun parseQueryParams(query: String?): Map<String, String> {
        if (query.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val k = decodeFragment(pair.substring(0, idx)).trim()
            val v = decodeFragment(pair.substring(idx + 1)).trim()
            if (k.isNotEmpty()) {
                result[k] = v
            }
        }
        return result
    }
}
