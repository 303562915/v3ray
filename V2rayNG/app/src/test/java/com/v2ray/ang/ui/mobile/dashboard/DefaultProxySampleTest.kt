package com.v2ray.ang.ui.mobile.dashboard

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DefaultProxySampleTest {
    @Test
    fun plainProxyUsesOnlyItsOwnCounter() {
        val sample = defaultProxySample(false, mapOf(
            "proxy" to 120L,
            "proxy-proxy-1" to 120L,
            "proxy-other-1-a" to 500L,
            "direct" to 200L
        ))
        assertEquals(DefaultProxySample(120L), sample)
    }

    @Test
    fun groupUsesOnlyDefaultMemberTagsAndPreservesRemark() {
        val sample = defaultProxySample(true, mapOf(
            "proxy-proxy-1-SG - 01" to 120L,
            "proxy-proxy-2-US" to 0L,
            "proxy-proxy-1" to 120L,
            "proxy-other-1-a" to 500L,
            "apppolicy-p-1-SG" to 700L
        ))
        assertEquals(DefaultProxySample(120L, "SG - 01"), sample)
    }

    @Test
    fun twoActiveMembersDoNotImplyASingleExit() {
        val sample = defaultProxySample(true, mapOf(
            "proxy-proxy-1-SG" to 120L,
            "proxy-proxy-2-US" to 200L
        ))
        assertEquals(DefaultProxySample(320L), sample)
    }

    @Test
    fun missingAndMeasuredIdleAreDistinct() {
        assertNull(defaultProxySample(true, mapOf("direct" to 200L)))
        assertNull(defaultProxySample(false, emptyMap()))
        assertEquals(DefaultProxySample(0L), defaultProxySample(true, mapOf("proxy-proxy-1-SG" to 0L)))
    }
}
