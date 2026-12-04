package com.v2ray.ang.ui.compose

import androidx.compose.ui.graphics.Color
import com.v2ray.ang.ui.mobile.compose.hexLabel
import com.v2ray.ang.ui.mobile.compose.perceivedLuminance
import com.v2ray.ang.ui.mobile.compose.themeSeedPalette
import com.v2ray.ang.ui.mobile.compose.themeSeedSwatches
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ThemeAccentTest {
    /**
     * The swatch list is what the theme page draws and what `ThemeManager.seedIndex` stores, so an
     * off-by-one here would paint one colour while storing another. Index 0 is the built-in
     * palette and the rest continue from `themeSeedPalette` at 1.
     */
    @Test
    fun swatchesKeepTheStoredIndexOrder() {
        assertEquals(8, themeSeedSwatches.size)
        assertEquals(0xFF007AFF, themeSeedSwatches.first())
        assertEquals(themeSeedPalette.drop(1), themeSeedSwatches.drop(1))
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
}
