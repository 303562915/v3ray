package com.v2ray.ang.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NetworkMonitorStateTest {
    @Test
    fun lateCallbacksFromPreviousNetworkDoNotReplaceCurrentNetwork() {
        val state = NetworkMonitorState<String>()

        assertTrue(state.register())
        assertEquals(null, state.onAvailable("cellular"))
        assertTrue(state.onAvailable("wifi") != null)
        assertFalse(state.onLost("cellular"))
        assertFalse(state.shouldPublishCapabilities("cellular"))
        assertTrue(state.shouldPublishCapabilities("wifi"))
    }

    @Test
    fun returningNetworkAfterLossTriggersHandoverAgain() {
        val state = NetworkMonitorState<String>()

        assertTrue(state.register())
        assertEquals(null, state.onAvailable("wifi"))
        assertTrue(state.onLost("wifi"))
        assertFalse(state.shouldPublishCapabilities("wifi"))
        assertTrue(state.onAvailable("wifi") != null)
    }

    @Test
    fun newerHandoverInvalidatesOlderPendingGeneration() {
        val state = NetworkMonitorState<String>()

        assertTrue(state.register())
        assertEquals(null, state.onAvailable("cellular"))
        val firstGeneration = state.onAvailable("wifi")!!
        val latestGeneration = state.onAvailable("ethernet")!!

        assertFalse(state.isCurrentHandover(firstGeneration))
        assertTrue(state.isCurrentHandover(latestGeneration))
    }

    @Test
    fun unregisterInvalidatesPendingHandoverGeneration() {
        val state = NetworkMonitorState<String>()

        assertTrue(state.register())
        assertEquals(null, state.onAvailable("cellular"))
        val pendingGeneration = state.onAvailable("wifi")!!
        assertTrue(state.isCurrentHandover(pendingGeneration))

        assertTrue(state.unregister())
        assertFalse(state.isCurrentHandover(pendingGeneration))
        assertEquals(null, state.onAvailable("wifi"))

        assertTrue(state.register())
        assertEquals(null, state.onAvailable("cellular"))
        val nextGeneration = state.onAvailable("wifi")!!
        assertTrue(state.isCurrentHandover(nextGeneration))
        assertFalse(state.isCurrentHandover(pendingGeneration))
    }
}
