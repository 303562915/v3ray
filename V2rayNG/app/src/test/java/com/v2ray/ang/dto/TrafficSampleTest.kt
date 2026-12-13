package com.v2ray.ang.dto

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrafficSampleTest {

    @Test
    fun noSampleMeansTunnelIsNotRunning() {
        assertFalse(TrafficSample().running)
    }

    @Test
    fun activeMonitorSampleMarksTunnelRunning() {
        assertTrue(TrafficSample(running = true).running)
    }
}
