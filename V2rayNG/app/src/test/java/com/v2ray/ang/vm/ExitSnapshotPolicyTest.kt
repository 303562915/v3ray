package com.v2ray.ang.vm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The home card reuses the last exit while it is still true, and re-probes it once it is not.
 * Getting this wrong either prints an address from a different node or pays for a probe of the node
 * that was measured seconds ago.
 */
class ExitSnapshotPolicyTest {
    @Test
    fun directNodesAreProbedSoonerThanPolicyGroups() {
        assertEquals(750L, connectProbeDelayMs(isPolicyGroup = false))
        assertEquals(6_500L, connectProbeDelayMs(isPolicyGroup = true))
    }

    @Test
    fun aSnapshotOfTheSelectedOutboundIsReusable() {
        assertTrue(
            isExitSnapshotReusable(
                snapshotGuid = "node-a",
                selectedGuid = "node-a",
                ageMs = 3_000,
                maxAgeMs = 60_000,
            )
        )
    }

    @Test
    fun aSnapshotOfAnotherOutboundIsNeverReusable() {
        assertFalse(
            isExitSnapshotReusable(
                snapshotGuid = "node-a",
                selectedGuid = "node-b",
                ageMs = 0,
                maxAgeMs = 60_000,
            )
        )
        assertFalse(
            isExitSnapshotReusable(
                snapshotGuid = null,
                selectedGuid = "node-b",
                ageMs = 0,
                maxAgeMs = 60_000,
            )
        )
    }

    @Test
    fun anExpiredSnapshotIsNotReusable() {
        assertFalse(
            isExitSnapshotReusable(
                snapshotGuid = "node-a",
                selectedGuid = "node-a",
                ageMs = 60_001,
                maxAgeMs = 60_000,
            )
        )
    }
}
