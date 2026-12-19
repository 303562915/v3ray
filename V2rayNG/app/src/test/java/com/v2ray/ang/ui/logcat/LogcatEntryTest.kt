package com.v2ray.ang.ui.logcat

import com.v2ray.ang.handler.UpdateLog
import com.v2ray.ang.vm.LogCategory
import com.v2ray.ang.vm.createLogcatEntries
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LogcatEntryTest {
    @Test
    fun persistedUpdateEntriesKeepInstallPrefixAndRouteCategory() {
        val persistedInstall = com.v2ray.ang.util.LogUtil.formatPersistedLogEntry(
            'I',
            UpdateLog.TAG,
            "${UpdateLog.INSTALL_PREFIX}开始尝试安装通道：Shizuku·临时目录",
        )
        val persistedRoute = com.v2ray.ang.util.LogUtil.formatPersistedLogEntry('I', UpdateLog.ROUTE_TAG, "更新包 · 国内图床")

        assertTrue(LogCategory.UpdateInstall.matches(persistedInstall))
        assertTrue(LogCategory.Update.matches(persistedRoute))
    }

    @Test
    fun updateInstallCategoryOnlyMatchesInstallDiagnostics() {
        val category = LogCategory.UpdateInstall
        val updateInstall = "12-12 09:30:00.000 I/Update (321): ${UpdateLog.INSTALL_PREFIX}silent install timed out"
        val packageInstaller = "12-12 09:30:01.000 E/PackageInstaller (321): INSTALL_FAILED"
        val download = "12-12 09:29:00.000 I/Update (321): download completed"
        val route = "12-12 09:29:00.000 I/Route (321): image bed"

        assertTrue(category.matches(updateInstall))
        assertTrue(category.matches(packageInstaller))
        assertFalse(category.matches(download))
        assertFalse(category.matches(route))
    }

    @Test
    fun crashCategoryIncludesPersistedAndNativeCrashLines() {
        val persisted = "CRASH(0): java.lang.RuntimeException: boom"
        val debuggerd = "12-19 10:00:00.000 F/DEBUG (123): *** *** ***"
        val libc = "12-19 10:00:00.001 F/libc (123): Fatal signal 11 (SIGSEGV)"
        val normal = "12-19 10:00:00.002 I/GoLog (123): normal traffic"

        assertTrue(LogCategory.Crash.matches(persisted))
        assertTrue(LogCategory.Crash.matches(debuggerd))
        assertTrue(LogCategory.Crash.matches(libc))
        assertFalse(LogCategory.Crash.matches(normal))
    }

    @Test
    fun emptyLogProducesNoEntries() {
        assertTrue(createLogcatEntries(emptyList()).isEmpty())
    }

    @Test
    fun identicalTimestampedLinesHaveUniqueKeysWithoutLosingMessages() {
        val line = "08-31 04:32:41.187 I/GoLog (42): repeated message"
        val logs = listOf(line, line, line)
        val entries = createLogcatEntries(logs)

        assertEquals(logs, entries.map { it.text })
        assertEquals(3, entries.map { it.key }.distinct().size)
    }

    @Test
    fun preservesNewestFirstOrderAndOriginalText() {
        val logs = listOf("newest", "\tat repeatedFrame(File.kt:42)", "middle", "\tat repeatedFrame(File.kt:42)")
        val entries = createLogcatEntries(logs)

        assertEquals(logs, entries.map { it.text })
        assertEquals(logs.joinToString("\n"), entries.joinToString("\n") { it.text })
        assertEquals(logs.size, entries.map { it.key }.distinct().size)
    }

    @Test
    fun filteringOtherLinesPreservesKeysOfEveryMatchingOccurrence() {
        val logs = listOf("match", "other", "match", "last")
        val entries = createLogcatEntries(logs)
        val filtered = createLogcatEntries(logs.filter { it.contains("match") })

        assertEquals(entries.filter { it.text.contains("match") }, filtered)
        assertTrue(createLogcatEntries(logs.filter { it.contains("missing") }).isEmpty())
        assertEquals(entries, createLogcatEntries(logs))
    }

    @Test
    fun refreshWithNewerLinesPreservesExistingOccurrenceKeys() {
        val logs = listOf("repeated", "older", "repeated")
        val entries = createLogcatEntries(logs)
        val refreshed = createLogcatEntries(listOf("newest", "repeated") + logs)

        assertEquals(entries, refreshed.takeLast(entries.size))
        assertEquals(refreshed.size, refreshed.map { it.key }.distinct().size)
    }

    @Test
    fun emptyAndKeyLikeMessagesRemainDistinct() {
        val logs = listOf("", "0:", "", "1:message", "message", "message")
        val entries = createLogcatEntries(logs)

        assertEquals(logs, entries.map { it.text })
        assertEquals(logs.size, entries.map { it.key }.distinct().size)
    }
}
