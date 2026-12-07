package com.v2ray.ang.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.core.CoreNativeManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.handler.UpdateHistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 关于页的更新入口：把用户动作转成 [UpdateCenter] 的调用。
 *
 * 检查、下载、安装本身住在 [UpdateCenter] 里（启动自动更新和这一页共用同一份实现与状态），这个
 * ViewModel 只是把那份状态和这几下动作接给 Compose。上一版这一页自己写了一遍下载和安装，于是
 * 自动下载进来时页面上什么都看不到。
 */
class CheckUpdateViewModel(application: Application) : BaseViewModel(application) {

    private val _checkPreRelease = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)
    )
    val checkPreRelease: StateFlow<Boolean> = _checkPreRelease.asStateFlow()

    /** 更新链路的唯一状态；卡片和顶栏画的是同一份。 */
    val state: StateFlow<UpdateCenter.State> = UpdateCenter.state

    /** 最近几个版本的更新要点；空 = 还没读，或者这份清单没有说明。 */
    val history: StateFlow<List<UpdateHistoryEntry>> = UpdateCenter.history

    /** 下完等一句话的那一版（「安装前确认」开着时）。 */
    val pendingConfirm: StateFlow<UpdateCenter.State.ReadyToInstall?> = UpdateCenter.pendingConfirm

    /**
     * What the silent-install route grants right now, read off Shizuku.
     *
     * The page shows this before the tap: "the update opened the system installer" is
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
        // 换了通道：手上那份状态属于另一个通道，先清掉；正在下的那一趟如果是自动开的也停下。
        UpdateCenter.onChannelChanged()
        if (!enabled) UpdateCenter.onAutoDownloadDisabled()
        loadHistory(force = true)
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
     * 手上点「检查更新」：查到新版本**直接开始下载**（那本来就是明确请求），随后按「安装前确认」
     * 决定是装还是等一句话。
     */
    fun check() {
        if (isLoading.value) return
        refreshInstallAccess()
        launchLoading {
            UpdateCenter.check(app, viewModelScope, auto = false, notify = true)
        }
    }

    /** 卡片上点了「去下载 / 重新尝试」：从「可以下载」进到下载。 */
    fun startDownload() {
        val current = state.value
        val result = (current as? UpdateCenter.State.Available)?.result ?: return
        UpdateCenter.startDownload(app, viewModelScope, result, auto = false)
    }

    /** 卡片上点了「停止」：停在「可以下载」，已下的字节留着。 */
    fun cancelDownload() {
        UpdateCenter.cancelDownload()
    }

    /**
     * 「重新尝试」：把这一版的跳过标记和失败次数都清掉，再查一次。
     *
     * 只清跳过标记是不够的 —— `check()` 还会因为次数用尽而拒绝自动下载，点了半天还是「可以下载」。
     */
    fun retrySkipped() {
        viewModelScope.launch { UpdateCenter.retrySkipped(app, viewModelScope) }
    }

    /**
     * 卡片上点了「安装」：包已经下完在本地，直接进安装。
     *
     * 「已下载」这一行点下去以前是「再查一次」——查完还是同一版，屏幕上什么都没变，读起来就是
     * 「它一直在这等、也不装」。
     */
    fun installReady() {
        val ready = (state.value as? UpdateCenter.State.ReadyToInstall) ?: return
        // 安装要读包、问包管理器、可能还要等 Shizuku 绑定：放到 IO 上，别卡主线程。
        viewModelScope.launch(Dispatchers.IO) { UpdateCenter.install(app, viewModelScope, ready) }
    }

    /** 读「最近更新」；关于页打开时调一次，换通道时强制重读。 */
    fun loadHistory(force: Boolean = false) {
        UpdateCenter.loadHistory(viewModelScope, force)
    }

    /**
     * 这一页进来时的自动那一次：一分钟内查过就不重复；查到新版本会直接开始下载，所以卡片上立刻
     * 就是进度条。「自动下载更新包」关着的时候只查不下，停在「可以下载」等人点。
     */
    fun autoUpdateCheck(force: Boolean = false) {
        if (force) {
            viewModelScope.launch {
                UpdateCenter.check(app, viewModelScope, auto = true, notify = false)
            }
            return
        }
        viewModelScope.launch { UpdateCenter.checkOnEnter(app, viewModelScope) }
    }

    /** 「安装前确认」对话框里点了「安装」。 */
    fun installPending() {
        viewModelScope.launch(Dispatchers.IO) { UpdateCenter.confirmPending(app, viewModelScope) }
    }

    /** 「以后再说」：这一版不再自动装，下次启动只提示、不重下。 */
    fun postponePending() {
        val ready = pendingConfirm.value ?: return
        UpdateCenter.postpone(ready)
    }
}
