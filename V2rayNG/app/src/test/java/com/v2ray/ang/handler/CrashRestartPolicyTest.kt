package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CrashRestartPolicyTest {
    @Test
    fun schedulesTheFirstCrashAndIncrementsAttempts() {
        val next = CrashRestartPolicy.nextState(1_000L, CrashRestartState(0L, 0, 0L))

        assertEquals(CrashRestartState(1_000L, 1, 1_000L), next)
        assertTrue(CrashRestartPolicy.canSchedule(1_000L, CrashRestartState(0L, 0, 0L)))
    }

    @Test
    fun resetsTheWindowAfterFiveMinutes() {
        val next = CrashRestartPolicy.nextState(
            CrashRestartPolicy.WINDOW_MS + 1_000L,
            CrashRestartState(1_000L, CrashRestartPolicy.MAX_ATTEMPTS, 1_000L),
        )

        assertEquals(CrashRestartPolicy.WINDOW_MS + 1_000L, next.windowStartMs)
        assertEquals(1, next.attempts)
        assertTrue(CrashRestartPolicy.canSchedule(
            CrashRestartPolicy.WINDOW_MS + 1_000L,
            CrashRestartState(1_000L, CrashRestartPolicy.MAX_ATTEMPTS, 1_000L),
        ))
    }

    @Test
    fun stopsARepeatedCrashLoopInsideTheWindow() {
        val state = CrashRestartState(1_000L, CrashRestartPolicy.MAX_ATTEMPTS, 2_000L)

        assertFalse(CrashRestartPolicy.canSchedule(3_000L, state))
        assertTrue(CrashRestartPolicy.shouldClearAttempts(12_001L, 2_000L))
        assertFalse(CrashRestartPolicy.shouldClearAttempts(11_999L, 2_000L))
    }
}
