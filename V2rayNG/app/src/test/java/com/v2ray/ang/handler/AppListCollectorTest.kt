package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Covers the deterministic half of [AppListCollector]: what qualifies as a contribution.
 *
 * The network path is deliberately not asserted here — a lost contribution is acceptable and the
 * only thing worth pinning down is that a package any source already carries is never sent again.
 */
class AppListCollectorTest {

    @Test
    fun pendingKeepsOnlyPackagesNoSourceCarries() {
        val selected = setOf("com.a", "com.b", "com.c", "com.d")

        val pending = AppListCollector.pending(
            selected = selected,
            known = setOf("com.a"),
            learned = setOf("com.b"),
            uploaded = setOf("com.c")
        )

        assertEquals(listOf("com.d"), pending)
    }

    @Test
    fun pendingComparesWholePackageNamesNotPrefixes() {
        val pending = AppListCollector.pending(
            selected = setOf("com.example.app"),
            known = setOf("com.example"),
            learned = emptySet(),
            uploaded = emptySet()
        )

        assertEquals(listOf("com.example.app"), pending)
    }

    @Test
    fun pendingDropsBlankAndDuplicateEntries() {
        val selected = listOf("com.a", " ", "com.a", "")

        assertEquals(
            listOf("com.a"),
            AppListCollector.pending(selected, emptySet(), emptySet(), emptySet())
        )
    }

    @Test
    fun pendingIsEmptyWhenEverySourceAlreadyHasThePackage() {
        val selected = setOf("com.a")

        assertTrue(AppListCollector.pending(selected, setOf("com.a"), emptySet(), emptySet()).isEmpty())
        assertTrue(AppListCollector.pending(selected, emptySet(), setOf("com.a"), emptySet()).isEmpty())
        assertTrue(AppListCollector.pending(selected, emptySet(), emptySet(), setOf("com.a")).isEmpty())
    }

    @Test
    fun payloadCarriesOnlyTheVersionAndPackageNames() {
        val payload = AppListCollector.buildPayload(listOf("com.a", "com.b"), "2.4.4.120")

        assertTrue(payload.contains("\"app\":\"v3ray\""))
        assertTrue(payload.contains("\"versionName\":\"2.4.4.120\""))
        assertTrue(payload.contains("\"packages\":[\"com.a\",\"com.b\"]"))
    }
}
