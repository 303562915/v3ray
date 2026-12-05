package com.v2ray.ang.vm

import android.app.Application
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateDownloadState
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.handler.AppUpdateManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.UpdateCheckerManager
import com.v2ray.ang.util.LogUtil
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CheckUpdateViewModel(application: Application) : BaseViewModel(application) {

    private val _checkPreRelease = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)
    )
    val checkPreRelease: StateFlow<Boolean> = _checkPreRelease.asStateFlow()

    /**
     * The version the last check found, empty when there was none.
     *
     * The about page shows it on the update row, so "is there anything waiting" is answered before
     * the row is tapped instead of only after.
     */
    private val _availableVersion = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UPDATE_AVAILABLE, "").orEmpty()
    )
    val availableVersion: StateFlow<String> = _availableVersion.asStateFlow()

    private val _updateResult = MutableStateFlow<CheckUpdateResult?>(null)
    val updateResult: StateFlow<CheckUpdateResult?> = _updateResult.asStateFlow()

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _downloadState = MutableStateFlow(UpdateDownloadState())
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    /**
     * What the silent-install route grants right now, read off Shizuku.
     *
     * The dialog shows this before the tap: "the update opened the system installer" is
     * otherwise a mystery the user cannot resolve from the screen that showed it.
     */
    private val _installAccess = MutableStateFlow<ShizukuInstaller.Access?>(null)
    val installAccess: StateFlow<ShizukuInstaller.Access?> = _installAccess.asStateFlow()

    val versionText: String by lazy {
        val libVersion = CoreNativeManager.getLibVersion()
        "v${BuildConfig.VERSION_NAME} ($libVersion)"
    }

    fun toggleCheckPreRelease(enabled: Boolean) {
        _checkPreRelease.value = enabled
        MmkvManager.encodeSettings(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, enabled)
    }

    /** Re-reads the privileged route; cheap enough to call whenever the screen opens. */
    fun refreshInstallAccess() {
        viewModelScope.launch {
            _installAccess.value = withContext(Dispatchers.IO) { ShizukuInstaller.access(app) }
        }
    }

    /** Asks Shizuku for the grant and re-reads it once the dialog has had time to appear. */
    fun requestInstallAccess() {
        ShizukuInstaller.requestPermission()
        viewModelScope.launch {
            delay(1_500)
            _installAccess.value = withContext(Dispatchers.IO) { ShizukuInstaller.access(app) }
        }
    }

    /**
     * Checks the update channel once.
     *
     * [autoInstall] is the "auto-update" path, entered when the about page opens: the row is not
     * tapped, so a newer build is downloaded and handed to the installer without another confirm —
     * unless "confirm before installing" is on, in which case the dialog waits for the tap.
     */
    fun checkForUpdates(autoInstall: Boolean = false) {
        // One check at a time, and not while a download is in flight: a check landing during a
        // download would reset the progress state and let the old download's callbacks fight the new
        // one for the dialog.
        if (isLoading.value || _downloadState.value.isBusy) return
        refreshInstallAccess()
        launchLoading {
            try {
                val result = UpdateCheckerManager.checkForUpdate(_checkPreRelease.value)
                val available = if (result.hasUpdate) result.latestVersion.orEmpty() else ""
                MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_AVAILABLE, available)
                _availableVersion.value = available
                if (result.hasUpdate) {
                    _downloadState.value = UpdateDownloadState()
                    _updateResult.value = result
                    _showUpdateDialog.value = true
                    if (autoInstall &&
                        !MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false)
                    ) {
                        downloadAndInstallUpdate()
                    }
                } else if (!autoInstall) {
                    toastSuccess(R.string.update_already_latest_version)
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to check for updates", e)
                if (!autoInstall) toastError(R.string.toast_failure)
            }
        }
    }

    /** Guards the about page's automatic pass: one per page, not one per recomposition. */
    private var autoChecked = false

    /**
     * The about page's automatic pass.
     *
     * It only runs while "auto-update" is on ([AppConfig.PREF_AUTO_UPDATE]) and only once per page,
     * so opening the page is the "check now" event the user expects without turning the app into a
     * poller. Off by default: the switch answers whether any check happens at all.
     *
     * [force] is for the switch itself: turning auto-update on should act right away instead of
     * waiting for the next visit to the page.
     */
    fun autoUpdateCheck(force: Boolean = false) {
        if (autoChecked && !force) return
        autoChecked = true
        if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false)) return
        checkForUpdates(autoInstall = true)
    }

    /**
     * Download the release package in-app and hand it to the system installer.
     *
     * Every route the checker returned is tried in order: the image bed first, GitHub as the
     * fallback, with the reachability probe deciding which one is actually up right now. The
     * channel in use is shown on the update screen.
     *
     * When the installer needs the "install unknown apps" permission, the system settings page
     * is opened and the user repeats the action after granting it.
     */
    fun downloadAndInstallUpdate() {
        val result = _updateResult.value ?: return
        val routes = result.downloadUrls.ifEmpty {
            listOfNotNull(result.downloadUrl?.let { UpdateRoute(UpdateChannel.GITHUB, it) })
        }
        if (routes.isEmpty()) {
            toastError(R.string.toast_invalid_url)
            return
        }
        if (_downloadState.value.isBusy) return

        viewModelScope.launch {
            _downloadState.value = UpdateDownloadState(isDownloading = true, source = result.source)
            val fileName = AppUpdateManager.apkFileName(result.latestVersion.orEmpty())
            val apkFile = try {
                AppUpdateManager.download(
                    context = app,
                    routes = routes,
                    fileName = fileName,
                    expectedSha256 = result.expectedSha256,
                    onProgress = { downloaded, total ->
                        val percent = if (total > 0L) {
                            ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        _downloadState.value = _downloadState.value.copy(progressPercent = percent)
                    },
                    onSource = { route ->
                        _downloadState.value = _downloadState.value.copy(source = route.channel)
                    },
                )
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to download the update package", e)
                null
            }

            if (apkFile == null) {
                _downloadState.value = UpdateDownloadState(failed = true, source = result.source)
                toastError(R.string.update_download_failed)
                return@launch
            }

            // The dialog stays up across the handover: everything before the system installer runs
            // in the background, so closing it here leaves the user staring at a list with no sign
            // that a privileged install is in flight.
            _downloadState.value = UpdateDownloadState(
                progressPercent = 100,
                source = result.source,
                stage = UpdateInstallStage.PREPARING,
            )
            val installResult = try {
                AppUpdateManager.install(app, apkFile) { stage, percent ->
                    _downloadState.value =
                        _downloadState.value.copy(stage = stage, stagePercent = percent)
                    // The system installer is a screen of its own: once it opens, this
                    // dialog has nothing left to say and steps aside instead of sitting
                    // under it.
                    if (stage == UpdateInstallStage.SYSTEM) _showUpdateDialog.value = false
                }
            } finally {
                // Whatever happened, the dialog must not be left locked on a finished stage.
                _downloadState.value = _downloadState.value.copy(
                    stage = null,
                    stagePercent = UpdateInstallStage.PROGRESS_UNKNOWN,
                )
            }
            _showUpdateDialog.value = false
            if (installResult.detail.isNotBlank()) {
                LogUtil.w(AppConfig.TAG, "更新安装：${installResult.outcome}\n${installResult.detail}")
            }
            when (installResult.outcome) {
                AppUpdateManager.InstallOutcome.INSTALLED_SILENTLY -> {
                    toastSuccess(R.string.update_install_shizuku_done)
                    // The version that was just installed must not stay on the about row as a
                    // "new version available" until the next check rewrites it.
                    MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_AVAILABLE, "")
                    _availableVersion.value = ""
                }

                AppUpdateManager.InstallOutcome.SHIZUKU_PERMISSION_REQUIRED -> {
                    toast(R.string.update_install_shizuku_permission)
                }

                AppUpdateManager.InstallOutcome.PERMISSION_REQUIRED -> {
                    toast(R.string.update_install_permission_required)
                }

                // 安装失败必须说清是哪一步、为什么：`pm` / 通道的原话在这里，写"下载失败"就
                // 等于把签名冲突、版本降级、目录读不到全糊成同一句话。
                AppUpdateManager.InstallOutcome.FAILED -> {
                    toastError(installResult.detail.ifBlank { getString(R.string.update_download_failed) })
                }

                AppUpdateManager.InstallOutcome.INSTALLER_OPENED -> Unit
            }
        }
    }

    fun dismissUpdateDialog() {
        if (_downloadState.value.isBusy) return
        _showUpdateDialog.value = false
    }
}
