package com.serenity.vpn.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibboxVersionPolicyTest {
    @Test
    fun parsesMajorMinorFromForkAndUpstreamTags() {
        assertEquals(1 to 14, LibboxVersionPolicy.parseMajorMinor("v1.14.9-lx.56"))
        assertEquals(1 to 14, LibboxVersionPolicy.parseMajorMinor("1.14.11"))
        assertEquals(1 to 15, LibboxVersionPolicy.parseMajorMinor("v1.15.0-lx.1-rc.9"))
        assertEquals(1 to 15, LibboxVersionPolicy.parseMajorMinor("v1.15.0-beta.6"))
        assertEquals(2 to 0, LibboxVersionPolicy.parseMajorMinor("v2.0.0-lx.1"))
        assertNull(LibboxVersionPolicy.parseMajorMinor(""))
        assertNull(LibboxVersionPolicy.parseMajorMinor("unknown"))
        assertNull(LibboxVersionPolicy.parseMajorMinor(null))
    }

    @Test
    fun gatesSingBox115FeaturesCorrectly() {
        assertFalse(LibboxVersionPolicy.isSingBox115OrNewer("v1.14.9-lx.56"))
        assertFalse(LibboxVersionPolicy.isSingBox115OrNewer("v1.14.11"))
        assertFalse(LibboxVersionPolicy.isSingBox115OrNewer("unknown"))
        assertFalse(LibboxVersionPolicy.isSingBox115OrNewer(null))

        assertTrue(LibboxVersionPolicy.isSingBox115OrNewer("v1.15.0-lx.1-rc.9"))
        assertTrue(LibboxVersionPolicy.isSingBox115OrNewer("v1.15.0-lx.1"))
        assertTrue(LibboxVersionPolicy.isSingBox115OrNewer("1.15.2"))
        assertTrue(LibboxVersionPolicy.isSingBox115OrNewer("v1.16.0-lx.1"))
        assertTrue(LibboxVersionPolicy.isSingBox115OrNewer("v2.0.0"))
    }
}
