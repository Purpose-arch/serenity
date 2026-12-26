package com.serenity.vpn.data

import java.util.Locale

import com.serenity.vpn.BuildConfig
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class SubscriptionFetchResponse(
    val body: String,
    val headers: Map<String, String>,
)

/**
 * Fetches remote subscription links with strict timeouts (6s connect / 12s read),
 * bounded body size (4 MiB), SSRF protection (blocks localhost/loopback/RFC1918),
 * explicit 301-308 redirect handling (blocking HTTPS->HTTP downgrade),
 * and UTF-8 BOM stripping.
 * Never sends HWID over cleartext HTTP or across cross-host redirects.
 */
object SubscriptionFetcher {
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MAX_BODY_BYTES = 4 * 1024 * 1024
    private const val MAX_REDIRECTS = 4

    internal fun isBlockedSsrfHost(rawHost: String): Boolean {
        val host = rawHost.trim().trim('[', ']').lowercase(Locale.ROOT)
        if (host.isEmpty()) return true
        if (host == "localhost" || host.endsWith(".localhost") || host == "0.0.0.0" || host == "::1") {
            return true
        }
        val ipv4Parts = host.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            return isBlockedIpv4Octets(a, b)
        }
        return runCatching {
            val addresses = InetAddress.getAllByName(host)
            addresses.any { isBlockedAddress(it) }
        }.getOrDefault(false)
    }

    private fun isBlockedIpv4Octets(a: Int, b: Int): Boolean {
        if (a == 127 || a == 10 || a == 0) return true
        if (a == 100 && b in 64..127) return true // RFC 6598 CGNAT
        if (a == 169 && b == 254) return true
        if (a == 192 && b == 168) return true
        if (a == 172 && b in 16..31) return true
        if (a in 224..255) return true // Multicast / reserved
        return false
    }

    private fun isBlockedAddress(addr: InetAddress): Boolean {
        val bytes = addr.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            if (isBlockedIpv4Octets(a, b)) return true
        }
        val isIpv6Ula = bytes.size == 16 && (bytes[0].toInt() and 0xFE) == 0xFC
        return isIpv6Ula ||
            addr.isLoopbackAddress ||
            addr.isAnyLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
    }

    suspend fun fetch(
        url: String,
        sendHwid: Boolean = false,
        deviceHwid: String? = null,
        forceCloseConnection: Boolean = false,
    ): Result<SubscriptionFetchResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = url.trim()
            var currentUrl = URL(trimmed)
            val initialHost = currentUrl.host
            require(currentUrl.protocol == "https" || currentUrl.protocol == "http") {
                "unsupported scheme: ${currentUrl.protocol}"
            }
            require(!isBlockedSsrfHost(currentUrl.host)) {
                "blocked local or private host: ${currentUrl.host}"
            }

            var redirects = 0
            while (true) {
                val isHttps = currentUrl.protocol.equals("https", ignoreCase = true)
                val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "Serenity/${BuildConfig.VERSION_NAME} (Android)")
                    setRequestProperty("Accept-Encoding", "identity")
                    if (forceCloseConnection) {
                        setRequestProperty("Connection", "close")
                    }
                    if (isHttps && sendHwid && !deviceHwid.isNullOrBlank() &&
                        currentUrl.host.equals(initialHost, ignoreCase = true)
                    ) {
                        setRequestProperty("X-HWID", deviceHwid)
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                        val location = conn.getHeaderField("Location")
                            ?: error("HTTP $code missing location")
                        require(redirects < MAX_REDIRECTS) { "too many redirects" }
                        val nextUrl = URL(currentUrl, location)
                        require(nextUrl.protocol == "https" || nextUrl.protocol == "http") {
                            "unsupported redirect scheme: ${nextUrl.protocol}"
                        }
                        if (isHttps && nextUrl.protocol.equals("http", ignoreCase = true)) {
                            error("insecure HTTPS to HTTP redirect blocked")
                        }
                        require(!isBlockedSsrfHost(nextUrl.host)) {
                            "blocked redirect to local or private host: ${nextUrl.host}"
                        }
                        currentUrl = nextUrl
                        redirects++
                        continue
                    }
                    if (code !in 200..299) {
                        error("HTTP $code")
                    }
                    if (conn.contentLengthLong > MAX_BODY_BYTES) {
                        error("subscription too large")
                    }
                    val rawBytes = conn.inputStream.use { readLimited(it, MAX_BODY_BYTES) }
                    val body = rawBytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                    val headers = LinkedHashMap<String, String>()
                    conn.headerFields.forEach { (key, values) ->
                        if (!key.isNullOrBlank() && !values.isNullOrEmpty()) {
                            headers[key.lowercase(Locale.ROOT)] = values.filterNotNull().joinToString(", ")
                        }
                    }
                    return@runCatching SubscriptionFetchResponse(body = body, headers = headers)
                } finally {
                    runCatching { conn.errorStream?.close() }
                    conn.disconnect()
                }
            }
            error("unreachable")
        }.onFailure { throwable ->
            if (throwable is kotlinx.coroutines.CancellationException) throw throwable
        }
    }

    /**
     * Fetches a subscription URL with one automatic retry using a fresh connection (`Connection: close`)
     * and extended timeouts. Helps when a direct connection stalls/resets or when an active VPN tunnel
     * just became ready after a provider block.
     */
    suspend fun fetchWithRetry(
        url: String,
        sendHwid: Boolean = false,
        deviceHwid: String? = null,
        maxRetries: Int = 1,
        onRetry: ((attempt: Int, reason: String) -> Unit)? = null,
    ): Result<SubscriptionFetchResponse> {
        var lastResult = fetch(url = url, sendHwid = sendHwid, deviceHwid = deviceHwid)
        var attempt = 0
        while (lastResult.isFailure && attempt < maxRetries) {
            val error = lastResult.exceptionOrNull()
            if (error is kotlinx.coroutines.CancellationException) throw error
            // Do not retry deterministic validation/SSRF errors.
            if (error is IllegalArgumentException) break
            attempt++
            onRetry?.invoke(attempt, error?.message.orEmpty())
            kotlinx.coroutines.delay(500L * attempt)
            lastResult = fetch(
                url = url,
                sendHwid = sendHwid,
                deviceHwid = deviceHwid,
                forceCloseConnection = true,
            )
        }
        return lastResult
    }

    private suspend fun readLimited(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            require(total <= maxBytes) { "subscription too large" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
