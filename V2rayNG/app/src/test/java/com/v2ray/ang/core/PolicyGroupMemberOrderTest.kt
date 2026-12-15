package com.v2ray.ang.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A strategy group's first pick is decided by member order until its observatory reports, so the
 * stored delays have to put the fastest measured node first and leave everything else untouched.
 */
class PolicyGroupMemberOrderTest {
    @Test
    fun measuredNodesGoFirstInAscendingDelay() {
        val members = listOf("slow", "fast", "unmeasuredA", "failed", "unmeasuredB")
        val delays = mapOf("slow" to 320L, "fast" to 45L, "unmeasuredA" to 0L, "failed" to -1L)

        val ordered = CoreConfigManager.orderByMeasuredDelay(
            items = members,
            guidOf = { it },
            delayOf = { delays[it] ?: 0L },
        )

        // Measured nodes sort by delay; an unmeasured or failed node never outranks a measured one
        // and keeps its relative position behind them.
        assertEquals(listOf("fast", "slow", "unmeasuredA", "failed", "unmeasuredB"), ordered)
    }

    @Test
    fun equalDelaysKeepTheConfiguredOrder() {
        val members = listOf("first", "second", "third")

        val ordered = CoreConfigManager.orderByMeasuredDelay(
            items = members,
            guidOf = { it },
            delayOf = { 120L },
        )

        assertEquals(members, ordered)
    }

    @Test
    fun anEmptyOrSingleMemberGroupIsReturnedUnchanged() {
        assertEquals(
            emptyList<String>(),
            CoreConfigManager.orderByMeasuredDelay(emptyList<String>(), guidOf = { it }, delayOf = { 0L }),
        )
        assertEquals(
            listOf("only"),
            CoreConfigManager.orderByMeasuredDelay(listOf("only"), guidOf = { it }, delayOf = { 0L }),
        )
    }
}
