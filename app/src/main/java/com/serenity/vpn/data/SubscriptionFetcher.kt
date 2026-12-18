package com.serenity.vpn.data

import com.serenity.vpn.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SubscriptionFetchResponse(
    val body: String,
    val headers: Map<String, String>,
)

/**
 * Fetches remote subscription links with strict timeouts (6s connect / 12s read).
 * Never silently attaches HWID; only sends it when user explicitly enables it per subscription.
 */
object SubscriptionFetcher {
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 12_000

    suspend fun fetch(
        url: String,
        sendHwid: Boolean = false,
        deviceHwid: String? = null,
    ): Result<SubscriptionFetchResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Serenity/${BuildConfig.VERSION_NAME} (Android)")
                if (sendHwid && !deviceHwid.isNullOrBlank()) {
                    setRequestProperty("X-HWID", deviceHwid)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val headers = LinkedHashMap<String, String>()
                conn.headerFields.forEach { (key, values) ->
                    if (!key.isNullOrBlank() && !values.isNullOrEmpty()) {
                        headers[key.lowercase()] = values.first()
                    }
                }
                SubscriptionFetchResponse(body = body, headers = headers)
            } finally {
                conn.disconnect()
            }
        }
    }
}
