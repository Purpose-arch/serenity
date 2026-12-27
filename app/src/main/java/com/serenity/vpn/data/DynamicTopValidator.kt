package com.serenity.vpn.data

import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Strict real-traffic sustained speed & throttling probe designed for `DYNAMIC_TOP` groups.
 *
 * Downloads a small real payload over HTTPS (512 KB) through the active VPN tunnel and compares
 * the first chunk (burst/ramp-up) against the sustained remainder to catch nodes that look fast
 * on a tiny ping but throttle, stall, or drop speed on real websites.
 */
object DynamicTopValidator {
    private const val PROBE_URL = "https://speed.cloudflare.com/__down?bytes=524288"
    private const val MIN_EXPECTED_BYTES = 131_072
    private const val FIRST_WINDOW_BYTES = 131_072
    private const val MIN_SECOND_WINDOW_BYTES = 65_536
    private const val MAX_PROBE_BYTES = 2 * 1024 * 1024
    private const val MIN_ELITE_KBPS = 1_500 // ~12 Mbps sustained floor
    private const val MAX_DROP_RATIO = 0.45  // second window must stay >= 45% of first window
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 5_000
    private const val MAX_REDIRECTS = 4

    data class SpeedVerdict(
        val throughputKbps: Int,
        val stabilityPassed: Boolean,
        val dropDetected: Boolean,
    )

    suspend fun probeActiveTunnelSpeed(urlString: String = PROBE_URL): SpeedVerdict? =
        withContext(Dispatchers.IO) {
            try {
                var currentUrl = URL(urlString)
                var redirects = 0
                while (true) {
                    val scheme = currentUrl.protocol.lowercase(Locale.ROOT)
                    if (scheme != "https" && scheme != "http") return@withContext null
                    if (SubscriptionFetcher.isBlockedSsrfHost(currentUrl.host)) return@withContext null
                    val isHttps = scheme == "https"
                    val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        instanceFollowRedirects = false
                        setRequestProperty("Cache-Control", "no-store")
                        setRequestProperty("Accept-Encoding", "identity")
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    try {
                        val code = conn.responseCode
                        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                            val location = conn.getHeaderField("Location") ?: return@withContext null
                            if (redirects >= MAX_REDIRECTS) return@withContext null
                            val nextUrl = URL(currentUrl, location)
                            val nextScheme = nextUrl.protocol.lowercase(Locale.ROOT)
                            if (nextScheme != "https" && nextScheme != "http") return@withContext null
                            if (isHttps && nextScheme == "http") {
                                return@withContext null
                            }
                            if (SubscriptionFetcher.isBlockedSsrfHost(nextUrl.host)) {
                                return@withContext null
                            }
                            currentUrl = nextUrl
                            redirects++
                            continue
                        }
                        if (code !in 200..299) return@withContext null

                        val buffer = ByteArray(16 * 1024)
                        var totalBytes = 0L
                        var firstWindowEndNs = 0L
                        val transferStartNs = System.nanoTime()

                        conn.inputStream.use { input ->
                            while (totalBytes < MAX_PROBE_BYTES) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buffer)
                                if (n <= 0) break
                                totalBytes += n
                                if (firstWindowEndNs == 0L && totalBytes >= FIRST_WINDOW_BYTES) {
                                    firstWindowEndNs = System.nanoTime()
                                }
                            }
                        }

                        val endNs = System.nanoTime()
                        if (totalBytes < MIN_EXPECTED_BYTES) {
                            return@withContext SpeedVerdict(
                                throughputKbps = 0,
                                stabilityPassed = false,
                                dropDetected = true,
                            )
                        }

                        val totalSec = ((endNs - transferStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
                        val avgKbps = ((totalBytes / 1024.0) / totalSec).toInt().coerceAtLeast(1)

                        val remainingBytes = totalBytes - FIRST_WINDOW_BYTES
                        val dropDetected = if (firstWindowEndNs > transferStartNs && remainingBytes >= MIN_SECOND_WINDOW_BYTES) {
                            val firstSec = ((firstWindowEndNs - transferStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
                            val restSec = ((endNs - firstWindowEndNs).coerceAtLeast(1L)) / 1_000_000_000.0
                            val firstKbps = (FIRST_WINDOW_BYTES / 1024.0) / firstSec
                            val restKbps = (remainingBytes / 1024.0) / restSec
                            firstKbps > 0 && restKbps < firstKbps * MAX_DROP_RATIO
                        } else {
                            false
                        }

                        val passed = avgKbps >= MIN_ELITE_KBPS && !dropDetected
                        return@withContext SpeedVerdict(
                            throughputKbps = avgKbps,
                            stabilityPassed = passed,
                            dropDetected = dropDetected,
                        )
                    } finally {
                        runCatching { conn.errorStream?.close() }
                        conn.disconnect()
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                null
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
}
