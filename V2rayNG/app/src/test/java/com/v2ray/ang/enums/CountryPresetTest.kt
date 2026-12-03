package com.v2ray.ang.enums

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CountryPresetTest {
    @Test
    fun `matches the names and codes subscriptions actually label their profiles with`() {
        assertTrue(CountryPreset.Japan.matches("🇯🇵 日本 01"))
        assertTrue(CountryPreset.Japan.matches("JP-Tokyo-02"))
        assertTrue(CountryPreset.Japan.matches("tokyo premium"))
        assertTrue(CountryPreset.UnitedStates.matches("US 洛杉矶 03"))
        assertTrue(CountryPreset.Singapore.matches("SG-01"))
        assertTrue(CountryPreset.Germany.matches("德国 法兰克福"))
        assertTrue(CountryPreset.UnitedKingdom.matches("London | UK"))
        assertTrue(CountryPreset.Taiwan.matches("台灣 高速"))
    }

    @Test
    fun `short country codes do not match longer words`() {
        assertFalse(CountryPreset.UnitedStates.matches("Russia"))
        assertFalse(CountryPreset.UnitedStates.matches("Belarus"))
        assertFalse(CountryPreset.Germany.matches("Denmark"))
        assertFalse(CountryPreset.Singapore.matches("Osgiliath"))
    }

    @Test
    fun `ignores blank remarks and unmatched regions`() {
        assertFalse(CountryPreset.Japan.matches(null))
        assertFalse(CountryPreset.Japan.matches(""))
        assertFalse(CountryPreset.Korea.matches("somewhere else entirely"))
    }

    @Test
    fun `filter is a single case-insensitive alternation usable as a profile filter`() {
        val filter = CountryPreset.Germany.filter
        assertTrue(filter.startsWith("(?i)("))
        assertTrue(filter.endsWith(")"))
        assertTrue(Regex(filter).containsMatchIn("DE-Frankfurt"))
        assertFalse(Regex(filter).containsMatchIn("Denmark"))
    }
}
