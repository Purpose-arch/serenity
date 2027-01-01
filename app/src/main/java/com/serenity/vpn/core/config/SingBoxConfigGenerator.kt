package com.serenity.vpn.core.config

import com.serenity.vpn.core.config.SingBoxDnsRuleBuilder.writeDnsSection
import com.serenity.vpn.core.config.SingBoxDnsRuleBuilder.writeInboundsSection
import com.serenity.vpn.core.config.SingBoxDnsRuleBuilder.writeRouteSection
import com.serenity.vpn.core.config.SingBoxOutboundBuilder.SUPPORTED_OUTBOUND_PROTOCOLS
import com.serenity.vpn.core.config.SingBoxOutboundBuilder.writeNodeOutbound
import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.rules.RuleSetValidator
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Deterministic `sing-box 1.14+` JSON generator:
 * - Full protocol outbounds (`vless`, `vmess`, `trojan`, `shadowsocks`, `hysteria2`, `tuic`)
 *   with TLS, Reality (defaulting uTLS to `firefox`), optional TLS fragmentation, WS/gRPC/HTTPUpgrade/HTTP/XHTTP transports
 * - Skips legacy `wireguard` outbounds (removed in sing-box 1.14) so one WG link never breaks
 *   the whole subscription config
 * - Userspace `gvisor` TUN stack for universal Android kernel compatibility
 * - Safe FakeIP (disabled in DIRECT mode), private/LAN/captive-portal bypass, no IP in TLS SNI
 * - `auto_detect_interface` + `default_domain_resolver: local-dns` to prevent TUN loops
 * - Zero open local SOCKS/HTTP/Clash API ports
 */
object SingBoxConfigGenerator {
    private val compactJson = Json { prettyPrint = false }

    const val URL_TEST_ENDPOINT = "https://www.gstatic.com/generate_204"
    const val DEFAULT_URL_TEST_INTERVAL = "5m"
    const val DEFAULT_URL_TEST_IDLE_TIMEOUT = "30m"
    // Use 1ms (not 0): sing-box treats 0/empty tolerance as the 50ms default.
    const val DEFAULT_URL_TEST_TOLERANCE_MS = 1

    /**
     * Deterministically maps each supported node's `nodeId` to a collision-free outbound tag.
     * Ensures nodes sharing the same display name across subscriptions are never dropped
     * and that live `selectOutbound` calls always reference the exact running config tag.
     */
    fun resolveOutboundTags(
        allNodes: List<Node>,
        activeGroupTag: String,
        extraReservedTags: Set<String> = emptySet(),
    ): Map<String, String> {
        val uniqueNodes = allNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val reservedTags = hashSetOf(
            "proxy",
            "direct",
            "block",
            "dns",
            "tun-in",
            "hev-socks-in",
            "lan-socks-in",
            "remote-dns",
            "local-dns",
            "fakeip",
            activeGroupTag,
        ).apply {
            extraReservedTags.filter { it.isNotBlank() }.forEach(::add)
        }
        val tagMap = LinkedHashMap<String, String>(uniqueNodes.size)
        val usedTags = HashSet<String>(reservedTags)
        for (node in uniqueNodes) {
            val safeTag = if (node.tag !in reservedTags && usedTags.add(node.tag)) {
                node.tag
            } else {
                var suffix = 2
                var candidate = "${node.tag}_$suffix"
                while (!usedTags.add(candidate)) {
                    suffix++
                    candidate = "${node.tag}_$suffix"
                }
                candidate
            }
            tagMap[node.nodeId] = safeTag
        }
        return tagMap
    }

    /**
     * Resolves a safe `detour` outbound tag for [activeRule] if its `chainDetourGroupId`
     * points to an existing group without introducing a cycle (DAG check).
     */
    fun resolveGroupDetourTag(
        activeRule: com.serenity.vpn.core.model.NodeGroupRule?,
        allGroups: List<com.serenity.vpn.core.model.NodeGroupRule>,
    ): String? {
        val detourId = activeRule?.chainDetourGroupId?.takeIf { it.isNotBlank() } ?: return null
        if (detourId == activeRule.id) return null
        if (allGroups.none { it.id == detourId }) return null
        if (!com.serenity.vpn.core.subgroup.ProxyChainValidator.isAcyclic(allGroups)) return null
        return detourId
    }

    fun generate(
        settings: AppSettings,
        activeGroupTag: String,
        activeGroupNodes: List<Node>,
        allNodes: List<Node>,
        bypassPackages: List<String> = emptyList(),
        localRulesDir: String,
        preferredDefaultTag: String? = null,
        urlTestIntervalMinutes: Int = 5,
        urlTestToleranceMs: Int = DEFAULT_URL_TEST_TOLERANCE_MS,
        includeOnlyActiveGroup: Boolean = false,
        useSingBox115TlsFragment: Boolean = false,
        useSingBox115Stack: Boolean = false,
        groupDetourTag: String? = null,
        clashApiSocketPath: String? = null,
        includeClashApi: Boolean = false,
        useHevSocks5Inbound: Boolean = false,
        hevSocks5Port: Int = 10808,
    ): String {
        val sourceNodes = if (includeOnlyActiveGroup && activeGroupNodes.isNotEmpty()) {
            val manualMatch = preferredDefaultTag?.let { pref ->
                allNodes.firstOrNull { it.tag == pref || it.nodeId == pref }
            }
            (activeGroupNodes + listOfNotNull(manualMatch)).distinctBy { it.nodeId }
        } else {
            allNodes
        }
        val uniqueNodes = sourceNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val tagMap = resolveOutboundTags(uniqueNodes, activeGroupTag)
        val groupCandidates = activeGroupNodes
            .filter { it.protocol in SUPPORTED_OUTBOUND_PROTOCOLS }
            .distinctBy { it.nodeId }
        val nonDeadCandidates = groupCandidates.filter { it.latencyMs == null || it.latencyMs > 0 }
        val orderedGroupCandidates = (if (nonDeadCandidates.isNotEmpty()) nonDeadCandidates else groupCandidates)
            .sortedBy { node ->
                val ms = node.latencyMs
                when {
                    ms != null && ms > 0 -> ms
                    ms == null -> Int.MAX_VALUE - 1
                    else -> Int.MAX_VALUE
                }
            }
        val uniqueGroupTags = orderedGroupCandidates
            .mapNotNull { tagMap[it.nodeId] }
            .distinct()
        val emittedOutboundTags = buildSet {
            add("proxy")
            add("direct")
            if (uniqueGroupTags.isNotEmpty()) add(activeGroupTag)
            addAll(tagMap.values)
        }
        // Only apply detour when a matching outbound actually exists in this config to avoid
        // sing-box rejecting startup with "detour outbound not found".
        val effectiveDetourTag = groupDetourTag
            ?.takeIf { it.isNotBlank() && it != activeGroupTag && it != "proxy" && it in emittedOutboundTags }
        val safeMtu = settings.tunMtu.coerceIn(1280, 1500)
        val useFakeIp = settings.fakeIpEnabled && settings.routeMode != RouteMode.DIRECT
        val hasBlockedGeoip = localRulesDir.isNotBlank() &&
            RuleSetValidator.isValidSrsFile(File(localRulesDir, "russia-blocked-geoip.srs"))
        val hasAntizapret = localRulesDir.isNotBlank() &&
            RuleSetValidator.isValidSrsFile(File(localRulesDir, "antizapret.srs"))
        val hasRussiaDomains = localRulesDir.isNotBlank() &&
            RuleSetValidator.isValidSrsFile(File(localRulesDir, "russia-domains.srs"))
        val cleanBypassPackages = bypassPackages.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val preferredMapped = preferredDefaultTag?.let { pref ->
            uniqueNodes.firstOrNull { it.tag == pref || it.nodeId == pref }?.let { tagMap[it.nodeId] }
        }
        val defaultTag = when {
            preferredMapped != null -> preferredMapped
            uniqueGroupTags.isNotEmpty() -> activeGroupTag
            else -> uniqueNodes.firstOrNull()?.let { tagMap[it.nodeId] } ?: "direct"
        }

        val strategy = when (settings.ipv6Mode) {
            Ipv6Mode.OFF -> "ipv4_only"
            Ipv6Mode.PREFER_IPV4 -> "prefer_ipv4"
            Ipv6Mode.AUTO -> "prefer_ipv6"
            Ipv6Mode.ON -> "ipv6_only"
        }

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "info")
            }

            putJsonObject("experimental") {
                putJsonObject("cache_file") {
                    put("enabled", true)
                    put("path", "cache.db")
                    put("store_fakeip", useFakeIp)
                    put("store_dns", true)
                }
                if (includeClashApi && settings.diagnosticsApiEnabled && !clashApiSocketPath.isNullOrBlank()) {
                    putJsonObject("clash_api") {
                        put("external_controller", "unix:$clashApiSocketPath")
                    }
                }
            }

            writeDnsSection(
                settings = settings,
                strategy = strategy,
                useFakeIp = useFakeIp,
                hasRussiaDomains = hasRussiaDomains,
            )

            writeInboundsSection(
                settings = settings,
                safeMtu = safeMtu,
                useSingBox115Stack = useSingBox115Stack,
                useHevSocks5Inbound = useHevSocks5Inbound,
                hevSocks5Port = hevSocks5Port,
            )

            putJsonArray("outbounds") {
                addJsonObject {
                    put("type", "selector")
                    put("tag", "proxy")
                    putJsonArray("outbounds") {
                        if (uniqueGroupTags.isNotEmpty()) {
                            add(activeGroupTag)
                        }
                        uniqueNodes.forEach { add(tagMap[it.nodeId] ?: it.tag) }
                        if (uniqueNodes.isEmpty()) add("direct")
                    }
                    put("default", defaultTag)
                }

                if (uniqueGroupTags.isNotEmpty()) {
                    val safeInterval = "${urlTestIntervalMinutes.coerceIn(1, 1440)}m"
                    val safeTolerance = urlTestToleranceMs.coerceIn(1, 5000)
                    addJsonObject {
                        put("type", "urltest")
                        put("tag", activeGroupTag)
                        putJsonArray("outbounds") {
                            uniqueGroupTags.forEach { add(it) }
                        }
                        put("url", URL_TEST_ENDPOINT)
                        put("interval", safeInterval)
                        put("idle_timeout", DEFAULT_URL_TEST_IDLE_TIMEOUT)
                        put("tolerance", safeTolerance)
                        put("interrupt_exist_connections", false)
                    }
                }

                uniqueNodes.forEach { node ->
                    val resolvedTag = tagMap[node.nodeId] ?: node.tag
                    addJsonObject {
                        writeNodeOutbound(
                            node = node,
                            outboundTag = resolvedTag,
                            tlsFragment = settings.tlsFragmentEnabled,
                            useSingBox115TlsFragment = useSingBox115TlsFragment,
                            detourTag = effectiveDetourTag?.takeIf { it != resolvedTag },
                        )
                    }
                }

                addJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                }
            }

            writeRouteSection(
                settings = settings,
                localRulesDir = localRulesDir,
                hasBlockedGeoip = hasBlockedGeoip,
                hasAntizapret = hasAntizapret,
                hasRussiaDomains = hasRussiaDomains,
                cleanBypassPackages = cleanBypassPackages,
            )
        }
        return compactJson.encodeToString(JsonObject.serializer(), root)
    }
}
