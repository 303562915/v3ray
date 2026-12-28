package com.v2ray.ang.ui.mobile.dashboard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DashboardSamplingTest {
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
