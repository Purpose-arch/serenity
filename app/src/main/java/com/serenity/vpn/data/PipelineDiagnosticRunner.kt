package com.serenity.vpn.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PipelineStep {
    DEVICE,
    DNS,
    PROXY,
    SITE,
}

enum class PipelineStepStatus {
    IDLE,
    CHECKING,
    OK,
    WARN,
    FAIL,
}

data class PipelineStepResult(
    val step: PipelineStep,
    val status: PipelineStepStatus = PipelineStepStatus.IDLE,
    val latencyMs: Int? = null,
    val detailEn: String = "",
    val detailRu: String = "",
)

/**
 * Interactive 4-stage pipeline health check runner (`device -> dns -> proxy -> site`) (`P3-02`).
 * Executes strictly on [Dispatchers.IO].
 */
object PipelineDiagnosticRunner {
    private const val CHECK_HOST = "www.gstatic.com"
    private const val CHECK_URL = "https://www.gstatic.com/generate_204"
    private const val TIMEOUT_MS = 4_000

    fun initialSteps(): List<PipelineStepResult> =
        PipelineStep.entries.map { PipelineStepResult(step = it, status = PipelineStepStatus.IDLE) }

    suspend fun runAll(
        context: Context,
        onProgress: (List<PipelineStepResult>) -> Unit = {},
    ): List<PipelineStepResult> = withContext(Dispatchers.IO) {
        val results = initialSteps().toMutableList()

        // 1. DEVICE connectivity
        results[0] = PipelineStepResult(PipelineStep.DEVICE, PipelineStepStatus.CHECKING)
        withContext(Dispatchers.Main) { onProgress(results.toList()) }
        val deviceRes = checkDevice(context)
        results[0] = deviceRes
        withContext(Dispatchers.Main) { onProgress(results.toList()) }
        if (deviceRes.status == PipelineStepStatus.FAIL) return@withContext results

        // 2. DNS resolution
        results[1] = PipelineStepResult(PipelineStep.DNS, PipelineStepStatus.CHECKING)
        withContext(Dispatchers.Main) { onProgress(results.toList()) }
        val dnsRes = checkDns()
        results[1] = dnsRes
        withContext(Dispatchers.Main) { onProgress(results.toList()) }

        // 3. PROXY / active VPN transport check
        results[2] = PipelineStepResult(PipelineStep.PROXY, PipelineStepStatus.CHECKING)
        withContext(Dispatchers.Main) { onProgress(results.toList()) }
        val proxyRes = checkProxy(context)
        results[2] = proxyRes
        withContext(Dispatchers.Main) { onProgress(results.toList()) }

        // 4. SITE end-to-end HTTPS probe
        results[3] = PipelineStepResult(PipelineStep.SITE, PipelineStepStatus.CHECKING)
        withContext(Dispatchers.Main) { onProgress(results.toList()) }
        val siteRes = checkSite()
        results[3] = siteRes
        withContext(Dispatchers.Main) { onProgress(results.toList()) }

        results
    }

    private fun checkDevice(context: Context): PipelineStepResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return PipelineStepResult(
                step = PipelineStep.DEVICE,
                status = PipelineStepStatus.FAIL,
                detailEn = "no connectivity service",
                detailRu = "нет службы сети",
            )
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        return if (hasInternet) {
            PipelineStepResult(
                step = PipelineStep.DEVICE,
                status = PipelineStepStatus.OK,
                detailEn = "network available",
                detailRu = "сеть доступна",
            )
        } else {
            PipelineStepResult(
                step = PipelineStep.DEVICE,
                status = PipelineStepStatus.FAIL,
                detailEn = "offline",
                detailRu = "нет интернета",
            )
        }
    }

    private fun checkDns(): PipelineStepResult {
        val start = System.currentTimeMillis()
        return runCatching {
            val addrs = InetAddress.getAllByName(CHECK_HOST)
            val ms = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
            if (addrs.isNotEmpty()) {
                PipelineStepResult(
                    step = PipelineStep.DNS,
                    status = if (ms < 1200) PipelineStepStatus.OK else PipelineStepStatus.WARN,
                    latencyMs = ms,
                    detailEn = "resolved (${addrs.size})",
                    detailRu = "ок (${addrs.size})",
                )
            } else {
                PipelineStepResult(
                    step = PipelineStep.DNS,
                    status = PipelineStepStatus.FAIL,
                    latencyMs = ms,
                    detailEn = "empty dns answer",
                    detailRu = "пустой ответ dns",
                )
            }
        }.getOrElse {
            PipelineStepResult(
                step = PipelineStep.DNS,
                status = PipelineStepStatus.FAIL,
                latencyMs = (System.currentTimeMillis() - start).toInt(),
                detailEn = "dns failed",
                detailRu = "ошибка dns",
            )
        }
    }

    private fun checkProxy(context: Context): PipelineStepResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeCaps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val hasVpn = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        return if (hasVpn) {
            PipelineStepResult(
                step = PipelineStep.PROXY,
                status = PipelineStepStatus.OK,
                detailEn = "vpn tunnel active",
                detailRu = "туннель активен",
            )
        } else {
            PipelineStepResult(
                step = PipelineStep.PROXY,
                status = PipelineStepStatus.WARN,
                detailEn = "direct (vpn off)",
                detailRu = "напрямую (vpn выкл)",
            )
        }
    }

    private fun checkSite(): PipelineStepResult {
        val start = System.currentTimeMillis()
        return runCatching {
            val conn = (URL(CHECK_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                instanceFollowRedirects = false
            }
            try {
                val code = conn.responseCode
                val ms = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
                if (code == 204 || code in 200..299) {
                    PipelineStepResult(
                        step = PipelineStep.SITE,
                        status = if (ms < 1800) PipelineStepStatus.OK else PipelineStepStatus.WARN,
                        latencyMs = ms,
                        detailEn = "http $code",
                        detailRu = "http $code",
                    )
                } else {
                    PipelineStepResult(
                        step = PipelineStep.SITE,
                        status = PipelineStepStatus.WARN,
                        latencyMs = ms,
                        detailEn = "http $code",
                        detailRu = "http $code",
                    )
                }
            } finally {
                runCatching { conn.errorStream?.close() }
                conn.disconnect()
            }
        }.getOrElse {
            PipelineStepResult(
                step = PipelineStep.SITE,
                status = PipelineStepStatus.FAIL,
                latencyMs = (System.currentTimeMillis() - start).toInt(),
                detailEn = "unreachable",
                detailRu = "недоступен",
            )
        }
    }
}
