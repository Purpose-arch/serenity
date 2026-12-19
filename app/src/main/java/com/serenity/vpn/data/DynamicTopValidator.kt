package com.serenity.vpn.data

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
    private const val MIN_EXPECTED_BYTES = 262_144
    private const val FIRST_WINDOW_BYTES = 131_072
    private const val MIN_ELITE_KBPS = 1_500 // ~12 Mbps sustained floor
    private const val MAX_DROP_RATIO = 0.45  // second window must stay >= 45% of first window
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 5_000

    data class SpeedVerdict(
        val throughputKbps: Int,
        val stabilityPassed: Boolean,
        val dropDetected: Boolean,
    )

    suspend fun probeActiveTunnelSpeed(urlString: String = PROBE_URL): SpeedVerdict? =
        withContext(Dispatchers.IO) {
            try {
                val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = true
                    setRequestProperty("Cache-Control", "no-store")
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) return@withContext null

                    val buffer = ByteArray(16 * 1024)
                    var totalBytes = 0L
                    var firstWindowEndNs = 0L
                    val transferStartNs = System.nanoTime()

                    conn.inputStream.use { input ->
                        while (true) {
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

                    val dropDetected = if (firstWindowEndNs > transferStartNs && totalBytes > FIRST_WINDOW_BYTES) {
                        val firstSec = ((firstWindowEndNs - transferStartNs).coerceAtLeast(1L)) / 1_000_000_000.0
                        val restSec = ((endNs - firstWindowEndNs).coerceAtLeast(1L)) / 1_000_000_000.0
                        val firstKbps = (FIRST_WINDOW_BYTES / 1024.0) / firstSec
                        val restKbps = ((totalBytes - FIRST_WINDOW_BYTES) / 1024.0) / restSec
                        firstKbps > 0 && restKbps < firstKbps * MAX_DROP_RATIO
                    } else {
                        false
                    }

                    val passed = avgKbps >= MIN_ELITE_KBPS && !dropDetected
                    SpeedVerdict(
                        throughputKbps = avgKbps,
                        stabilityPassed = passed,
                        dropDetected = dropDetected,
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        }
}
