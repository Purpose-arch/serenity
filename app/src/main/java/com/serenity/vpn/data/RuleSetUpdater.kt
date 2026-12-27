package com.serenity.vpn.data

import com.serenity.vpn.core.rules.RuleSetValidator
import com.serenity.vpn.core.util.AtomicFiles
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Downloads and atomically updates local `sing-box` binary `.srs` rule sets into `filesDir/rules/`.
 *
 * Security & reliability invariants:
 * - HTTPS-only with host allowlist (blocks HTTP redirects / downgrades and arbitrary hosts)
 * - Bounded download size (`RuleSetValidator.MAX_VALID_BYTES`)
 * - Validates `SRS` magic bytes and replaces atomically via [RuleSetValidator.atomicReplace]
 * - Throttled to once per [UPDATE_INTERVAL_MS] unless forced or a file is missing
 */
object RuleSetUpdater {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 4
    private const val UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val STAMP_FILE = ".last_update_ms"

    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "raw.githubusercontent.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "cdn.jsdelivr.net",
    )

    private val running = AtomicBoolean(false)

    val DEFAULT_RULE_SOURCES: List<Pair<String, List<String>>> = listOf(
        "antizapret.srs" to listOf(
            "https://github.com/savely-krasovsky/antizapret-sing-box/releases/latest/download/antizapret.srs",
        ),
        "russia-blocked-geoip.srs" to listOf(
            "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geoip/geoip-ru-blocked.srs",
            "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geoip/geoip-ru-blocked.srs",
        ),
        "russia-domains.srs" to listOf(
            "https://raw.githubusercontent.com/runetfreedom/russia-v2ray-rules-dat/release/sing-box/rule-set-geosite/geosite-category-ru.srs",
            "https://cdn.jsdelivr.net/gh/runetfreedom/russia-v2ray-rules-dat@release/sing-box/rule-set-geosite/geosite-category-ru.srs",
        ),
    )

    fun rulesDir(filesDir: File): File = File(filesDir, "rules")

    fun hasAllValidRules(
        filesDir: File,
        sources: List<Pair<String, List<String>>> = DEFAULT_RULE_SOURCES,
    ): Boolean {
        val dir = rulesDir(filesDir)
        return sources.all { (name, _) ->
            RuleSetValidator.isValidSrsFile(File(dir, name))
        }
    }

    /**
     * Ensures local `.srs` rule sets exist and are reasonably fresh.
     * Returns the number of files successfully updated.
     */
    suspend fun ensureUpdated(
        filesDir: File,
        force: Boolean = false,
        sources: List<Pair<String, List<String>>> = DEFAULT_RULE_SOURCES,
    ): Int = withContext(Dispatchers.IO) {
        if (!running.compareAndSet(false, true)) return@withContext 0
        try {
            val dir = rulesDir(filesDir).apply { mkdirs() }
            val stampFile = File(dir, STAMP_FILE)
            val allPresent = hasAllValidRules(filesDir, sources)
            val lastUpdate = runCatching {
                if (stampFile.exists()) stampFile.readText(Charsets.UTF_8).trim().toLong() else 0L
            }.getOrDefault(0L)
            val now = System.currentTimeMillis()
            val isFresh = now >= lastUpdate && (now - lastUpdate) < UPDATE_INTERVAL_MS
            if (!force && allPresent && isFresh) {
                return@withContext 0
            }

            var updated = 0
            var failed = 0
            val extraAllowedHosts = sources.flatMap { (_, urls) ->
                urls.mapNotNull { runCatching { URL(it).host.lowercase(Locale.ROOT) }.getOrNull() }
            }.toSet()
            val allowedHosts = ALLOWED_HOSTS + extraAllowedHosts
            for ((fileName, urls) in sources) {
                currentCoroutineContext().ensureActive()
                val target = File(dir, fileName)
                if (!force && RuleSetValidator.isValidSrsFile(target) && isFresh) {
                    continue
                }
                if (downloadFirstValid(urls, dir, target, allowedHosts)) {
                    updated++
                } else {
                    failed++
                }
            }
            if (failed == 0 && (updated > 0 || allPresent)) {
                AtomicFiles.writeTextSafe(now.toString(), stampFile)
            }
            updated
        } finally {
            running.set(false)
        }
    }

    private suspend fun downloadFirstValid(
        urls: List<String>,
        dir: File,
        target: File,
        allowedHosts: Set<String>,
    ): Boolean {
        for (url in urls) {
            currentCoroutineContext().ensureActive()
            val temp = File(dir, "${target.name}.tmp")
            val ok = try {
                val bytes = fetchHttpsBytes(url, allowedHosts)
                if (!RuleSetValidator.isValidSrsBytes(bytes)) {
                    false
                } else {
                    FileOutputStream(temp).use { out ->
                        out.write(bytes)
                        out.flush()
                        out.fd.sync()
                    }
                    RuleSetValidator.atomicReplace(temp, target)
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                runCatching { temp.delete() }
                throw ce
            } catch (_: Throwable) {
                runCatching { temp.delete() }
                false
            }
            if (ok) return true
        }
        return false
    }

    private suspend fun fetchHttpsBytes(initialUrl: String, allowedHosts: Set<String>): ByteArray {
        var currentUrl = URL(initialUrl)
        var redirects = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            require(currentUrl.protocol.equals("https", ignoreCase = true)) {
                "only HTTPS allowed for rule sets"
            }
            val host = currentUrl.host.lowercase(Locale.ROOT)
            require(host in allowedHosts) {
                "disallowed rule set host: $host"
            }
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "Serenity-Android")
                setRequestProperty("Accept-Encoding", "identity")
            }
            try {
                val code = conn.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val location = conn.getHeaderField("Location") ?: error("missing redirect Location")
                    require(redirects < MAX_REDIRECTS) { "too many redirects" }
                    currentUrl = URL(currentUrl, location)
                    redirects++
                    continue
                }
                if (code !in 200..299) error("HTTP $code")
                if (conn.contentLengthLong > RuleSetValidator.MAX_VALID_BYTES) {
                    error("rule set too large")
                }
                return conn.inputStream.use { readLimited(it, RuleSetValidator.MAX_VALID_BYTES.toInt()) }
            } finally {
                runCatching { conn.errorStream?.close() }
                conn.disconnect()
            }
        }
    }

    private suspend fun readLimited(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = stream.read(buf)
            if (n < 0) break
            total += n
            require(total <= maxBytes) { "rule set too large" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
