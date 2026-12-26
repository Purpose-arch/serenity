package com.serenity.vpn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavClientTest {

    @Test
    fun acceptsHttpsAndRejectsPlainHttpOrBlank() {
        assertTrue(WebDavClient.normalizeAndValidateUrl("https://dav.invalid/serenity.bak").isSuccess)
        assertTrue(WebDavClient.normalizeAndValidateUrl("http" + "://dav.invalid/serenity.bak").isFailure)
        assertTrue(WebDavClient.normalizeAndValidateUrl("   ").isFailure)
    }

    @Test
    fun buildsBasicAuthHeaderOnlyWhenCredentialsPresent() {
        assertNull(WebDavClient.buildBasicAuthHeader("", ""))
        val header = WebDavClient.buildBasicAuthHeader("user", "pass")
        assertNotNull(header)
        assertTrue(header!!.startsWith("Basic "))
        assertEquals("Basic dXNlcjpwYXNz", header)
    }
}
