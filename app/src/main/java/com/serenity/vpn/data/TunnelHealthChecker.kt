package com.serenity.vpn.data

import androidx.compose.runtime.Immutable
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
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

    suspend fun check(): TunnelCheckResult = withContext(Dispatchers.IO) {
        fetchIpWhoIs() ?: fetchIpifyFallback() ?: TunnelCheckResult(error = "unreachable")
    }

    private fun fetchIpWhoIs(): TunnelCheckResult? = runCatching {
        val conn = (URL("https://ipwho.is/").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            if (!json.optBoolean("success", true)) return null
            val ip = json.optString("ip").takeIf { it.isNotBlank() } ?: return null
            val isp = json.optJSONObject("connection")?.optString("isp")?.takeIf { it.isNotBlank() }
                ?: json.optString("isp").takeIf { it.isNotBlank() }
            TunnelCheckResult(
                ip = ip,
                countryCode = json.optString("country_code").takeIf { it.isNotBlank() },
                countryName = json.optString("country").takeIf { it.isNotBlank() },
                isp = isp,
            )
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun fetchIpifyFallback(): TunnelCheckResult? = runCatching {
        val conn = (URL("https://api.ipify.org?format=json").openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
        }
        try {
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val ip = JSONObject(body).optString("ip").takeIf { it.isNotBlank() } ?: return null
            TunnelCheckResult(ip = ip)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}
