package com.serenity.vpn.core.parser

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Migrates legacy sing-box `1.8–1.11` JSON fields to strict `1.14+` format:
 * - Removes `geoip` / `geosite` rule fields and replaces them with `rule_set` tags
 *   (converting `geoip: ["private"]` to `"ip_is_private": true`).
 * - Drops deprecated TUN `gso`.
 * - Adds `domain_resolver` to DoH/DoT DNS servers referencing hostnames.
 */
object SingBoxMigrator {
    private val json = Json { prettyPrint = false; ignoreUnknownKeys = true }

    fun migrateTo114(rawJson: String): String {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull()
            ?: return rawJson
        val out = buildJsonObject {
            for ((key, value) in root) {
                when (key) {
                    "inbounds" -> put(key, if (value is JsonArray) migrateInbounds(value) else value)
                    "route" -> put(key, if (value is JsonObject) migrateRoute(value) else value)
                    "dns" -> put(key, if (value is JsonObject) migrateDns(value) else value)
                    "experimental" -> put(key, if (value is JsonObject) migrateExperimental(value) else value)
                    else -> put(key, value)
                }
            }
        }
        return json.encodeToString(JsonObject.serializer(), out)
    }

    private fun migrateInbounds(inbounds: JsonArray): JsonArray = buildJsonArray {
        for (item in inbounds) {
            if (item !is JsonObject) {
                add(item)
            } else {
                add(buildJsonObject {
                    for ((k, v) in item) {
                        if (k != "gso") put(k, v)
                    }
                })
            }
        }
    }

    private fun migrateRoute(route: JsonObject): JsonObject = buildJsonObject {
        for ((k, v) in route) {
            if (k == "rules" && v is JsonArray) {
                put("rules", migrateRouteRules(v))
            } else {
                put(k, v)
            }
        }
    }

    private fun migrateRouteRules(rules: JsonArray): JsonArray = buildJsonArray {
        for (item in rules) {
            if (item !is JsonObject) {
                add(item)
            } else {
                val newRuleSets = mutableListOf<String>()
                var hasPrivateGeoip = false
                add(buildJsonObject {
                    for ((k, v) in item) {
                        when (k) {
                            "geoip" -> extractStrings(v).forEach {
                                when (it) {
                                    "private" -> hasPrivateGeoip = true
                                    "ru" -> newRuleSets.add("russia-blocked-geoip")
                                }
                            }
                            "geosite" -> extractStrings(v).forEach {
                                if (it.contains("ru") || it == "category-ru") newRuleSets.add("russia-domains")
                            }
                            else -> put(k, v)
                        }
                    }
                    if (hasPrivateGeoip && !item.containsKey("ip_is_private")) {
                        put("ip_is_private", true)
                    }
                    if (newRuleSets.isNotEmpty()) {
                        val existing = item["rule_set"]?.let { extractStrings(it) }.orEmpty()
                        put("rule_set", buildJsonArray {
                            (existing + newRuleSets).distinct().forEach { add(JsonPrimitive(it)) }
                        })
                    }
                })
            }
        }
    }

    private fun migrateExperimental(experimental: JsonObject): JsonObject = buildJsonObject {
        for ((k, v) in experimental) {
            if (k == "cache_file" && v is JsonObject) {
                put("cache_file", buildJsonObject {
                    var hasStoreDns = false
                    for ((ck, cv) in v) {
                        when (ck) {
                            "store_rdrc" -> {
                                hasStoreDns = true
                                put("store_dns", cv)
                            }
                            "rdrc_timeout" -> Unit
                            "store_dns" -> {
                                hasStoreDns = true
                                put(ck, cv)
                            }
                            else -> put(ck, cv)
                        }
                    }
                    if (!hasStoreDns) put("store_dns", true)
                })
            } else {
                put(k, v)
            }
        }
    }

    private fun migrateDns(dns: JsonObject): JsonObject = buildJsonObject {
        for ((k, v) in dns) {
            if (k == "independent_cache") continue
            if (k == "servers" && v is JsonArray) {
                put("servers", buildJsonArray {
                    for (srv in v) {
                        if (srv !is JsonObject) {
                            add(srv)
                        } else {
                            add(buildJsonObject {
                                for ((sk, sv) in srv) put(sk, sv)
                                val addr = (srv["address"] as? JsonPrimitive)?.content.orEmpty()
                                if ((addr.startsWith("https://", ignoreCase = true) ||
                                        addr.startsWith("tls://", ignoreCase = true)) &&
                                    !srv.containsKey("domain_resolver")
                                ) {
                                    put("domain_resolver", "local-dns")
                                }
                            })
                        }
                    }
                })
            } else {
                put(k, v)
            }
        }
    }

    private fun extractStrings(el: JsonElement): List<String> = when (el) {
        is JsonArray -> el.mapNotNull { (it as? JsonPrimitive)?.content }
        is JsonPrimitive -> listOf(el.content)
        else -> emptyList()
    }
}
