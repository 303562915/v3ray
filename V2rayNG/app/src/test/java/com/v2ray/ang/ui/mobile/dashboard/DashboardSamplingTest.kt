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
        assertEquals("1.3 KB/s", RateReading(1280).text)
        assertEquals("2.0 KB/s", RateReading(2047).text)
        assertEquals("1.0 MB/s", RateReading(1024 * 1024L).text)
        assertEquals("8796093022208.0 MB/s", RateReading(Long.MAX_VALUE).text)
    }

    @Test
    fun uptimeKeepsLeadingZerosAndLongRunningHours() {
        assertEquals("00:00:00", formatUptime(999))
        assertEquals("01:02:03", formatUptime(3_723_000))
        assertEquals("100:00:00", formatUptime(360_000_000))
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
