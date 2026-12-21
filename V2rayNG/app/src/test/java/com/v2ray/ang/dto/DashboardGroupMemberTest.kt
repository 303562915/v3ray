package com.v2ray.ang.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DashboardGroupMemberTest {

    private fun member(
        guid: String,
        delayMillis: Long = 0L,
        downMbps: Double = 0.0,
    ) = DashboardGroupMember(
        guid = guid,
        name = guid,
        delayMillis = delayMillis,
        downMbps = downMbps,
    )

    @Test
    fun `fastest measured downstream wins even when another member has lower latency`() {
        val members = listOf(
            member("low-latency", delayMillis = 50L, downMbps = 8.0),
            member("fastest", delayMillis = 220L, downMbps = 64.0),
        )

        assertEquals("fastest", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `a node whose last delay test failed is not selected as best`() {
        val members = listOf(
            member("stale-fast", delayMillis = -1L, downMbps = 120.0),
            member("healthy", delayMillis = 180L, downMbps = 16.0),
        )

        assertEquals("healthy", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `a speed record without a delay test is still eligible`() {
        val members = listOf(
            member("speed-only", delayMillis = 0L, downMbps = 64.0),
            member("delay-only", delayMillis = 20L),
        )

        assertEquals("speed-only", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `without a speed record the lowest positive delay is the fallback`() {
        val members = listOf(
            member("slower", delayMillis = 180L),
            member("faster", delayMillis = 60L),
        )

        assertEquals("faster", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `no usable measurement has no best member`() {
        val members = listOf(
            member("unmeasured", delayMillis = 0L),
            member("failed", delayMillis = -1L),
        )

        assertNull(bestDashboardGroupMember(members))
        assertNull(bestDashboardGroupMember(emptyList()))
    }
}
