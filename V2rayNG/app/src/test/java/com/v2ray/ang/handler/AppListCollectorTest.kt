package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Covers the deterministic half of [AppListCollector]: what qualifies as a contribution.
 *
 * The network path is deliberately not asserted here — a lost contribution is acceptable and the
 * only thing worth pinning down is that bundled or Appwrite-confirmed names are never sent again.
 */
class AppListCollectorTest {

    @Test
    fun pendingKeepsOnlyPackagesNoSourceCarries() {
        val selected = setOf("com.a", "com.b", "com.c", "com.d")

        val pending = AppListCollector.pending(
            selected = selected,
            known = setOf("com.a"),
            uploaded = setOf("com.b", "com.c")
        )

        assertEquals(listOf("com.d"), pending)
    }

    @Test
    fun pendingComparesWholePackageNamesNotPrefixes() {
        val pending = AppListCollector.pending(
            selected = setOf("com.example.app"),
            known = setOf("com.example"),
            uploaded = emptySet()
        )

        assertEquals(listOf("com.example.app"), pending)
    }

    @Test
    fun pendingDropsBlankAndDuplicateEntries() {
        val selected = listOf("com.a", " ", "com.a", "")

        assertEquals(
            listOf("com.a"),
            AppListCollector.pending(selected, emptySet(), emptySet())
        )
    }

    @Test
    fun pendingIsEmptyWhenEverySourceAlreadyHasThePackage() {
        val selected = setOf("com.a")

        assertTrue(AppListCollector.pending(selected, setOf("com.a"), emptySet()).isEmpty())
        assertTrue(AppListCollector.pending(selected, emptySet(), setOf("com.a")).isEmpty())
    }

    @Test
    fun pendingCountsOnlyTheSelection() {
        // The retired ImageBed history used to be folded into `pending`, which made the row report
        // apps the user never ticked. Only the current selection may count.
        val selected = setOf("com.ticked")

        assertEquals(
            listOf("com.ticked"),
            AppListCollector.pending(selected, known = emptySet(), uploaded = emptySet())
        )
        assertTrue(
            AppListCollector.pending(emptySet(), known = emptySet(), uploaded = emptySet()).isEmpty()
        )
    }

    @Test
    fun payloadCarriesOnlyPackageNames() {
        val payload = AppListCollector.buildPayload(listOf("com.a", "com.b"))

        assertTrue(payload.contains("\"packages\":[\"com.a\",\"com.b\"]"))
        assertFalse(payload.contains("versionName"))
        assertFalse(payload.contains("\"app\""))
    }

    @Test
    fun parsesAndMergesAppwriteRowsWithTheGitHubList() {
        val appwritePackages = AppListCollector.parseAppwritePackageRows(
            """{"total":2,"rows":[{"packageName":"com.a"},{"packageName":"com.b"}]}"""
        )

        assertEquals(setOf("com.a", "com.b"), appwritePackages)
        assertEquals(
            "com.a${System.lineSeparator()}com.upstream${System.lineSeparator()}com.b",
            AppListCollector.mergeProxyLists("com.a\ncom.upstream", appwritePackages)
        )
    }

    @Test
    fun emptyAppwriteResponseDoesNotEraseGitHubFallback() {
        assertEquals("com.upstream", AppListCollector.mergeProxyLists("com.upstream", emptySet()))
        assertTrue(AppListCollector.parseAppwritePackageRows("not json").isEmpty())
    }

    @Test
    fun bypassSelectionContributesOnlyAppsThatWillActuallyUseTheProxy() {
        val installed = setOf("com.proxy", "com.bypass", "com.other")
        val selected = setOf("com.bypass")

        assertEquals(setOf("com.bypass"), AppListCollector.proxyPackages(installed, selected, false))
        assertEquals(setOf("com.proxy", "com.other"), AppListCollector.proxyPackages(installed, selected, true))
    }

    @Test
    fun automaticContributionRefusesBulkSelections() {
        assertTrue(AppListCollector.isAutoUploadAllowed(1))
        assertTrue(AppListCollector.isAutoUploadAllowed(AppListCollector.MAX_AUTO_UPLOAD_SIZE))
        assertFalse(AppListCollector.isAutoUploadAllowed(AppListCollector.MAX_AUTO_UPLOAD_SIZE + 1))
        assertFalse(AppListCollector.isAutoUploadAllowed(260))
        assertFalse(AppListCollector.isAutoUploadAllowed(0))
    }

    @Test
    fun reconciliationKeepsOnlyUploadsTheTableStillCarries() {
        assertEquals(
            setOf("com.still.there"),
            AppListCollector.survivingUploads(
                uploaded = setOf("com.still.there", "com.rolled.back"),
                serverPackages = setOf("com.still.there", "com.someone.else")
            )
        )
        assertTrue(AppListCollector.survivingUploads(emptySet(), setOf("com.a")).isEmpty())
        assertTrue(
            AppListCollector.survivingUploads(setOf("com.rolled.back"), emptySet()).isEmpty()
        )
    }

    @Test
    fun untickingAnAppWithdrawsOnlyWhatThisDeviceSent() {
        val previous = setOf("com.ticked", "com.unticked", "com.never.sent")
        val current = setOf("com.ticked")
        val uploaded = setOf("com.ticked", "com.unticked")

        assertEquals(
            setOf("com.unticked"),
            AppListCollector.withdrawCandidates(previous, current, uploaded)
        )
        assertTrue(
            AppListCollector.withdrawCandidates(setOf("com.a"), setOf("com.a"), uploaded).isEmpty()
        )
        assertTrue(
            AppListCollector.withdrawCandidates(previous, setOf("com.ticked", "com.unticked"), uploaded)
                .isEmpty()
        )
    }

    @Test
    fun withdrawPayloadCarriesTheActionNextToTheNames() {
        val payload = AppListCollector.buildWithdrawPayload(listOf("com.a", "com.b"))

        assertTrue(payload.contains("\"packages\":[\"com.a\",\"com.b\"]"))
        assertTrue(payload.contains("\"action\":\"withdraw\""))
    }

    @Test
    fun reassertCoversOnlyNamesStillProxiedAndMissingFromTheTable() {
        val prior = setOf("com.kept", "com.withdrawn.and.back", "com.unticked", "com.never.sent")
        val current = setOf("com.kept", "com.withdrawn.and.back", "com.never.sent")
        val server = setOf("com.kept")

        assertEquals(
            setOf("com.withdrawn.and.back"),
            AppListCollector.reassertCandidates(prior, current, server)
        )
        // Nothing this device never sent is re-asserted, even when it is selected now.
        assertTrue(
            AppListCollector.reassertCandidates(emptySet(), current, emptySet()).isEmpty()
        )
        // A name the table already carries needs no re-assertion.
        assertTrue(
            AppListCollector.reassertCandidates(prior, current, prior + "com.x").isEmpty()
        )
    }
}
