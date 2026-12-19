package com.serenity.vpn.core.parser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxMigratorTest {
    @Test
    fun migratesLegacyGeoipGeositeGsoAndAddsDomainResolver() {
        val legacy = """
            {
              "experimental": {"cache_file": {"enabled": true, "store_rdrc": true, "rdrc_timeout": "7d"}},
              "inbounds": [{"type": "tun", "tag": "tun-in", "gso": true}],
              "dns": {"independent_cache": true, "servers": [{"tag": "doh", "address": "https://1.1.1.1/dns-query"}]},
              "route": {
                "rules": [
                  {"geoip": ["ru"], "geosite": ["category-ru"], "outbound": "direct"}
                ]
              }
            }
        """.trimIndent()

        val migrated = SingBoxMigrator.migrateTo114(legacy)
        assertFalse(migrated.contains("\"gso\""))
        assertFalse(migrated.contains("\"geoip\""))
        assertFalse(migrated.contains("\"geosite\""))
        assertFalse(migrated.contains("\"store_rdrc\""))
        assertFalse(migrated.contains("\"rdrc_timeout\""))
        assertFalse(migrated.contains("\"independent_cache\""))
        assertTrue(migrated.contains("\"store_dns\":true"))
        assertTrue(migrated.contains("russia-blocked-geoip"))
        assertTrue(migrated.contains("russia-domains"))
        assertTrue(migrated.contains("\"domain_resolver\":\"local-dns\""))
    }
}
