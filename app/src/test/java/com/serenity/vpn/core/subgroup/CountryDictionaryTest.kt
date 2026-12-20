package com.serenity.vpn.core.subgroup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CountryDictionaryTest {

    @Test
    fun detectCountryCode_fromUnicodeFlags() {
        assertEquals("DE", CountryDictionary.detectCountryCode("🇩🇪 Germany Fast"))
        assertEquals("NL", CountryDictionary.detectCountryCode("🇳🇱"))
        assertEquals("US", CountryDictionary.detectCountryCode("Server 🇺🇸 NYC"))
        assertEquals("JP", CountryDictionary.detectCountryCode("🇯🇵 Tokyo #1"))
    }

    @Test
    fun detectCountryCode_avoidsSubstringFalsePositives() {
        assertNull(CountryDictionary.detectCountryCode("forum group route"))
        assertNull(CountryDictionary.detectCountryCode("usage reusable sausage"))
        assertNull(CountryDictionary.detectCountryCode(""))
        assertNull(CountryDictionary.detectCountryCode("   "))
    }

    @Test
    fun detectCountryCode_veryLongNameAndAliases() {
        val longPrefix = "fast-node-".repeat(40)
        assertEquals("FI", CountryDictionary.detectCountryCode("$longPrefix Helsinki 01"))
        assertEquals("RU", CountryDictionary.detectCountryCode("Москва основной"))
        assertEquals("GB", CountryDictionary.detectCountryCode("London Edge"))
    }

    @Test
    fun matchesCountry_respectsIsoAndName() {
        assertTrue(CountryDictionary.matchesCountry("de", "unknown name", "DE"))
        assertTrue(CountryDictionary.matchesCountry(null, "🇫🇷 Paris", "FR"))
        assertFalse(CountryDictionary.matchesCountry(null, "forum", "RU"))
    }
}
