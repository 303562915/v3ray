package com.v2ray.ang.ui.mobile.dashboard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DashboardSamplingTest {
    @Test
    fun rateMotionOnlyChangesKeyWhenVisibleDigitsOrUnitChange() {
        assertEquals("0 B/s", RateReading(0).text)
        assertEquals("1023 B/s", RateReading(1023).text)
        assertEquals("1.0 KB/s", RateReading(1024).text)
        assertEquals(RateReading(1024).text, RateReading(1025).text)
        assertEquals("1.0 MB/s", RateReading(1024 * 1024L).text)
    }

    @Test
    fun firstSampleStartsANewGraph() {
        assertEquals(listOf(25L), emptyList<Long>().withSpeedSample(25L))
    }

    @Test
    fun aFullGraphDropsOnlyTheOldestSample() {
        val history = List(SPEED_HISTORY_SIZE) { it.toLong() }
        val next = history.withSpeedSample(100L)

        assertEquals(history.drop(1) + 100L, next)
        assertEquals(0L, history.first())
    }
}
