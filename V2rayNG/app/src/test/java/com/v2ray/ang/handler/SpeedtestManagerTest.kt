package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SpeedtestManagerTest {

    @Test
    fun rateCountsOnlyTheActiveTransferWindow() {
        // 24 MB over 2.4 s = 10 MB/s = 80 Mbit/s.
        assertEquals(80.0, SpeedtestManager.rateMbps(24_000_000L, 2_400_000_000L), 0.0001)
    }

    @Test
    fun v2rayNProbeChoicesAreAvailableAndTheDefaultIsSelectable() {
        assertEquals(7, com.v2ray.ang.AppConfig.SPEED_TEST_URLS.size)
        assertEquals(6, com.v2ray.ang.AppConfig.DELAY_TEST_URLS.size)
        assertEquals("https://speed.cloudflare.com/__down?bytes=50000000", com.v2ray.ang.AppConfig.PROBE_SPEED_URL)
        assertTrue(com.v2ray.ang.AppConfig.SPEED_TEST_URLS.contains(com.v2ray.ang.AppConfig.PROBE_SPEED_URL))
        assertTrue(com.v2ray.ang.AppConfig.DELAY_TEST_URLS.contains(com.v2ray.ang.AppConfig.DELAY_TEST_URL))
    }

    @Test
    fun rateIsZeroWithoutBytesOrTime() {
        assertEquals(0.0, SpeedtestManager.rateMbps(0L, 1_000_000_000L))
        assertEquals(0.0, SpeedtestManager.rateMbps(1024L, 0L))
        assertEquals(0.0, SpeedtestManager.rateMbps(1024L, -1L))
    }
}
