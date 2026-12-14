package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UpdateInstallStage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * 更新流程里那几个「拍脑袋就会拍错」的判断。
 *
 * 这些数值和闸门以前散在三处，改一个忘一个；现在只有 [UpdatePolicy] 这一份，测试也就只针对它。
 */
class UpdatePolicyTest {

    // ---- 太慢判定 ----

    @Test
    fun `twenty seconds under five percent is too slow`() {
        assertTrue(
            UpdatePolicy.isDownloadTooSlow(
                elapsedSeconds = UpdatePolicy.SLOW_EARLY_SECONDS,
                stalledSeconds = 1,
                percent = 4,
            )
        )
    }

    @Test
    fun `slow clock does not fire before twenty seconds`() {
        assertFalse(
            UpdatePolicy.isDownloadTooSlow(
                elapsedSeconds = UpdatePolicy.SLOW_EARLY_SECONDS - 1,
                stalledSeconds = 1,
                percent = 2,
            )
        )
    }

    @Test
    fun `twelve seconds without a percent is a stall`() {
        assertTrue(
            UpdatePolicy.isDownloadTooSlow(
                elapsedSeconds = 60,
                stalledSeconds = UpdatePolicy.SLOW_STALL_SECONDS,
                percent = 60,
            )
        )
    }

    @Test
    fun `almost done is never interrupted`() {
        assertFalse(
            UpdatePolicy.isDownloadTooSlow(
                elapsedSeconds = 600,
                stalledSeconds = 600,
                percent = 95,
            )
        )
    }

    @Test
    fun `no announced size means no speed guessing`() {
        assertFalse(
            UpdatePolicy.isDownloadTooSlow(
                elapsedSeconds = 600,
                stalledSeconds = 600,
                percent = -1,
            )
        )
    }

    // ---- 失败次数闸门 ----

    @Test
    fun `failure gate closes after the retry budget is spent`() {
        val label = "2.4.4.123"
        val counts = mapOf(label to UpdatePolicy.NOT_READY_RETRY_DELAYS_MILLIS.size)
        assertTrue(UpdatePolicy.failureGateClosed(counts, label))
        assertFalse(UpdatePolicy.failureGateClosed(counts, "2.4.4.124"))
    }

    @Test
    fun `retry delays grow and then stop`() {
        assertEquals(20_000L, UpdatePolicy.notReadyRetryDelay(0))
        assertEquals(30_000L, UpdatePolicy.notReadyRetryDelay(1))
        assertEquals(60_000L, UpdatePolicy.notReadyRetryDelay(2))
        assertEquals(120_000L, UpdatePolicy.notReadyRetryDelay(3))
        assertEquals(0L, UpdatePolicy.notReadyRetryDelay(4))
    }

    // ---- 失败次数的落盘格式 ----

    @Test
    fun `failure counts survive a round trip`() {
        val counts = mapOf("2.4.4.123" to 2, "4.3.0 (dev 239)" to 1)
        val raw = UpdatePolicy.formatInstallFailureCounts(counts)
        assertEquals(counts, UpdatePolicy.parseInstallFailureCounts(raw))
    }

    @Test
    fun `dirty lines are dropped instead of zeroing the table`() {
        val raw = "2.4.4.123=3\nnonsense\n=4\nblank=\n4.3.0=0"
        assertEquals(mapOf("2.4.4.123" to 3), UpdatePolicy.parseInstallFailureCounts(raw))
    }

    @Test
    fun `blank input parses as no failures`() {
        assertTrue(UpdatePolicy.parseInstallFailureCounts(null).isEmpty())
        assertTrue(UpdatePolicy.parseInstallFailureCounts("").isEmpty())
    }

    // ---- toast 用的第一行 ----

    @Test
    fun `first reason names the first channel that refused`() {
        val report = "\n  Shizuku·临时目录：复制到 /data/local/tmp 失败：denied\nroot：这台手机没有 su"
        assertEquals(
            "Shizuku·临时目录：复制到 /data/local/tmp 失败：denied",
            UpdatePolicy.firstReason(report),
        )
    }

    @Test
    fun `speed formatting stays human`() {
        assertEquals("", UpdatePolicy.formatSpeed(0))
        assertEquals("860 KB/s", UpdatePolicy.formatSpeed(880_640))
        assertEquals("2.4 MB/s", UpdatePolicy.formatSpeed(2_600_000))
    }

    // ---- 重试节奏 ----

    @Test
    fun `download retry waits grow then stop growing`() {
        assertEquals(5_000L, UpdatePolicy.downloadRetryDelayMillis(1))
        assertEquals(10_000L, UpdatePolicy.downloadRetryDelayMillis(2))
        assertEquals(20_000L, UpdatePolicy.downloadRetryDelayMillis(3))
        assertEquals(40_000L, UpdatePolicy.downloadRetryDelayMillis(4))
        assertEquals(UpdatePolicy.MAX_RETRY_DELAY_MILLIS, UpdatePolicy.downloadRetryDelayMillis(5))
        assertEquals(UpdatePolicy.MAX_RETRY_DELAY_MILLIS, UpdatePolicy.downloadRetryDelayMillis(6))
    }

    // ---- 安装进度折算 ----

    @Test
    fun `install stages map onto one progress band`() {
        assertEquals(5, UpdatePolicy.shownPercent(UpdateInstallStage.PREPARING, -1))
        assertEquals(15, UpdatePolicy.shownPercent(UpdateInstallStage.STAGING, -1))
        assertEquals(90, UpdatePolicy.shownPercent(UpdateInstallStage.INSTALLING, -1))
        assertEquals(20, UpdatePolicy.shownPercent(UpdateInstallStage.ROOT, -1))
        // 交给系统安装器之后，进度不归本应用管，别编一个数字。
        assertNull(UpdatePolicy.shownPercent(UpdateInstallStage.SYSTEM, -1))
        assertNull(UpdatePolicy.shownPercent(null, -1))
    }

    @Test
    fun `push stage spreads its own percent over the widest band`() {
        assertEquals(15, UpdatePolicy.shownPercent(UpdateInstallStage.PUSHING, 0))
        assertEquals(50, UpdatePolicy.shownPercent(UpdateInstallStage.PUSHING, 50))
        assertEquals(85, UpdatePolicy.shownPercent(UpdateInstallStage.PUSHING, 100))
        // 推送阶段报不出百分比（没有 Content-Length）时不显示假数字。
        assertNull(UpdatePolicy.shownPercent(UpdateInstallStage.PUSHING, -1))
    }

    // ---- 安装通道偏好迁移 ----

    @Test
    fun `legacy installer x choice migrates to silent auto`() {
        assertEquals(
            AppConfig.INSTALL_ROUTE_AUTO to AppConfig.INSTALLER_AUTO,
            UpdatePolicy.migrateLegacyInstallerChoice(
                AppConfig.INSTALL_ROUTE_OFF,
                AppConfig.INSTALLER_X,
            ),
        )
    }

    @Test
    fun `explicit shizuku and system choices stay unchanged`() {
        assertEquals(
            AppConfig.INSTALL_ROUTE_SHIZUKU to AppConfig.INSTALLER_AUTO,
            UpdatePolicy.migrateLegacyInstallerChoice(
                AppConfig.INSTALL_ROUTE_SHIZUKU,
                AppConfig.INSTALLER_AUTO,
            ),
        )
        assertEquals(
            AppConfig.INSTALL_ROUTE_OFF to AppConfig.INSTALLER_SYSTEM,
            UpdatePolicy.migrateLegacyInstallerChoice(
                AppConfig.INSTALL_ROUTE_OFF,
                AppConfig.INSTALLER_SYSTEM,
            ),
        )
    }

    @Test
    fun `installer x on any other route only drops the fallback installer`() {
        // InstallerX 已从通道列表下线：silent 通道照旧，兜底安装器退回 auto。
        assertEquals(
            AppConfig.INSTALL_ROUTE_AUTO to AppConfig.INSTALLER_AUTO,
            UpdatePolicy.migrateLegacyInstallerChoice(
                AppConfig.INSTALL_ROUTE_AUTO,
                AppConfig.INSTALLER_X,
            ),
        )
        assertEquals(
            AppConfig.INSTALL_ROUTE_SHIZUKU to AppConfig.INSTALLER_AUTO,
            UpdatePolicy.migrateLegacyInstallerChoice(
                AppConfig.INSTALL_ROUTE_SHIZUKU,
                AppConfig.INSTALLER_X,
            ),
        )
    }

    // ---- 「该不该等运行时」 ----

    @Test
    fun `a runtime that is not there is never worth waiting for`() {
        // Shizuku 没装 / 被关掉 / 没授权：等 20→120 秒也等不起来，直接交给安装器。
        assertFalse(UpdatePolicy.waitForRuntime(runtimeAbsent = true, pmReached = false))
    }

    @Test
    fun `a runtime that answered but did not bind is worth one more round`() {
        assertTrue(UpdatePolicy.waitForRuntime(runtimeAbsent = false, pmReached = false))
    }

    @Test
    fun `pm already judged the package, so waiting cannot change its answer`() {
        assertFalse(UpdatePolicy.waitForRuntime(runtimeAbsent = false, pmReached = true))
        assertFalse(UpdatePolicy.waitForRuntime(runtimeAbsent = true, pmReached = true))
    }

    // ---- 「最近更新」的要点 ----

    @Test
    fun `only bullet lines survive and the noise is dropped`() {
        val notes = """
            dev build 123 · abcdef12
            - 卡片：新增「最近更新」
            - fix(ci): 修补上传
            ## 标题
            - 自动更新：前台轮询
            - chore(release) 2.4.10
        """.trimIndent()
        assertEquals(
            listOf("卡片：新增「最近更新」", "自动更新：前台轮询"),
            UpdatePolicy.pickNotes(notes),
        )
    }

    @Test
    fun `a version without bullets has nothing to show`() {
        assertTrue(UpdatePolicy.pickNotes("dev build 123 · abcdef12").isEmpty())
        assertTrue(UpdatePolicy.pickNotes(null).isEmpty())
    }

    @Test
    fun `notes are capped per version`() {
        val notes = (1..12).joinToString("\n") { "- 第 $it 条" }
        assertEquals(UpdatePolicy.HISTORY_NOTES_PER_VERSION, UpdatePolicy.pickNotes(notes).size)
    }

    @Test
    fun `long notes are truncated with an ellipsis`() {
        val long = "- " + "很长的说明".repeat(40)
        val picked = UpdatePolicy.pickNotes(long).single()
        assertEquals(UpdatePolicy.NOTE_MAX_CHARS, picked.length)
        assertTrue(picked.endsWith("…"))
    }
}
