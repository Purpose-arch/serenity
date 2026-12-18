package com.serenity.vpn.vpn

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

data class VpnProbeReport(
    val googleOk: Boolean,
    val githubOk: Boolean,
    val youtubeOk: Boolean,
    val elapsedMs: Long,
) {
    val passedCount: Int
        get() = (if (googleOk) 1 else 0) + (if (githubOk) 1 else 0) + (if (youtubeOk) 1 else 0)

    val isHealthy: Boolean
        get() = passedCount >= 2

    val isReachable: Boolean
        get() = passedCount >= 1

    fun summaryLabel(): String = buildString {
        append(if (googleOk) "google ok" else "google —")
        append(" · ")
        append(if (githubOk) "github ok" else "github —")
        append(" · ")
        append(if (youtubeOk) "youtube ok" else "youtube —")
    }
}

sealed interface VpnHealthEvent {
    data class Healthy(val report: VpnProbeReport) : VpnHealthEvent
    data class Recovering(val step: String) : VpnHealthEvent
    data class Recovered(val strategy: String, val report: VpnProbeReport) : VpnHealthEvent
    data class Failed(val report: VpnProbeReport) : VpnHealthEvent
}

/**
 * Multi-endpoint active health monitor & self-healing ladder for [SereneVpnService].
 *
 * Probes Google, GitHub, and YouTube directly *through* the live `sing-box` tunnel
 * via [VpnCoreBridge.probeUrl] (because the app's own UID is excluded from `tun0`).
 *
 * Escalation ladder when probes fail:
 * 1. `resetNetwork()` + `rebindStaleEndpoints()` (fixes stale sockets after Wi-Fi/LTE handoff)
 * 2. Switch selector `proxy` to the auto-tested group / trigger URL test
 * 3. Reload with a safe compatibility config (`mtu = 1280`, `ipv4_only`, no `fakeip`, no `anti-quic`)
 */
class VpnHealthMonitor(
    private val scope: CoroutineScope,
    private val bridge: VpnCoreBridge,
    private val activeConfigProvider: () -> String,
    private val fallbackGroupTagProvider: () -> String?,
    private val onEvent: (VpnHealthEvent) -> Unit,
) {
    private var monitorJob: Job? = null
    @Volatile
    private var screenOn: Boolean = true
    @Volatile
    private var fallbackConfigApplied: Boolean = false

    fun start() {
        stop()
        fallbackConfigApplied = false
        monitorJob = scope.launch {
            delay(INITIAL_SETTLE_MS)
            val first = runProbes()
            if (first.isHealthy) {
                onEvent(VpnHealthEvent.Healthy(first))
            } else {
                attemptSelfHeal(first)
            }

            while (isActive) {
                delay(CHECK_INTERVAL_MS)
                if (!screenOn) continue
                val report = runProbes()
                if (report.isHealthy) {
                    onEvent(VpnHealthEvent.Healthy(report))
                } else {
                    attemptSelfHeal(report)
                }
            }
        }
    }

    fun stop() {
        monitorJob?.cancel()
        monitorJob = null
    }

    fun setScreenOn(isOn: Boolean) {
        screenOn = isOn
    }

    private suspend fun attemptSelfHeal(initialReport: VpnProbeReport) {
        // Step 1: reset network + rebind stale endpoints
        onEvent(VpnHealthEvent.Recovering("reset network"))
        runCatching { bridge.rebindAndReset() }
        delay(STEP_WAIT_MS)
        val afterReset = runProbes()
        if (afterReset.isHealthy || (afterReset.isReachable && !initialReport.isReachable)) {
            onEvent(VpnHealthEvent.Recovered("network reset", afterReset))
            return
        }

        // Step 2: switch back to auto urltest group if available
        val groupTag = fallbackGroupTagProvider()
        if (!groupTag.isNullOrBlank()) {
            onEvent(VpnHealthEvent.Recovering("switching node"))
            runCatching { bridge.selectOutbound("proxy", groupTag) }
            runCatching { bridge.triggerGroupUrlTest(groupTag) }
            delay(STEP_WAIT_MS + 700L)
            val afterSwitch = runProbes()
            if (afterSwitch.isHealthy || afterSwitch.isReachable) {
                onEvent(VpnHealthEvent.Recovered("auto node", afterSwitch))
                return
            }
        }

        // Step 3: reload with safe compatibility config (MTU 1280, IPv4-only, no FakeIP, no anti-QUIC)
        if (!fallbackConfigApplied) {
            val baseConfig = activeConfigProvider()
            val safeConfig = buildSafeFallbackConfig(baseConfig)
            if (safeConfig != null && safeConfig != baseConfig) {
                onEvent(VpnHealthEvent.Recovering("safe mode (mtu 1280 / ipv4)"))
                val reloaded = bridge.start(safeConfig, -1)
                if (reloaded.isSuccess) {
                    fallbackConfigApplied = true
                    delay(STEP_WAIT_MS + 1_000L)
                    val afterSafe = runProbes()
                    if (afterSafe.isHealthy || afterSafe.isReachable) {
                        onEvent(VpnHealthEvent.Recovered("safe mode", afterSafe))
                        return
                    }
                }
            }
        }

        onEvent(VpnHealthEvent.Failed(afterReset))
    }

    private suspend fun runProbes(): VpnProbeReport = coroutineScope {
        val startedAt = System.currentTimeMillis()
        val g = async { probeOne(URL_GOOGLE) }
        val gh = async { probeOne(URL_GITHUB) }
        val yt = async { probeOne(URL_YOUTUBE) }
        val googleOk = g.await()
        val githubOk = gh.await()
        val youtubeOk = yt.await()
        VpnProbeReport(
            googleOk = googleOk,
            githubOk = githubOk,
            youtubeOk = youtubeOk,
            elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L),
        )
    }

    private suspend fun probeOne(url: String): Boolean {
        return try {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                bridge.probeUrl(url)
            } ?: false
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    companion object {
        const val URL_GOOGLE = "https://www.gstatic.com/generate_204"
        const val URL_GITHUB = "https://github.com/robots.txt"
        const val URL_YOUTUBE = "https://www.youtube.com/generate_204"

        private const val INITIAL_SETTLE_MS = 1_500L
        private const val STEP_WAIT_MS = 1_500L
        private const val PROBE_TIMEOUT_MS = 4_500L
        private const val CHECK_INTERVAL_MS = 45_000L

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Derives a maximum-compatibility `sing-box` config from an existing config JSON:
         * - Clamps TUN MTU to RFC 8200 floor `1280` (fixes black-hole fragmentation on LTE/mobile)
         * - Forces `dns.strategy = "ipv4_only"` and strips `fakeip` server/rules
         * - Removes `quic` reject rule (some networks/nodes need HTTP/3 or clean passthrough)
         */
        fun buildSafeFallbackConfig(configJson: String): String? = runCatching {
            val root = json.parseToJsonElement(configJson).jsonObject
            val patched = buildJsonObject {
                for ((key, value) in root) {
                    when (key) {
                        "dns" -> put(key, patchDns(value.jsonObject))
                        "inbounds" -> put(key, patchInbounds(value.jsonArray))
                        "route" -> put(key, patchRoute(value.jsonObject))
                        "experimental" -> put(key, patchExperimental(value.jsonObject))
                        else -> put(key, value)
                    }
                }
            }
            json.encodeToString(JsonObject.serializer(), patched)
        }.getOrNull()

        private fun patchDns(dns: JsonObject): JsonObject = buildJsonObject {
            for ((k, v) in dns) {
                when (k) {
                    "strategy" -> put(k, JsonPrimitive("ipv4_only"))
                    "servers" -> put(
                        k,
                        buildJsonArray {
                            v.jsonArray.forEach { elem ->
                                val obj = elem.jsonObject
                                if (obj["type"]?.jsonPrimitive?.content != "fakeip") {
                                    add(obj)
                                }
                            }
                        },
                    )
                    "rules" -> put(
                        k,
                        buildJsonArray {
                            v.jsonArray.forEach { elem ->
                                val obj = elem.jsonObject
                                if (obj["server"]?.jsonPrimitive?.content != "fakeip") {
                                    add(obj)
                                }
                            }
                        },
                    )
                    else -> put(k, v)
                }
            }
        }

        private fun patchInbounds(inbounds: JsonArray): JsonArray = buildJsonArray {
            inbounds.forEach { elem ->
                val obj = elem.jsonObject
                if (obj["type"]?.jsonPrimitive?.content == "tun") {
                    add(
                        buildJsonObject {
                            for ((k, v) in obj) {
                                when (k) {
                                    "mtu" -> put(k, JsonPrimitive(1280))
                                    "address" -> put(
                                        k,
                                        buildJsonArray {
                                            v.jsonArray.forEach { addr ->
                                                val s = addr.jsonPrimitive.content
                                                if (!s.contains(':')) add(addr)
                                            }
                                        },
                                    )
                                    "route_exclude_address" -> put(
                                        k,
                                        buildJsonArray {
                                            v.jsonArray.forEach { addr ->
                                                val s = addr.jsonPrimitive.content
                                                if (!s.contains(':')) add(addr)
                                            }
                                        },
                                    )
                                    else -> put(k, v)
                                }
                            }
                        },
                    )
                } else {
                    add(obj)
                }
            }
        }

        private fun patchRoute(route: JsonObject): JsonObject = buildJsonObject {
            for ((k, v) in route) {
                if (k == "rules") {
                    put(
                        k,
                        buildJsonArray {
                            v.jsonArray.forEach { elem ->
                                val obj = elem.jsonObject
                                val isQuicReject = obj["protocol"]?.jsonPrimitive?.content == "quic" &&
                                    obj["action"]?.jsonPrimitive?.content == "reject"
                                if (!isQuicReject) add(obj)
                            }
                        },
                    )
                } else {
                    put(k, v)
                }
            }
        }

        private fun patchExperimental(exp: JsonObject): JsonObject = buildJsonObject {
            for ((k, v) in exp) {
                if (k == "cache_file") {
                    put(
                        k,
                        buildJsonObject {
                            for ((ck, cv) in v.jsonObject) {
                                if (ck == "store_fakeip") put(ck, JsonPrimitive(false)) else put(ck, cv)
                            }
                        },
                    )
                } else {
                    put(k, v)
                }
            }
        }
    }
}
