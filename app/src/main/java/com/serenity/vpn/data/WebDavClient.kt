package com.serenity.vpn.data

import java.util.Locale

import com.serenity.vpn.BuildConfig
import com.serenity.vpn.core.util.runCatchingNonCancelable
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Result of a WebDAV backup operation (`P5-01`).
 */
data class WebDavConfig(
    val url: String,
    val username: String = "",
    val password: String = "",
)

/**
 * Minimal, dependency-free WebDAV client over HTTPS for portable encrypted backups (`P5-01`).
 * Supports Nextcloud, Yandex Disk WebDAV, and any standard RFC 4918 endpoint.
 */
object WebDavClient {
    private const val TIMEOUT_MS = 10_000
    private const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

    fun normalizeAndValidateUrl(rawUrl: String): Result<String> = runCatching {
        val trimmed = rawUrl.trim()
        require(trimmed.isNotEmpty()) { "webdav url is empty" }
        require(trimmed.none { it == '\r' || it == '\n' || it == '\u0000' }) { "invalid webdav url" }
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        require(scheme == "https") { "only https webdav urls are allowed" }
        val host = uri.host?.trim().orEmpty()
        require(host.isNotBlank()) { "invalid webdav host" }
        require(!SubscriptionFetcher.isBlockedSsrfHost(host)) { "webdav host is blocked" }
        trimmed
    }

    fun buildBasicAuthHeader(username: String, password: String): String? {
        if (username.isBlank() && password.isBlank()) return null
        val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
        return "Basic $token"
    }

    suspend fun testConnection(config: WebDavConfig): Result<Int> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            val url = normalizeAndValidateUrl(config.url).getOrThrow()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Serenity/${BuildConfig.VERSION_NAME} (Android)")
                setRequestProperty("Accept-Encoding", "identity")
                buildBasicAuthHeader(config.username, config.password)?.let {
                    setRequestProperty("Authorization", it)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..399 && code != 404) {
                    error("webdav http $code")
                }
                code
            } finally {
                runCatching { conn.errorStream?.close() }
                conn.disconnect()
            }
        }
    }

    suspend fun uploadBackup(config: WebDavConfig, payload: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            val url = normalizeAndValidateUrl(config.url).getOrThrow()
            val bytes = payload.toByteArray(Charsets.UTF_8)
            require(bytes.size <= MAX_BACKUP_BYTES) { "backup exceeds 10 mb limit" }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                setFixedLengthStreamingMode(bytes.size)
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Serenity/${BuildConfig.VERSION_NAME} (Android)")
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("Content-Type", "application/octet-stream")
                buildBasicAuthHeader(config.username, config.password)?.let {
                    setRequestProperty("Authorization", it)
                }
            }
            try {
                conn.outputStream.use { it.write(bytes) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("upload failed: http $code")
                }
            } finally {
                runCatching { conn.errorStream?.close() }
                conn.disconnect()
            }
        }
    }

    suspend fun downloadBackup(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatchingNonCancelable {
            val url = normalizeAndValidateUrl(config.url).getOrThrow()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Serenity/${BuildConfig.VERSION_NAME} (Android)")
                setRequestProperty("Accept-Encoding", "identity")
                buildBasicAuthHeader(config.username, config.password)?.let {
                    setRequestProperty("Authorization", it)
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("download failed: http $code")
                }
                if (conn.contentLengthLong > MAX_BACKUP_BYTES) {
                    error("backup exceeds 10 mb limit")
                }
                conn.inputStream.use { readBounded(it) }
            } finally {
                runCatching { conn.errorStream?.close() }
                conn.disconnect()
            }
        }
    }

    private suspend fun readBounded(stream: InputStream): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            require(total <= MAX_BACKUP_BYTES) { "backup exceeds 10 mb limit" }
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
