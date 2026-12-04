package com.v2ray.ang.ui.compose

import androidx.compose.ui.graphics.Color
import com.v2ray.ang.ui.mobile.compose.hexLabel
import com.v2ray.ang.ui.mobile.compose.isNightAt
import com.v2ray.ang.ui.mobile.compose.perceivedLuminance
import com.v2ray.ang.ui.mobile.compose.themeSeedSwatches
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThemeAccentTest {
    /**
     * The swatch list is what the theme page draws and what `ThemeManager.seedIndex` stores, so an
     * off-by-one here would paint one colour while storing another. Index 0 is the built-in
     * palette; 1–7 are the hues the app always offered and must keep their stored index so an
     * existing choice does not jump.
     */
    @Test
    fun swatchesKeepTheStoredIndexOrder() {
        assertEquals(12, themeSeedSwatches.size)
        assertEquals(0xFF007AFF, themeSeedSwatches.first())
        assertEquals(0xFFCB30E0, themeSeedSwatches[1])
        assertEquals(0xFFFF2D55, themeSeedSwatches[2])
        assertEquals(0xFFFF383C, themeSeedSwatches[3])
        assertEquals(0xFFFF8D28, themeSeedSwatches[4])
        assertEquals(0xFFFFCC00, themeSeedSwatches[5])
        assertEquals(0xFF34C759, themeSeedSwatches[6])
        assertEquals(0xFF8E8E93, themeSeedSwatches[7])
    }

    @Test
    fun hexLabelPadsToSixDigits() {
        assertEquals("#007AFF", Color(0xFF007AFF).hexLabel())
        assertEquals("#000000", Color.Black.hexLabel())
        assertEquals("#34C759", Color(0xFF34C759).hexLabel())
    }

    @Test
    fun luminanceSeparatesBrightFillsFromDarkOnes() {
        assertTrue(Color(0xFFFFCC00).perceivedLuminance() > 0.45f)
        assertTrue(Color(0xFF007AFF).perceivedLuminance() < 0.45f)
    }

    @Test
    fun autoThemeIsDarkOnlyBetweenEveningAndMorning() {
        assertTrue(isNightAt(19))
        assertTrue(isNightAt(23))
        assertTrue(isNightAt(0))
        assertTrue(isNightAt(6))
        assertFalse(isNightAt(7))
        assertFalse(isNightAt(12))
        assertFalse(isNightAt(18))
    }
}
