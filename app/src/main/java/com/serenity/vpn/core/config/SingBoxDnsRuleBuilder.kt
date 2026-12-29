package com.serenity.vpn.core.config

import com.serenity.vpn.core.model.AppSettings
import com.serenity.vpn.core.model.Ipv6Mode
import com.serenity.vpn.core.model.RouteMode
import com.serenity.vpn.core.model.TunStack
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Builds the `dns`, `inbounds`, and `route` sections of a `sing-box` JSON configuration.
 */
internal object SingBoxDnsRuleBuilder {
    fun JsonObjectBuilder.writeDnsSection(
        settings: AppSettings,
        strategy: String,
        useFakeIp: Boolean,
        hasRussiaDomains: Boolean,
    ) {
        putJsonObject("dns") {
            put("strategy", strategy)
            put("timeout", "5s")
            put("cache_capacity", 4096)
            putJsonObject("optimistic") {
                put("enabled", true)
                put("timeout", "3d")
            }
            putJsonArray("servers") {
                addJsonObject {
                    put("tag", "remote-dns")
                    put("type", "https")
                    put("server", "1.1.1.1")
                    put("server_port", 443)
                    put("path", "/dns-query")
                    put("detour", "proxy")
                }
                addJsonObject {
                    put("tag", "local-dns")
                    put("type", "local")
                }
                if (useFakeIp) {
                    addJsonObject {
                        put("tag", "fakeip")
                        put("type", "fakeip")
                        put("inet4_range", "198.18.0.0/15")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            put("inet6_range", "2001:2::/48")
                        }
                    }
                }
            }
            putJsonArray("rules") {
                addJsonObject {
                    putJsonArray("domain_suffix") {
                        add(".local")
                        add(".lan")
                        add(".home.arpa")
                        add(".in-addr.arpa")
                        add(".ip6.arpa")
                        add("localhost")
                        add("connectivitycheck.gstatic.com")
                        add("captive.apple.com")
                    }
                    put("server", "local-dns")
                }
                if (settings.routeMode == RouteMode.RULE) {
                    if (hasRussiaDomains) {
                        addJsonObject {
                            putJsonArray("rule_set") {
                                add("russia-domains")
                            }
                            put("server", "local-dns")
                        }
                    } else {
                        addJsonObject {
                            putJsonArray("domain_suffix") {
                                add(".ru")
                                add(".su")
                                add(".xn--p1ai")
                            }
                            put("server", "local-dns")
                        }
                    }
                }
                if (useFakeIp) {
                    addJsonObject {
                        putJsonArray("query_type") {
                            add("A")
                            if (settings.ipv6Mode != Ipv6Mode.OFF) {
                                add("AAAA")
                            }
                        }
                        put("server", "fakeip")
                    }
                    addJsonObject {
                        putJsonArray("query_type") {
                            add("HTTPS")
                            add("SVCB")
                        }
                        put("action", "predefined")
                        put("rcode", "NOERROR")
                    }
                }
            }
            put("final", if (settings.routeMode == RouteMode.DIRECT) "local-dns" else "remote-dns")
        }
    }

    fun JsonObjectBuilder.writeInboundsSection(
        settings: AppSettings,
        safeMtu: Int,
        useSingBox115Stack: Boolean = false,
        useHevSocks5Inbound: Boolean = false,
        hevSocks5Port: Int = 10808,
    ) {
        val stackValue = when (settings.tunStack) {
            TunStack.AUTO -> if (useSingBox115Stack) null else "gvisor"
            TunStack.SYSTEM -> "system"
            TunStack.MIXED -> "mixed"
            TunStack.GVISOR -> "gvisor"
        }
        putJsonArray("inbounds") {
            if (useHevSocks5Inbound) {
                addJsonObject {
                    put("type", "socks")
                    put("tag", "hev-socks-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", hevSocks5Port.coerceIn(1024, 65535))
                }
            } else {
                addJsonObject {
                    put("type", "tun")
                    put("tag", "tun-in")
                    put("mtu", safeMtu)
                    if (stackValue != null) {
                        put("stack", stackValue)
                    }
                    put("auto_route", true)
                    put("strict_route", settings.strictRouteEnabled)
                    if (settings.endpointIndependentNat) {
                        put("endpoint_independent_nat", true)
                    }
                    putJsonArray("address") {
                        add("172.19.0.1/30")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fdfe:dcba:9876::1/126")
                        }
                    }
                    putJsonArray("route_exclude_address") {
                        add("10.0.0.0/8")
                        add("192.168.0.0/16")
                        add("169.254.0.0/16")
                        add("224.0.0.0/4")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fe80::/10")
                            add("ff00::/8")
                        }
                    }
                }
            }
            if (settings.lanSharingEnabled &&
                settings.lanSharingUser.isNotBlank() &&
                settings.lanSharingPassword.isNotBlank()
            ) {
                val safePort = LanSharingHelper.resolveEffectivePort(
                    requestedPort = settings.lanSharingPort,
                    hevTunnelEnabled = useHevSocks5Inbound,
                    hevSocks5Port = hevSocks5Port,
                )
                addJsonObject {
                    put("type", "socks")
                    put("tag", "lan-socks-in")
                    put("listen", "0.0.0.0")
                    put("listen_port", safePort)
                    putJsonArray("users") {
                        addJsonObject {
                            put("username", settings.lanSharingUser)
                            put("password", settings.lanSharingPassword)
                        }
                    }
                }
            }
        }
    }

    fun JsonObjectBuilder.writeRouteSection(
        settings: AppSettings,
        localRulesDir: String,
        hasBlockedGeoip: Boolean,
        hasAntizapret: Boolean,
        hasRussiaDomains: Boolean,
        cleanBypassPackages: List<String>,
    ) {
        val hasAnyRuleSet = hasBlockedGeoip || hasAntizapret || hasRussiaDomains
        putJsonObject("route") {
            put("auto_detect_interface", true)
            put("default_domain_resolver", "local-dns")
            if (hasAnyRuleSet) {
                putJsonArray("rule_set") {
                    if (hasBlockedGeoip) {
                        addJsonObject {
                            put("type", "local")
                            put("tag", "russia-blocked-geoip")
                            put("format", "binary")
                            put("path", "$localRulesDir/russia-blocked-geoip.srs")
                        }
                    }
                    if (hasAntizapret) {
                        addJsonObject {
                            put("type", "local")
                            put("tag", "antizapret")
                            put("format", "binary")
                            put("path", "$localRulesDir/antizapret.srs")
                        }
                    }
                    if (hasRussiaDomains) {
                        addJsonObject {
                            put("type", "local")
                            put("tag", "russia-domains")
                            put("format", "binary")
                            put("path", "$localRulesDir/russia-domains.srs")
                        }
                    }
                }
            }

            putJsonArray("rules") {
                addJsonObject {
                    put("action", "sniff")
                    put("timeout", "150ms")
                }
                addJsonObject {
                    put("protocol", "dns")
                    put("action", "hijack-dns")
                }
                addJsonObject {
                    put("port", 53)
                    put("action", "hijack-dns")
                }
                addJsonObject {
                    putJsonArray("ip_cidr") {
                        add("172.19.0.1/30")
                        if (settings.ipv6Mode != Ipv6Mode.OFF) {
                            add("fdfe:dcba:9876::1/126")
                        }
                    }
                    put("action", "reject")
                }
                addJsonObject {
                    put("ip_is_private", true)
                    put("outbound", "direct")
                }
                val sortedCustomRules = com.serenity.vpn.core.rules.CustomRouteRuleEngine.sortByPriority(settings.customRouteRules)
                for (rule in sortedCustomRules) {
                    addJsonObject {
                        when (rule.matchType) {
                            com.serenity.vpn.core.model.RouteRuleMatchType.DOMAIN ->
                                putJsonArray("domain") { add(rule.value) }
                            com.serenity.vpn.core.model.RouteRuleMatchType.DOMAIN_SUFFIX ->
                                putJsonArray("domain_suffix") { add(rule.value) }
                            com.serenity.vpn.core.model.RouteRuleMatchType.DOMAIN_KEYWORD ->
                                putJsonArray("domain_keyword") { add(rule.value) }
                            com.serenity.vpn.core.model.RouteRuleMatchType.IP_CIDR ->
                                putJsonArray("ip_cidr") { add(rule.value) }
                            com.serenity.vpn.core.model.RouteRuleMatchType.PACKAGE_NAME ->
                                putJsonArray("package_name") { add(rule.value) }
                        }
                        when (rule.action) {
                            com.serenity.vpn.core.model.RouteRuleAction.BLOCK -> put("action", "reject")
                            com.serenity.vpn.core.model.RouteRuleAction.DIRECT -> put("outbound", "direct")
                            com.serenity.vpn.core.model.RouteRuleAction.PROXY -> put("outbound", "proxy")
                        }
                    }
                }
                if (settings.perAppMode == com.serenity.vpn.core.model.PerAppMode.BYPASS && cleanBypassPackages.isNotEmpty()) {
                    addJsonObject {
                        putJsonArray("package_name") {
                            cleanBypassPackages.forEach { add(it) }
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
                    if (hasBlockedGeoip || hasAntizapret) {
                        addJsonObject {
                            putJsonArray("rule_set") {
                                if (hasBlockedGeoip) add("russia-blocked-geoip")
                                if (hasAntizapret) add("antizapret")
                            }
                            put("outbound", "proxy")
                        }
                    }
                    if (hasRussiaDomains) {
                        addJsonObject {
                            putJsonArray("rule_set") {
                                add("russia-domains")
                            }
                            put("outbound", "direct")
                        }
                    } else {
                        addJsonObject {
                            putJsonArray("domain_suffix") {
                                add(".ru")
                                add(".su")
                                add(".xn--p1ai")
                            }
                            put("outbound", "direct")
                        }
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
}
