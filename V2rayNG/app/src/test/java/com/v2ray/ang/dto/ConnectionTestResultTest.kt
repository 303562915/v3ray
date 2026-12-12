package com.v2ray.ang.dto

import com.v2ray.ang.enums.IpQuality
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConnectionTestResultTest {
    @Test
    fun geoArrivingBeforeDelayKeepsTheAddressVisibleWhenDelayCompletes() {
        val geo = ConnectionTestResult(
            delayMillis = -1,
            country = "US",
            ipAddress = "203.0.113.4",
            delayComplete = false,
        )

        val result = ConnectionTestResult(delayMillis = 124).mergePartialUpdate(geo)

        assertEquals(124L, result.delayMillis)
        assertEquals("US", result.country)
        assertEquals("203.0.113.4", result.ipAddress)
        assertTrue(result.delayComplete)
    }

    @Test
    fun qualityArrivingBeforeDelayKeepsPurityWhenDelayCompletes() {
        val refined = ConnectionTestResult(
            delayMillis = -1,
            ipQuality = IpQuality.Residential,
            ipPurity = 92,
            ipQualityChecked = true,
            delayComplete = false,
        )

        val result = ConnectionTestResult(delayMillis = 88).mergePartialUpdate(refined)

        assertEquals(88L, result.delayMillis)
        assertEquals(IpQuality.Residential, result.ipQuality)
        assertEquals(92, result.ipPurity)
        assertTrue(result.ipQualityChecked)
    }

    @Test
    fun geoArrivingAfterDelayDoesNotResetTheCompletedProbe() {
        val delay = ConnectionTestResult(delayMillis = 75, errorMessage = "")
        val geo = ConnectionTestResult(
            delayMillis = -1,
            country = "JP",
            ipAddress = "198.51.100.2",
            delayComplete = false,
        )

        val result = geo.mergePartialUpdate(delay)

        assertEquals(75L, result.delayMillis)
        assertEquals("JP", result.country)
        assertEquals("198.51.100.2", result.ipAddress)
        assertTrue(result.delayComplete)
        assertFalse(result.ipQualityChecked)
    }

    @Test
    fun delayFailureDoesNotEraseAnEarlierExitAddress() {
        val geo = ConnectionTestResult(
            delayMillis = -1,
            country = "DE",
            ipAddress = "203.0.113.8",
            delayComplete = false,
        )

        val result = ConnectionTestResult(
            delayMillis = -1,
            errorMessage = "Timeout",
        ).mergePartialUpdate(geo)

        assertEquals("Timeout", result.errorMessage)
        assertEquals("DE", result.country)
        assertEquals("203.0.113.8", result.ipAddress)
        assertTrue(result.delayComplete)
    }
}
