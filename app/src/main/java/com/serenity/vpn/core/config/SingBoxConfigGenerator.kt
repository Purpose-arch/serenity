package com.serenity.vpn.core.config

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.Node
import com.serenity.vpn.core.model.RouteMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Deterministic `sing-box 1.14+` JSON generator implementing the exact Serenity spec:
 * - `mixed` TUN stack, clamped MTU (1280..1500, RFC 8200 floor)
 * - `FakeIP` with LAN, `.home.arpa` (RFC 8375), and captive-portal bypass
 * - IPv4/IPv6 private & multicast route exclusions to avoid TUN loops
 * - `sniff` (300ms) first rule, `package_name` strictly in `route.rules`
 * - Optional `anti-quic` (UDP/443 reject on routed traffic only)
 * - Zero open local SOCKS/HTTP/Clash API ports on `127.0.0.1`
 */
object SingBoxConfigGenerator {
    private val compactJson = Json { prettyPrint = false }

    const val URL_TEST_ENDPOINT = "https://www.gstatic.com/generate_204"
    const val DEFAULT_URL_TEST_INTERVAL = "5m"
    const val DEFAULT_URL_TEST_IDLE_TIMEOUT = "30m"
    const val DEFAULT_URL_TEST_TOLERANCE_MS = 150

    fun generate(
        settings: AppSettings,
        activeGroupTag: String,
        activeGroupNodes: List<Node>,
        allNodes: List<Node>,
        bypassPackages: List<String> = emptyList(),
        localRulesDir: String,
    ): String {
        val uniqueNodes = allNodes.distinctBy { it.tag }
        val uniqueGroupTags = activeGroupNodes.map { it.tag }.distinct()
        val safeMtu = settings.tunMtu.coerceIn(1280, 1500)

        val strategy = when (settings.ipv6Mode) {
            Ipv6Mode.OFF -> "ipv4_only"
            Ipv6Mode.PREFER_IPV4 -> "prefer_ipv4"
            Ipv6Mode.AUTO -> "prefer_ipv6"
            Ipv6Mode.ON -> "ipv6_only"
        }

        val root = buildJsonObject {
            putJsonObject("log") {
                put("level", "warn")
            }

            putJsonObject("experimental") {
                putJsonObject("cache_file") {
                    put("enabled", true)
                    put("path", "cache.db")
                    put("store_fakeip", settings.fakeIpEnabled)
                    put("store_rdrc", true)
                }
            }

            putJsonObject("dns") {
                put("strategy", strategy)
                putJsonArray("servers") {
                    addJsonObject {
                        put("tag", "remote-dns")
                        put("type", "https")
                        put("server", "1.1.1.1")
                        put("detour", "proxy")
                    }
                    addJsonObject {
                        put("tag", "local-dns")
                        put("type", "local")
                    }
                    if (settings.fakeIpEnabled) {
                        addJsonObject {
                            put("tag", "fakeip")
                            put("type", "fakeip")
                            put("inet4_range", "198.18.0.0/15")
                            put("inet6_range", "fc00::/18")
                        }
                    }
                }
                putJsonArray("rules") {
                    addJsonObject {
                        putJsonArray("domain_suffix") {
                            add(".local")
                            add(".lan")
                            add(".home.arpa")
                            add("localhost")
                            add("connectivitycheck.gstatic.com")
                            add("captive.apple.com")
                        }
                        put("server", "local-dns")
                    }
                    if (settings.fakeIpEnabled) {
                        addJsonObject {
                            putJsonArray("query_type") {
                                add("A")
                                add("AAAA")
                            }
                            put("server", "fakeip")
                        }
                    }
                }
                put("final", "remote-dns")
            }

            putJsonArray("inbounds") {
                addJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("interface_name", "tun0")
                    put("mtu", safeMtu)
                    put("stack", "mixed")
                    put("auto_route", true)
                    put("strict_route", true)
                    putJsonArray("address") {
                        add("172.19.0.1/30")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fdfe:dcba:9876::1/126")
                        }
                    }
                    putJsonArray("route_exclude_address") {
                        add("10.0.0.0/8")
                        add("172.16.0.0/12")
                        add("192.168.0.0/16")
                        add("169.254.0.0/16")
                        add("224.0.0.0/4")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fc00::/7")
                            add("fe80::/10")
                            add("ff00::/8")
                        }
                    }
                }
            }

            putJsonArray("outbounds") {
                addJsonObject {
                    put("type", "selector")
                    put("tag", "proxy")
                    putJsonArray("outbounds") {
                        if (uniqueGroupTags.isNotEmpty()) {
                            add(activeGroupTag)
                        }
                        uniqueNodes.forEach { add(it.tag) }
                        if (uniqueNodes.isEmpty()) add("direct")
                    }
                    put(
                        "default",
                        if (uniqueGroupTags.isNotEmpty()) {
                            activeGroupTag
                        } else {
                            uniqueNodes.firstOrNull()?.tag ?: "direct"
                        },
                    )
                }

                if (uniqueGroupTags.isNotEmpty()) {
                    addJsonObject {
                        put("type", "urltest")
                        put("tag", activeGroupTag)
                        putJsonArray("outbounds") {
                            uniqueGroupTags.forEach { add(it) }
                        }
                        put("url", URL_TEST_ENDPOINT)
                        put("interval", DEFAULT_URL_TEST_INTERVAL)
                        put("idle_timeout", DEFAULT_URL_TEST_IDLE_TIMEOUT)
                        put("tolerance", DEFAULT_URL_TEST_TOLERANCE_MS)
                        put("interrupt_exist_connections", false)
                    }
                }

                uniqueNodes.forEach { node ->
                    addJsonObject {
                        put("type", node.protocol.name.lowercase())
                        put("tag", node.tag)
                        put("server", node.server)
                        put("server_port", node.port)
                        put("connect_timeout", "5s")
                        put("tcp_keep_alive", "30s")
                        put("tcp_keep_alive_interval", "15s")
                    }
                }

                addJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                }
            }

            putJsonObject("route") {
                put("auto_detect_interface", true)
                put("default_domain_resolver", "local-dns")
                putJsonArray("rule_set") {
                    addJsonObject {
                        put("type", "local")
                        put("tag", "russia-blocked-geoip")
                        put("format", "binary")
                        put("path", "$localRulesDir/russia-blocked-geoip.srs")
                    }
                    addJsonObject {
                        put("type", "local")
                        put("tag", "antizapret")
                        put("format", "binary")
                        put("path", "$localRulesDir/antizapret.srs")
                    }
                    addJsonObject {
                        put("type", "local")
                        put("tag", "russia-domains")
                        put("format", "binary")
                        put("path", "$localRulesDir/russia-domains.srs")
                    }
                }

                putJsonArray("rules") {
                    addJsonObject {
                        put("action", "sniff")
                        put("timeout", "300ms")
                    }
                    addJsonObject {
                        put("protocol", "dns")
                        put("action", "hijack-dns")
                    }
                    addJsonObject {
                        put("ip_is_private", true)
                        put("outbound", "direct")
                    }
                    if (bypassPackages.isNotEmpty()) {
                        addJsonObject {
                            putJsonArray("package_name") {
                                bypassPackages.distinct().forEach { add(JsonPrimitive(it)) }
                            }
                            put("outbound", "direct")
                        }
                    }
                    if (settings.antiQuicEnabled && settings.routeMode != RouteMode.DIRECT) {
                        addJsonObject {
                            put("protocol", "quic")
                            put("action", "reject")
                        }
                    }
                    if (settings.routeMode == RouteMode.RULE) {
                        addJsonObject {
                            putJsonArray("rule_set") {
                                add("russia-blocked-geoip")
                                add("antizapret")
                            }
                            put("outbound", "proxy")
                        }
                        addJsonObject {
                            putJsonArray("rule_set") {
                                add("russia-domains")
                            }
                            put("outbound", "direct")
                        }
                    }
                }

                put(
                    "final",
                    when (settings.routeMode) {
                        RouteMode.GLOBAL -> "proxy"
                        RouteMode.RULE -> "proxy"
                        RouteMode.DIRECT -> "direct"
                    },
                )
            }
        }
        return compactJson.encodeToString(JsonObject.serializer(), root)
    }
}
