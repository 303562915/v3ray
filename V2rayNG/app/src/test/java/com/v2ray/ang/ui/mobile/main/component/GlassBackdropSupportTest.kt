package com.v2ray.ang.ui.mobile.main.component

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GlassBackdropSupportTest {
    @Test
    fun keepsRenderEffectGlassUnavailableBeforeApi31() {
        assertFalse(isGlassBackdropSupported(sdkInt = 30, manufacturer = "Xiaomi", brand = "Redmi"))
    }

    @Test
    fun disablesGlassBackdropOnXiaomiFamilyAndroid17() {
        assertFalse(isGlassBackdropSupported(sdkInt = 37, manufacturer = "Xiaomi", brand = "Redmi"))
        assertFalse(isGlassBackdropSupported(sdkInt = 37, manufacturer = "Xiaomi", brand = "POCO"))
    }

    @Test
    fun keepsGlassBackdropOnOtherSupportedDevices() {
        assertTrue(isGlassBackdropSupported(sdkInt = 37, manufacturer = "Google", brand = "Pixel"))
        assertTrue(isGlassBackdropSupported(sdkInt = 36, manufacturer = "Xiaomi", brand = "Redmi"))
    }
}