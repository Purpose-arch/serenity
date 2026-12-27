package com.serenity.vpn.data

import androidx.compose.runtime.Immutable
import com.serenity.vpn.BuildConfig
import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Immutable
data class TunnelCheckResult(
    val ip: String? = null,
    val countryCode: String? = null,
    val countryName: String? = null,
    val isp: String? = null,
    val error: String? = null,
)

/**
 * Lightweight exit-IP / tunnel health checker executed strictly on [Dispatchers.IO].
 * Falls back to ipify if ipwho.is is unreachable or rate-limited.
 */
object TunnelHealthChecker {
    private const val TIMEOUT_MS = 5_000
    private const val MAX_RESPONSE_BYTES = 64 * 1024
    private val USER_AGENT = "Serenity/${BuildConfig.VERSION_NAME} (Android)"

    suspend fun check(): TunnelCheckResult = withContext(Dispatchers.IO) {
        fetchIpWhoIs() ?: fetchIpifyFallback() ?: TunnelCheckResult(error = "unreachable")
    }

    private suspend fun readBoundedText(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            require(total <= MAX_RESPONSE_BYTES) { "response too large" }
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private suspend fun fetchIpWhoIs(): TunnelCheckResult? = runCatchingNonCancelable {
        val conn = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatchingNonCancelable null
            val body = conn.inputStream.use { readBoundedText(it) }
            val json = JSONObject(body)
            if (!json.optBoolean("success", true)) return@runCatchingNonCancelable null
            val ip = json.optString("ip").takeIf { it.isNotBlank() } ?: return@runCatchingNonCancelable null
            val isp = json.optJSONObject("connection")?.optString("isp")?.takeIf { it.isNotBlank() }
                ?: json.optString("isp").takeIf { it.isNotBlank() }
            TunnelCheckResult(
                ip = ip,
                countryCode = json.optString("country_code").takeIf { it.isNotBlank() },
                countryName = json.optString("country").takeIf { it.isNotBlank() },
                isp = isp,
            )
        } finally {
            runCatching { conn.errorStream?.close() }
            conn.disconnect()
        }
    }.getOrNull()

    private suspend fun fetchIpifyFallback(): TunnelCheckResult? = runCatchingNonCancelable {
        val conn = (URL("https://api.ipify.org?format=json").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) return@runCatchingNonCancelable null
            val body = conn.inputStream.use { readBoundedText(it) }
            val ip = JSONObject(body).optString("ip").takeIf { it.isNotBlank() } ?: return@runCatchingNonCancelable null
            TunnelCheckResult(ip = ip)
        } finally {
            runCatching { conn.errorStream?.close() }
            conn.disconnect()
        }
    }.getOrNull()
}
