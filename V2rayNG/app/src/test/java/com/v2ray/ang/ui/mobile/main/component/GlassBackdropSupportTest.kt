package com.v2ray.ang.ui.mobile.main.component

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GlassBackdropSupportTest {
    @Test
    fun enablesBackdropForApi31AndNewer() {
        assertFalse(isGlassBackdropSupported(30))
        assertTrue(isGlassBackdropSupported(31))
        assertTrue(isGlassBackdropSupported(37))
    }

    @Test
    fun keepsDashboardGlassActionOnSolidFallbackForXiaomiFamilyAndroid17() {
        assertFalse(
            isDashboardActionGlassBackdropSupported(
                sdkInt = 37,
                manufacturer = "Xiaomi",
                brand = "Redmi"
            )
        )
        assertFalse(
            isDashboardActionGlassBackdropSupported(
                sdkInt = 37,
                manufacturer = "Google",
                brand = "POCO"
            )
        )
    }

    @Test
    fun keepsDashboardGlassActionBackdropOnOtherSupportedDevices() {
        assertTrue(
            isDashboardActionGlassBackdropSupported(
                sdkInt = 36,
                manufacturer = "Xiaomi",
                brand = "Redmi"
            )
        )
        assertTrue(
            isDashboardActionGlassBackdropSupported(
                sdkInt = 37,
                manufacturer = "Google",
                brand = "Pixel"
            )
        )
    }
}
