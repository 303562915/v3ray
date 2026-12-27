package com.v2ray.ang.ui.mobile.main

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ConnectionRequestTest {
    @Test
    fun initialStoppedSnapshotDoesNotCancelPermissionOrStart() {
        for (pending in listOf(ConnectionRequest.AwaitingPermission, ConnectionRequest.Starting)) {
            assertEquals(pending, pending.afterReport(running = false, stopConfirmed = false))
            assertNull(pending.afterReport(running = true, stopConfirmed = false))
        }
    }

    @Test
    fun cancellingStartWaitsForStopEvenIfTheCoreStartsFirst() {
        val pending = ConnectionRequest.Stopping.afterReport(running = true, stopConfirmed = false)
        assertEquals(ConnectionRequest.Stopping, pending)
        assertNull(pending.afterReport(running = false, stopConfirmed = true))
        assertNull(ConnectionRequest.Starting.afterReport(running = false, stopConfirmed = true))
    }

    @Test
    fun failureSurvivesCleanupButClearsOnSuccessfulStart() {
        val failed = ConnectionRequest.Failed("permission")
        assertEquals(failed, failed.afterReport(running = false, stopConfirmed = true))
        assertEquals(failed, failed.afterReport(running = false, stopConfirmed = false))
        assertNull(failed.afterReport(running = true, stopConfirmed = false))
    }
}
