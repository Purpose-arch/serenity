package com.serenity.vpn.core.parser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingBoxMigratorTest {
    @Test
    fun migratesLegacyGeoipGeositeGsoAndAddsDomainResolver() {
        val legacy = """
            {
              "inbounds": [{"type": "tun", "tag": "tun-in", "gso": true}],
              "dns": {"servers": [{"tag": "doh", "address": "https://1.1.1.1/dns-query"}]},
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
        assertTrue(migrated.contains("russia-blocked-geoip"))
        assertTrue(migrated.contains("russia-domains"))
        assertTrue(migrated.contains("\"domain_resolver\":\"local-dns\""))
    }
}
