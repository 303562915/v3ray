package com.v2ray.ang.handler

import com.v2ray.ang.enums.IpQuality
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RemoteEndpointInfoTest {
    @Test
    fun unavailableQualityLookupKeepsGeoPurityEstimate() {
        val geo = SpeedtestManager.RemoteEndpointInfo(
            country = "US",
            ipAddress = "203.0.113.4",
            quality = IpQuality.Residential,
            organization = "Example ISP",
            purity = 72,
        )

        val result = geo.withQualityRefinement(null)

        assertEquals(IpQuality.Residential, result.quality)
        assertEquals("Example ISP", result.organization)
        assertEquals(72, result.purity)
        assertTrue(result.qualityChecked)
    }

    @Test
    fun successfulQualityLookupOverridesGeoEstimate() {
        val geo = SpeedtestManager.RemoteEndpointInfo(
            country = "US",
            ipAddress = "203.0.113.4",
            quality = IpQuality.Residential,
            organization = "Example ISP",
            purity = 72,
        )
        val refined = SpeedtestManager.RemoteEndpointInfo(
            country = null,
            ipAddress = "203.0.113.4",
            quality = IpQuality.Datacenter,
            organization = "Example Hosting",
            purity = 24,
        )

        val result = geo.withQualityRefinement(refined)

        assertEquals(IpQuality.Datacenter, result.quality)
        assertEquals("Example Hosting", result.organization)
        assertEquals(24, result.purity)
        assertTrue(result.qualityChecked)
    }
}
