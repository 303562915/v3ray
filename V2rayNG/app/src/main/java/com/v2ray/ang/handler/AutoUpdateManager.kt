package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Startup auto-update, off by default ([AppConfig.PREF_AUTO_UPDATE]).
 *
 * One check runs per launch when the switch is on and the chosen interval has elapsed
 * ([AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS]): a newer build is downloaded and then either installed
 * right away, or — when [AppConfig.PREF_CONFIRM_INSTALL] is on — held for the user's go-ahead. It is
 * a single pass, not a poll, so it costs nothing once the check is over — the memory budget forbids
 * a background loop, and a build published while the app stays open is only picked up on the next
 * launch.
 */
object AutoUpdateManager {

    /** Daily, which is roughly how often this fork publishes. */
    private const val DEFAULT_INTERVAL_HOURS = 24

    private const val HOUR_MILLIS = 3_600_000L

    /** A package that finished downloading and is waiting for the user to tap "install". */
    data class Ready(val version: String, val apkFile: File)

    /** How the launch check ended, so the caller can hand the confirm case to its UI. */
    sealed interface Outcome {
        data object None : Outcome
        data object Installed : Outcome
        data object Failed : Outcome
        data class Confirm(val ready: Ready) : Outcome
    }

    suspend fun checkAndInstall(context: Context): Outcome {
        if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false)) return Outcome.None

        // The interval is what makes this a background check rather than a per-launch request: a
        // phone that is opened ten times a day asked the release page ten times. 0 turns it off
        // even when the switch is on, so "enabled" and "how often" stay separate answers.
        val intervalHours = MmkvManager.decodeSettingsInt(
            AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS,
            DEFAULT_INTERVAL_HOURS
        )
        if (intervalHours <= 0) return Outcome.None
        val now = System.currentTimeMillis()
        val lastCheck = MmkvManager.decodeSettingsLong(AppConfig.PREF_LAST_AUTO_CHECK_AT, 0L)
        if (now - lastCheck in 0 until intervalHours * HOUR_MILLIS) return Outcome.None
        MmkvManager.encodeSettings(AppConfig.PREF_LAST_AUTO_CHECK_AT, now)

        val includePreRelease =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)

        val result = try {
            UpdateCheckerManager.checkForUpdate(includePreRelease)
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "启动自动更新：检查失败", e)
            return Outcome.None
        }
        // Remembered for the about page, which shows it instead of asking the network again.
        MmkvManager.encodeSettings(
            AppConfig.PREF_UPDATE_AVAILABLE,
            if (result.hasUpdate) result.latestVersion.orEmpty() else ""
        )
        if (!result.hasUpdate) return Outcome.None

        val routes = result.downloadUrls.ifEmpty {
            listOfNotNull(result.downloadUrl?.let { UpdateRoute(UpdateChannel.GITHUB, it) })
        }
        if (routes.isEmpty()) return Outcome.None

        val fileName = AppUpdateManager.apkFileName(result.latestVersion.orEmpty())
        val apkFile = try {
            AppUpdateManager.download(
                context = context,
                routes = routes,
                fileName = fileName,
                expectedSha256 = result.expectedSha256,
            )
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "启动自动更新：下载失败", e)
            null
        }
        if (apkFile == null) {
            withContext(Dispatchers.Main) { context.toastError(R.string.update_download_failed) }
            return Outcome.Failed
        }

        val ready = Ready(result.latestVersion.orEmpty(), apkFile)
        // "Ask first" is a switch, off by default: the download only ran because automatic updates
        // are on, so the install is the thing that was asked for.
        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false)) {
            return Outcome.Confirm(ready)
        }

        return install(context, ready.apkFile)
    }

    /** Installs a package already on disk; shared by the silent path and the confirmed path. */
    suspend fun install(context: Context, apkFile: File): Outcome {
        val installResult = try {
            AppUpdateManager.install(context, apkFile)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "启动自动更新：安装失败", e)
            return Outcome.Failed
        }
        return when (installResult.outcome) {
            AppUpdateManager.InstallOutcome.INSTALLED_SILENTLY -> {
                withContext(Dispatchers.Main) { context.toastSuccess(R.string.update_install_shizuku_done) }
                Outcome.Installed
            }

            // The system installer is a screen of its own: it already tells the user what is
            // happening, so no toast is stacked on top of it.
            AppUpdateManager.InstallOutcome.INSTALLER_OPENED,
            AppUpdateManager.InstallOutcome.PERMISSION_REQUIRED,
            AppUpdateManager.InstallOutcome.SHIZUKU_PERMISSION_REQUIRED -> Outcome.Installed

            AppUpdateManager.InstallOutcome.FAILED -> {
                LogUtil.w(AppConfig.TAG, "启动自动更新：${installResult.detail}")
                withContext(Dispatchers.Main) { context.toastError(R.string.update_download_failed) }
                Outcome.Failed
            }
        }
    }
}
