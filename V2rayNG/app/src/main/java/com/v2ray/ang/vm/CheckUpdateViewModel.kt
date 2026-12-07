package com.v2ray.ang.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.UpdateDownloadState
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 更新页的状态适配器。
 *
 * 检查、下载、安装本身住在 [UpdateCenter] 里（启动自动更新和这一页共用同一份实现）；这个 ViewModel
 * 只做两件事：把用户动作转成 [UpdateCenter] 的调用，把它的状态翻译成这张对话框要画的字段。这样
 * 自动下载进来时，更新页上的进度条照样在动 —— 上一版两条路各写一遍，自动那条从不告诉页面。
 */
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

    /** 下完等一句话的那一版（「安装前确认」开着时）。 */
    private val _pendingConfirm = MutableStateFlow<UpdateCenter.State.ReadyToInstall?>(null)
    val pendingConfirm: StateFlow<UpdateCenter.State.ReadyToInstall?> = _pendingConfirm.asStateFlow()

    /**
     * What the silent-install route grants right now, read off Shizuku.
     *
     * The dialog shows this before the tap: "the update opened the system installer" is
     * otherwise a mystery the user cannot resolve from the screen that showed it.
     */
    private val _installAccess = MutableStateFlow<ShizukuInstaller.Access?>(null)
    val installAccess: StateFlow<ShizukuInstaller.Access?> = _installAccess.asStateFlow()

    /** 这一趟是不是人手点的：只有手点那次才让对话框自己弹出来、才给「已是最新」这类反馈。 */
    private var manualCheck = false

    val versionText: String by lazy {
        val libVersion = CoreNativeManager.getLibVersion()
        "v${BuildConfig.VERSION_NAME} ($libVersion)"
    }

    init {
        viewModelScope.launch {
            UpdateCenter.state.collect { state -> applyState(state) }
        }
        viewModelScope.launch {
            UpdateCenter.pendingConfirm.collect { ready -> _pendingConfirm.value = ready }
        }
    }

    fun toggleCheckPreRelease(enabled: Boolean) {
        _checkPreRelease.value = enabled
        MmkvManager.encodeSettings(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, enabled)
        // 关掉开发版通道就等于关掉自动下载：正在下的那一份也该停，而不是继续替用户下完。
        if (!enabled) UpdateCenter.onAutoDownloadDisabled()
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
     * [autoInstall] is the automatic path: a newer build is downloaded and handed to the installer
     * without another confirm — unless "confirm before installing" is on, in which case the dialog
     * waits for the tap.
     */
    fun checkForUpdates(autoInstall: Boolean = false) {
        // One check at a time, and not while a download is in flight: a check landing during a
        // download would reset the progress state and let the old download's callbacks fight the new
        // one for the dialog.
        if (isLoading.value || _downloadState.value.isBusy) return
        manualCheck = !autoInstall
        refreshInstallAccess()
        launchLoading {
            UpdateCenter.check(app, viewModelScope, auto = autoInstall, notify = !autoInstall)
        }
    }

    /**
     * The about page's automatic pass: "opening this page is the check now event".
     *
     * It is the same implementation the start-up poll uses ([UpdateCenter.checkOnEnter]) and it
     * carries its own one-minute throttle, so switching back and forth between settings and this
     * page cannot spend the check on every recomposition.
     *
     * [force] is for the switch itself: turning auto-update on should act right away instead of
     * waiting for the next visit to the page.
     */
    fun autoUpdateCheck(force: Boolean = false) {
        if (force) {
            if (!UpdateCenter.autoUpdateEnabled()) return
            viewModelScope.launch {
                UpdateCenter.check(app, viewModelScope, auto = true, notify = false)
            }
            return
        }
        viewModelScope.launch { UpdateCenter.checkOnEnter(app, viewModelScope) }
    }

    /**
     * Download the release package in-app and hand it to the installer.
     *
     * Automatic and manual downloads are the same call: the only difference is the [UpdateCenter]
     * gate that refuses to auto-download a build whose automatic install already failed.
     */
    fun downloadAndInstallUpdate() {
        val result = _updateResult.value ?: return
        if (_downloadState.value.isBusy) return
        manualCheck = true
        UpdateCenter.startDownload(app, viewModelScope, result, auto = false)
    }

    /** 「安装前确认」对话框里点了「安装」。 */
    fun installPending() {
        viewModelScope.launch { UpdateCenter.confirmPending(app, viewModelScope) }
    }

    /** 「以后再说」：这一版不再自动装，下次启动只提示、不重下。 */
    fun postponePending() {
        val ready = _pendingConfirm.value ?: return
        UpdateCenter.postpone(ready)
    }

    fun dismissUpdateDialog() {
        if (_downloadState.value.isBusy) return
        manualCheck = false
        _showUpdateDialog.value = false
        _downloadState.value = UpdateDownloadState()
    }

    /**
     * [UpdateCenter] 的状态 → 这张对话框画的字段。
     *
     * 自动路径（不是这一页点的）只更新数据，不抢屏幕：用户没点任何东西的时候弹一个模态框，正是
     * 参考项目里被投诉过的「我明明关了它还是自己下」的另一半。
     */
    private fun applyState(state: UpdateCenter.State) {
        when (state) {
            is UpdateCenter.State.Idle -> {
                if (!_downloadState.value.isBusy) _showUpdateDialog.value = false
            }

            is UpdateCenter.State.Checking -> Unit

            is UpdateCenter.State.Latest -> {
                _availableVersion.value = ""
                if (manualCheck) toastSuccess(R.string.update_already_latest_version)
            }

            is UpdateCenter.State.Available -> {
                _updateResult.value = state.result
                _availableVersion.value = state.version
                _downloadState.value = UpdateDownloadState(source = state.result.source)
                if (manualCheck) _showUpdateDialog.value = true
            }

            is UpdateCenter.State.Failed -> {
                if (manualCheck) toastError(R.string.toast_failure)
            }

            is UpdateCenter.State.Downloading -> {
                _downloadState.value = UpdateDownloadState(
                    isDownloading = true,
                    progressPercent = state.percent,
                    source = state.source,
                )
                if (manualCheck) _showUpdateDialog.value = true
            }

            is UpdateCenter.State.ReadyToInstall -> {
                _downloadState.value = UpdateDownloadState(progressPercent = 100)
                if (manualCheck) _showUpdateDialog.value = true
            }

            is UpdateCenter.State.Installing -> {
                _downloadState.value = UpdateDownloadState(
                    progressPercent = 100,
                    stage = state.stage,
                    stagePercent = state.percent,
                )
                if (manualCheck) _showUpdateDialog.value = true
            }

            is UpdateCenter.State.HandedOff -> {
                _showUpdateDialog.value = false
            }

            is UpdateCenter.State.FailedWith -> {
                LogUtil.w(AppConfig.TAG, "更新失败：${state.reason}")
                _downloadState.value = UpdateDownloadState(failed = true)
                if (manualCheck) _showUpdateDialog.value = true
            }
        }
    }
}
