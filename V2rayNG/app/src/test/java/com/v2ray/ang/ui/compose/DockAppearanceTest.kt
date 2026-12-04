package com.v2ray.ang.ui.compose

import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DockAppearanceTest {
    /**
     * Both settings are stored as strings, and an install that has never written them hands the
     * reader null. The dock falls back to the capsule (not the docked bar) and to the standard
     * glass, because glass is the look this app is about.
     */
    @Test
    fun missingValuesFallBackToTheShippedLook() {
        assertEquals(DockStyle.FLOATING, DockStyle.ofStored(null))
        assertEquals(LiquidGlass.STANDARD, LiquidGlass.ofStored(null))
    }

    @Test
    fun storedValuesRoundTrip() {
        assertEquals(DockStyle.DOCKED, DockStyle.ofStored("docked"))
        assertEquals(LiquidGlass.STANDARD, LiquidGlass.ofStored("standard"))
        assertEquals(LiquidGlass.ULTRA, LiquidGlass.ofStored("ultra"))
        assertEquals(LiquidGlass.NONE, LiquidGlass.ofStored("none"))
    }

    @Test
    fun unknownValuesDoNotCrash() {
        assertEquals(DockStyle.FLOATING, DockStyle.ofStored("sideways"))
        assertEquals(LiquidGlass.STANDARD, LiquidGlass.ofStored("very glassy"))
    }

    /** The switch this setting replaced: on meant glass, and glass now means the standard step. */
    @Test
    fun theLegacySwitchMapsOntoTwoSteps() {
        assertEquals(LiquidGlass.STANDARD, LiquidGlass.fromLegacySwitch(true))
        assertEquals(LiquidGlass.NONE, LiquidGlass.fromLegacySwitch(false))
    }

    @Test
    fun onlyTheOffStepSkipsTheBackdrop() {
        assertFalse(LiquidGlass.NONE.isGlass)
        assertTrue(LiquidGlass.STANDARD.isGlass)
        assertTrue(LiquidGlass.ULTRA.isGlass)
    }

    @Test
    fun ultraIsThickerThanStandardOnBothRadii() {
        assertTrue(LiquidGlass.ULTRA.blur > LiquidGlass.STANDARD.blur)
        assertTrue(LiquidGlass.ULTRA.lens > LiquidGlass.STANDARD.lens)
        assertEquals(0f, LiquidGlass.NONE.blur.value, 0f)
        assertEquals(0f, LiquidGlass.NONE.lens.value, 0f)
    }
}
