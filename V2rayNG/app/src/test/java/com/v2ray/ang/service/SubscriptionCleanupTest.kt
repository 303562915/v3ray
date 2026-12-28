package com.v2ray.ang.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubscriptionCleanupTest {

    @Test
    fun keepsNodesWhenTheWholeBatchIsUnreachable() {
        val delays = mapOf("a" to -1L, "b" to -1L)

        assertTrue(subscriptionCleanupCandidates(2, delays).isEmpty())
    }

    @Test
    fun keepsNodesWhenMostConnectionsAreUnconfirmed() {
        val delays = mapOf("reachable" to 35L, "failed" to -1L)

        assertTrue(subscriptionCleanupCandidates(4, delays).isEmpty())
    }

    @Test
    fun onlyRemovesFailuresReportedByThisBatch() {
        val delays = mapOf("reachable-a" to 30L, "reachable-b" to 40L, "failed" to -1L)

        assertEquals(setOf("failed"), subscriptionCleanupCandidates(4, delays))
    }
}
