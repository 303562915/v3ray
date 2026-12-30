package com.v2ray.ang.dto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DashboardGroupMemberTest {

    private fun member(
        guid: String,
        delayMillis: Long = 0L,
        downMbps: Double = 0.0,
        purity: Int? = null,
        favorite: Boolean = false,
    ) = DashboardGroupMember(
        guid = guid,
        name = guid,
        delayMillis = delayMillis,
        downMbps = downMbps,
        purity = purity,
        favorite = favorite,
    )

    @Test
    fun `favorite wins over higher purity`() {
        val members = listOf(
            member("clean", delayMillis = 20L, downMbps = 100.0, purity = 100),
            member("favorite", delayMillis = 300L, downMbps = 8.0, purity = 70, favorite = true),
        )

        assertEquals("favorite", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `pinned live member wins for its group`() {
        val candidates = sequenceOf(
            PolicyNodeCandidate("cleaner", purity = 100, realDelayMillis = 40L, downMbps = 90.0),
            PolicyNodeCandidate("pinned", purity = 60, realDelayMillis = 300L, downMbps = 8.0),
        )

        assertEquals("pinned", preferredPolicyNodeGuid(candidates, "pinned"))
    }

    @Test
    fun `dead pinned member falls through to the best live member`() {
        val candidates = sequenceOf(
            PolicyNodeCandidate("dead-pin", purity = 100, realDelayMillis = -1L, downMbps = 120.0),
            PolicyNodeCandidate("live", purity = 80, realDelayMillis = 120L, downMbps = 16.0),
        )

        assertEquals("live", preferredPolicyNodeGuid(candidates, "dead-pin"))
    }

    @Test
    fun `higher purity wins even with slower delay and lower speed`() {
        val members = listOf(
            member("fast-lower-purity", delayMillis = 50L, downMbps = 64.0, purity = 70),
            member("clean-slower", delayMillis = 220L, downMbps = 8.0, purity = 95),
        )

        assertEquals("clean-slower", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `equal purity prefers lower real delay`() {
        val members = listOf(
            member("slow", delayMillis = 220L, downMbps = 64.0, purity = 90),
            member("fast", delayMillis = 50L, downMbps = 8.0, purity = 90),
        )

        assertEquals("fast", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `equal purity and delay prefers higher speed`() {
        val members = listOf(
            member("slower", delayMillis = 120L, downMbps = 16.0, purity = 90),
            member("faster", delayMillis = 120L, downMbps = 64.0, purity = 90),
        )

        assertEquals("faster", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `a node whose last real connection failed is skipped`() {
        val members = listOf(
            member("stale-clean", delayMillis = -1L, downMbps = 120.0, purity = 100),
            member("healthy", delayMillis = 180L, downMbps = 16.0, purity = 80),
        )

        assertEquals("healthy", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `without purity the lower real delay wins`() {
        val members = listOf(
            member("slower", delayMillis = 180L),
            member("faster", delayMillis = 60L),
        )

        assertEquals("faster", bestDashboardGroupMember(members)?.guid)
    }

    @Test
    fun `a speed record without a real delay is still usable when nothing better exists`() {
        val members = listOf(
            member("speed-only", delayMillis = 0L, downMbps = 64.0),
            member("unmeasured", delayMillis = 0L),
        )

        assertEquals("speed-only", bestDashboardGroupMember(members)?.guid)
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
