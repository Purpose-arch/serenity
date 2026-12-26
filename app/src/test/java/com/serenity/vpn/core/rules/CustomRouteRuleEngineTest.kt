package com.serenity.vpn.core.rules

import com.serenity.vpn.core.model.RouteRuleAction
import com.serenity.vpn.core.model.RouteRuleMatchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomRouteRuleEngineTest {
    @Test
    fun validatesCidrAndBlocksSsrfUrls() {
        assertTrue(CustomRouteRuleEngine.isValidCidr("1.2.3.0/24"))
        assertTrue(CustomRouteRuleEngine.isValidCidr("2001:db8::/32"))
        assertFalse(CustomRouteRuleEngine.isValidCidr("999.0.0.1/24"))
        assertFalse(CustomRouteRuleEngine.isValidCidr("1.2.3.4/33"))

        val http = "http" + "://"
        val https = "https" + "://"
        val file = "file" + "://"
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${http}127.0.0.1/r.srs"))
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${http}192.168.1.1/r.srs"))
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${http}10.0.0.1/r.srs"))
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${http}169.254.169.254/latest"))
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${http}localhost/r.srs"))
        assertFalse(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${file}/etc/passwd"))
        assertTrue(CustomRouteRuleEngine.isSafeRemoteRuleSetUrl("${https}cdn.invalid/rules/custom.srs"))
    }

    @Test
    fun parsesClashYamlRulesAndPrioritizesBlockFirst() {
        val yaml = """
            rules:
              - DOMAIN-SUFFIX,ru,DIRECT
              - DOMAIN,ads.invalid,REJECT
              - DOMAIN-KEYWORD,stream,PROXY
              - IP-CIDR,198.51.100.0/24,PROXY
        """.trimIndent()
        val parsed = CustomRouteRuleEngine.parseClashRules(yaml)
        assertEquals(4, parsed.size)
        val sorted = CustomRouteRuleEngine.sortByPriority(parsed)
        assertEquals(RouteRuleAction.BLOCK, sorted[0].action)
        assertEquals(RouteRuleMatchType.DOMAIN, sorted[0].matchType)
        assertEquals(RouteRuleAction.DIRECT, sorted[1].action)
        assertEquals(RouteRuleAction.PROXY, sorted[2].action)
    }
}
