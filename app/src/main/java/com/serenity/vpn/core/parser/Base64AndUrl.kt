package com.serenity.vpn.core.parser

import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64

object Base64AndUrl {
    /**
     * Decodes standard or URL-safe Base64 with optional missing padding, stripping BOM and whitespace.
     */
    fun decodeFlexibleBase64(input: String): String? {
        val clean = input
            .removePrefix("\uFEFF")
            .replace("\r", "")
            .replace("\n", "")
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
     * Safely decodes `#fragment` up to 2 iterations to fix double percent-encoding.
     */
    fun decodeFragment(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var current: String = raw
        repeat(2) {
            val decoded = runCatching { URLDecoder.decode(current, "UTF-8") }.getOrDefault(current)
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
        val material = "$protocol|$server|$port|$authId|$sni|$transport|$path"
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
            val k = decodeFragment(pair.substring(0, idx))
            val v = decodeFragment(pair.substring(idx + 1))
            result[k] = v
        }
        return result
    }
}
