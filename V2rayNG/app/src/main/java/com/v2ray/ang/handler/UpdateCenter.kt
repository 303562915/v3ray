package com.v2ray.ang.handler

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.CheckUpdateResult
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateDownloadFailure
import com.v2ray.ang.dto.UpdateDownloadResult
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.dto.UpdateProgress
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastError
import com.v2ray.ang.extension.toastSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 更新这一整块的唯一实现：查、下、装、留痕，以及关于页与顶栏共用的那一份状态。
 *
 * 为什么要有它：以前启动时的自动更新和更新页的点击各写了一遍检查、下载和安装，两边状态互不相通 ——
 * 自动下载时页面上什么也不显示，看起来像「没在更新」；失败之后也没有人记得这一版已经失败过，于是
 * 下一次启动原样再来一遍。现在两条路走的是同一份代码、同一个 [state]。
 *
 * 安装的失败分两种（见 [AppUpdateManager.InstallResult.notReady]）：运行时那一刻没就绪的，这一版
 * **不算装不上** —— 不进「暂停自动安装」、不甩给系统安装器，等一会儿自己再试；只有 `pm` 真的拒绝
 * 了这个包，才按旧兜底走。
 */
object UpdateCenter {

    /** 更新这件事在界面上能被看到的所有形态。自动路径和手点路径都改这一个。 */
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object Latest : State

        /** 查到了新版本，还没开始下；点一下卡片就是「开始下载」。 */
        data class Available(val version: String, val result: CheckUpdateResult) : State

        /** 检查失败（网络、清单坏了、没有发布）。 */
        data class Failed(val reason: String) : State

        /**
         * 这个包由应用商店安装，更新归商店管。
         *
         * 商店签的是它自己的证书，本仓库的包盖不上去 —— 这不是「失败」，所以不重试、不下载。
         */
        data object StoreManaged : State

        data class Downloading(
            val version: String,
            val percent: Int,
            val source: UpdateChannel?,
            val bytesPerSecond: Long = 0L,
        ) : State

        /** 包已经下完，等一句话（「安装前确认」开着时才这样）。 */
        data class ReadyToInstall(val version: String, val apkFile: File) : State

        data class Installing(
            val version: String,
            val apkFile: File,
            val stage: UpdateInstallStage?,
            val percent: Int = UpdateInstallStage.PROGRESS_UNKNOWN,
        ) : State

        /** 静默安装被拒，包交给了系统安装器。 */
        data class HandedOff(val version: String) : State

        /** 下载或安装没成；[downloadFailure] 非空表示是下载那一步失败。 */
        data class FailedWith(
            val reason: String,
            val downloadFailure: UpdateDownloadFailure? = null,
        ) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    /** 下完等一句话的那一版；「安装前确认」开着时由界面弹对话框。 */
    private val _pendingConfirm = MutableStateFlow<State.ReadyToInstall?>(null)
    val pendingConfirm: StateFlow<State.ReadyToInstall?> = _pendingConfirm.asStateFlow()

    /**
     * 最近几个版本的更新要点，关于页那张「最近更新」画的就是它。
     *
     * 空的两种含义：还没读过（[loadHistory] 才会去读），或者这份清单没有发布说明可读。页面在这种
     * 情况下不画这张卡片，而不是先画一个「正在加载」再换成空白。
     */
    private val _history = MutableStateFlow<List<UpdateHistoryEntry>>(emptyList())
    val history: StateFlow<List<UpdateHistoryEntry>> = _history.asStateFlow()

    private var historyJob: Job? = null

    private var downloadJob: Job? = null

    /** 正在执行下载，包含同步调用 startDownload 但 Job 尚未创建的短暂窗口。 */
    @Volatile
    private var downloading = false

    /** 下载被取消后，旧 IO 仍可能收尾；确保新下载等旧任务释放文件操作。 */
    private val downloadMutex = Mutex()

    /** 正在下（或刚下完）的那个版本，取消下载之后要退回它，而不是退回一张空白。 */
    private var lastRelease: CheckUpdateResult? = null

    /** 这一趟下载是谁开的：true = 自动，false = 人手点的。只有自动那趟会跟着开关停。 */
    private var downloadAuto = false

    /** 同一时刻只允许一次安装：自动路径和手动路径可能同时走到这里。 */
    private var installing = false

    /** 上一次检查（自动或手动）的时间。 */
    private var lastCheckAt = 0L

    /** 「运行时没就绪」重试的是哪一版、这一轮启动已经重试了几次；换版本就清零。 */
    private var notReadyVersion = ""
    private var notReadyRetries = 0

    /** 自动更新开关；关掉的意思是「别替我下」，包括当下这一份。 */
    fun autoUpdateEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false)

    /**
     * 自动下载只属于开发版通道。
     *
     * 稳定版的人要的是「有新版本就点一下」，不是被替着装一个包；而这里的开发版就是「检查预发布版本」
     * 那条通道（它的清单复用同一个 versionName，喂给稳定版通道会装错包）。同一个判断在轮询和关于页
     * 各用一次，所以放在这里。
     */
    fun autoDownloadAllowed(): Boolean =
        autoUpdateEnabled() &&
            MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)

    private fun confirmBeforeInstall(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false)

    /**
     * 这个包是不是由应用商店装的，更新该不该交给商店。
     *
     * 两条路都要看：本仓库的 `fdroid` flavor 自己就是「由商店分发」的那份包（证书是商店的），而
     * 一个从 F-Droid 装进来的包即使 flavor 不是它，也同样盖不上本仓库的签名 —— 两种都算「归商店管」。
     */
    fun isStoreManaged(context: Context): Boolean {
        if (BuildConfig.DISTRIBUTION == "F-Droid") return true
        val installer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.packageManager.getInstallSourceInfo(context.packageName)
                    .installingPackageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName)
            }
        }.getOrNull().orEmpty()
        return installer.startsWith("org.fdroid") || installer.startsWith("com.android.vending")
    }

    /**
     * 读最近几个版本的更新要点（关于页打开时调一次，换通道时重读）。
     *
     * 只是一个句子列表：读失败就保持空，页面不画这张卡片。这不是更新检查，没有「失败」这个状态
     * 值得写在屏幕上。
     */
    fun loadHistory(scope: CoroutineScope, force: Boolean = false) {
        if (!force && (historyJob?.isActive == true || _history.value.isNotEmpty())) return
        historyJob?.cancel()
        historyJob = scope.launch(Dispatchers.IO) {
            _history.value = try {
                UpdateCheckerManager.releaseHistory()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }

    /**
     * 换了更新通道：手上这份状态、下到一半的包、等确认的那一版、最近更新，全都是另一个通道的，
     * 先清掉，别把旧通道的版本装到新通道头上。
     */
    fun onChannelChanged() {
        downloading = false
        downloadJob?.cancel()
        lastRelease = null
        _pendingConfirm.value = null
        _history.value = emptyList()
        _state.value = State.Idle
    }

    /**
     * 检查一次。
     *
     * [auto] 说的是这条路径能不能替用户直接下载：启动轮询和「进关于页自己查一次」都是自动的，必须
     * 尊重自动更新开关；人手点「检查更新」永远是明确请求。[notify] 只在人手那次为 true —— 自动那条
     * 路失败不说话，下一次轮询就是重试。
     */
    suspend fun check(
        context: Context,
        scope: CoroutineScope,
        auto: Boolean,
        notify: Boolean = !auto,
    ): State {
        if (installing) return _state.value
        when (_state.value) {
            is State.Checking, is State.Downloading, is State.Installing -> return _state.value
            else -> Unit
        }
        // 商店装的包盖不上本仓库的签名：这不是一次「检查」，也没有可以下载的东西。
        if (isStoreManaged(context)) {
            _state.value = State.StoreManaged
            return _state.value
        }
        lastCheckAt = System.currentTimeMillis()
        _state.value = State.Checking
        val includePreRelease =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_CHECK_UPDATE_PRE_RELEASE, false)
        // 日志形制与参考项目一致：渠道 → 结果（含「是否比当前新」和耗时）→ 决定。
        // 「为什么不自动装」这类问题，靠的就是这三行能连起来读。
        val channelName = if (includePreRelease) "dev" else "stable"
        UpdateLog.i("检查更新（渠道 $channelName）")
        val startedAt = System.currentTimeMillis()
        val result = try {
            UpdateCheckerManager.checkForUpdate(includePreRelease)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateLog.w("检查失败：${e.javaClass.simpleName}（${System.currentTimeMillis() - startedAt} ms）：${e.message}")
            _state.value = State.Failed(e.message.orEmpty())
            if (notify) withContext(Dispatchers.Main) { context.toastError(R.string.toast_failure) }
            return _state.value
        }
        val version = if (result.hasUpdate) result.latestVersion.orEmpty() else ""
        val label = version.ifEmpty { "已是最新" }
        // Remembered for the about page, which shows it instead of asking the network again.
        MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_AVAILABLE, version)
        UpdateLog.i(
            "检查结果：$label（是否比当前新：${result.hasUpdate}，${System.currentTimeMillis() - startedAt} ms）"
        )

        when {
            !result.hasUpdate -> {
                _state.value = State.Latest
                if (notify) {
                    withContext(Dispatchers.Main) {
                        context.toastSuccess(R.string.update_already_latest_version)
                    }
                }
            }

            // 这一版上次自动安装过、没装上：说一句，停在「可下载」等手点。再自动下一遍只是同一份
            // 字节、同一个结果 —— 参考项目线上那台「下载 41 次」的机器就是这么转起来的。
            version == UpdateGate.skippedVersion() -> {
                _state.value = State.Available(version, result)
                if (notify) {
                    withContext(Dispatchers.Main) {
                        context.toast(context.getString(R.string.update_auto_install_paused, version))
                    }
                }
            }

            // 这一版因为「运行时没就绪」失败够多次了：包可能还在本地，再下一遍没有意义。
            UpdatePolicy.failureGateClosed(UpdateGate.failureCounts(), version) -> {
                UpdateLog.i("决定：$version 失败次数到顶，停在「可下载」不自动再下")
                _state.value = State.Available(version, result)
            }

            auto && autoDownloadAllowed() -> {
                _state.value = State.Available(version, result)
                UpdateLog.i("决定：$version 有新版本，自动下载")
                startDownload(context, scope, result, auto = true)
            }

            else -> {
                if (auto) UpdateLog.i("决定：$version 有新版本，自动下载关着，等手点")
                _state.value = State.Available(version, result)
            }
        }
        return _state.value
    }

    /**
     * 进关于页时调用：手上没有正在跑的事、并且一分钟内没查过，就自己查一次。
     *
     * 这样「进这一页就能看到结果」不必先点一下「检查更新」；一分钟的间隔是挡来回切页把检查点光。
     */
    suspend fun checkOnEnter(context: Context, scope: CoroutineScope) {
        when (_state.value) {
            is State.Checking, is State.Downloading, is State.Installing -> return
            else -> Unit
        }
        if (System.currentTimeMillis() - lastCheckAt < UpdatePolicy.ENTER_CHECK_INTERVAL_MS) return
        check(context, scope, auto = autoDownloadAllowed(), notify = false)
    }

    /**
     * 轮询：只读清单（图床 / gh-pages），不碰 GitHub 的匿名 API 配额；失败吞掉，下一次就是重试。
     */
    suspend fun poll(): CheckUpdateResult? = try {
        UpdateCheckerManager.pollForUpdate()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // 轮询失败每次都会说：一条 5 分钟一次的后台请求，失败时一句话都没有，排查时就只剩「它没动静」。
        UpdateLog.w("轮询失败（下一次再试）：${e.javaClass.simpleName}：${e.message}")
        null
    }

    /** 开始下载 [result]：自动发现的版本和手点的版本走同一条路。 */
    @Synchronized
    fun startDownload(
        context: Context,
        scope: CoroutineScope,
        result: CheckUpdateResult,
        auto: Boolean = false,
    ) {
        if (downloading || installing || _state.value is State.Installing || _state.value is State.Downloading) return
        downloading = true
        val version = result.latestVersion.orEmpty()
        // 这个包自动安装失败过好几次：再下一遍只是同一份字节、同一个结果。手点那次不走这道闸。
        if (auto && UpdatePolicy.failureGateClosed(UpdateGate.failureCounts(), version)) {
            downloading = false
            _state.value = State.Available(version, result)
            return
        }
        val routes = result.downloadUrls.ifEmpty {
            listOfNotNull(result.downloadUrl?.let { UpdateRoute(UpdateChannel.GITHUB, it) })
        }
        if (routes.isEmpty()) {
            downloading = false
            _state.value = State.FailedWith(context.getString(R.string.toast_invalid_url))
            return
        }

        // Installing/Downloading 已在入口处挡住；不可 cancel 旧任务再开新任务，否则自动轮询与手点检查
        // 竞态时会同时写同一个 APK 目标路径。
        lastRelease = result
        downloadAuto = auto
        var source: UpdateChannel? = routes.first().channel
        _state.value = State.Downloading(version, UpdateProgress.PROGRESS_UNKNOWN, source, 0L)
        UpdateLog.i(
            "开始下载 $version（自动=$auto，源 ${routes.size} 个：" +
                routes.joinToString(" | ") { "${it.channel.label}=${it.url}" } + "）"
        )
        scope.launch(Dispatchers.Main) {
            context.toast(context.getString(R.string.update_downloading_started))
        }

        downloadJob = scope.launch(Dispatchers.IO) {
            val outcome = try {
                downloadMutex.withLock {
                    AppUpdateManager.download(
                        context = context,
                        routes = routes,
                        fileName = AppUpdateManager.apkFileName(version),
                        expectedSha256 = result.expectedSha256,
                        onSource = { route ->
                            source = route.channel
                            _state.value = State.Downloading(
                                version,
                                UpdateProgress.PROGRESS_UNKNOWN,
                                source,
                                0L
                            )
                        },
                        onProgress = { progress ->
                            _state.value = State.Downloading(
                                version,
                                progress.percent,
                                source,
                                progress.bytesPerSecond
                            )
                            true
                        },
                    )
                }
            } catch (e: CancellationException) {
                downloading = false
                throw e
            } catch (e: Exception) {
                UpdateLog.e("下载更新包失败", e)
                UpdateDownloadResult.Failed(UpdateDownloadFailure.UNKNOWN)
            }

            when (outcome) {
                is UpdateDownloadResult.Done -> {
                    downloading = false
                    UpdateLog.i("下载完成：${outcome.bytes} 字节 → ${outcome.file.absolutePath}")
                    UpdateLog.i("下载完成：$version（${outcome.bytes} 字节）")
                    val ready = State.ReadyToInstall(version, outcome.file)
                    _state.value = ready
                    if (confirmBeforeInstall()) {
                        UpdateLog.i("「安装前确认」开着：等用户点安装（$version）")
                        _pendingConfirm.value = ready
                    } else {
                        install(context, scope, ready, auto = auto)
                    }
                }

                is UpdateDownloadResult.TooSlow -> {
                    downloading = false
                    UpdateLog.w("下载太慢，停掉：$version（停在 ${outcome.reachedPercent}%）")
                    _state.value = State.Available(version, result)
                    withContext(Dispatchers.Main) {
                        context.toast(R.string.update_download_too_slow)
                    }
                    // 自动那趟不跳浏览器 —— 那会在用户没点的时候抢走屏幕；手点那次本来就是他想要的。
                    if (!auto) openDownloadPage(context)
                }

                is UpdateDownloadResult.Failed -> {
                    downloading = false
                    val reason = context.getString(R.string.update_download_failed)
                    UpdateLog.w("下载失败：$version（${outcome.failure}，停在 ${outcome.reachedPercent}%）"
                    )
                    _state.value = State.FailedWith(reason, outcome.failure)
                    withContext(Dispatchers.Main) { context.toastError(R.string.update_download_failed) }
                }
            }
        }
    }

    /** 「安装前确认」对话框里点了「安装」。 */
    suspend fun confirmPending(context: Context, scope: CoroutineScope) {
        val ready = _pendingConfirm.value ?: return
        _pendingConfirm.value = null
        install(context, scope, ready)
    }

    /** 「以后再说」：这一版不再自动装，下次启动只提示、不重下。 */
    fun postpone(ready: State.ReadyToInstall) {
        _pendingConfirm.value = null
        _state.value = State.Idle
        UpdateGate.markSkipped(ready.version)
    }

    /**
     * 「重新尝试」：手点这一个，等于用户的明确意图，两道闸门都要放开 —— 跳过标记，以及那个跨进程
     * 累计的失败次数。只清前一个的话，`check()` 还会因为次数用尽而拒绝自动下载，点了半天还是
     * 「可以下载」。
     */
    suspend fun retrySkipped(context: Context, scope: CoroutineScope) {
        val label = UpdateGate.skippedVersion()
        UpdateGate.clearSkipped()
        if (label.isNotEmpty()) UpdateGate.clearFailure(label)
        check(context, scope, auto = true, notify = true)
    }

    /**
     * 装 [ready]：一次安装只在这里，自动和手动都调它。
     *
     * 「运行时没就绪」是唯一会自己再来一次的失败：等一会儿（20 → 30 → 60 → 120 秒）重试，额度
     * 跨进程记在 [UpdateGate] 里；额度用完就按「这一版装不上」处理，把包交给系统安装器并记下这一版，
     * 下一次启动不再自动下它。
     */
    suspend fun install(
        context: Context,
        scope: CoroutineScope,
        ready: State.ReadyToInstall,
        /** 这一趟是自动那条路起的（自动下载 / 轮询）；只用于日志与「开始自动安装」那一行。 */
        auto: Boolean = false,
    ) {
        if (installing) return
        installing = true
        // 在 `pm install` 替换并结束旧进程前，把这次安装写进 MMKV；新进程启动时再补记结论。
        UpdateInstallReceipt.begin(context, ready.version, if (auto) "auto" else "manual", ready.apkFile.name)
        UpdateInstallReceipt.updateChannel("安装准备中")
        // 「为什么不自动装」的第一条线索就是这里：谁发起的、包在哪、走哪条通道、运行时什么状态。
        UpdateLog.installI("开始安装 version=${ready.version} source=${if (auto) "auto" else "manual"} file=${ready.apkFile.name}")
        _state.value = State.Installing(
            ready.version,
            ready.apkFile,
            UpdateInstallStage.PREPARING,
            UpdateInstallStage.PROGRESS_UNKNOWN,
        )
        withContext(Dispatchers.Main) {
            context.toast(context.getString(R.string.update_installing_version, ready.version))
        }
        val result = try {
            var lastStage: UpdateInstallStage? = null
            AppUpdateManager.install(context, ready.apkFile) { stage, percent ->
                // 只记阶段变化：推送阶段每 18 KB 回调一次，逐条写会把整页日志冲掉。
                if (stage != lastStage) {
                    UpdateLog.installI("阶段=$stage${if (percent >= 0) " $percent%" else ""}")
                    lastStage = stage
                }
                _state.value = State.Installing(ready.version, ready.apkFile, stage, percent)
            }
        } catch (e: CancellationException) {
            installing = false
            throw e
        } catch (e: Exception) {
            UpdateLog.installE("更新安装异常", e)
            installing = false
            _state.value = State.FailedWith(e.message.orEmpty())
            return
        }

        when {
            result.outcome == AppUpdateManager.InstallOutcome.INSTALLED_SILENTLY -> {
                // 装上了：这一版的失败计数立刻清掉，别留到下一次误伤。
                UpdateGate.clearFailure(ready.version)
                UpdateGate.clearSkipped()
                MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_AVAILABLE, "")
                UpdateLog.installI("静默安装成功 version=${ready.version}")
                // 包已经替换了应用本身，留着只是再占 30–75 MB。失败 / 交给安装器的那两路不删：
                // 那时它是用户唯一的退路。
                AppUpdateManager.deleteDownloadedPackage(ready.apkFile)
                _state.value = State.Idle
                withContext(Dispatchers.Main) {
                    context.toastSuccess(R.string.update_install_shizuku_done)
                }
                installing = false
                // 这个 APK 已经替换了正在运行的这个包：立刻消失和崩溃在用户眼里没有区别。
                delay(UpdatePolicy.INSTALL_DONE_LINGER_MILLIS)
                restartAfterInstall()
            }

            result.notReady -> {
                // 环境没就绪：这个包本身没问题。记一笔，等一下自己再来一次。
                val wait = noteNotReady(ready.version)
                UpdateLog.installW(if (wait > 0L) {
                        "运行时未就绪，${wait} ms 后重试：${result.detail}"
                    } else {
                        "运行时重试额度用尽：${result.detail}"
                    }
                )
                _state.value = State.ReadyToInstall(ready.version, ready.apkFile)
                installing = false
                if (wait > 0L) {
                    // 屏幕上必须给出原因（第一条通道的原话），否则看起来就是「点了安装、什么也没发生」。
                    val reason = UpdatePolicy.firstReason(result.detail)
                    if (reason.isNotBlank()) {
                        withContext(Dispatchers.Main) {
                            context.toast(
                                context.getString(R.string.update_install_failed_reason, reason)
                            )
                        }
                    }
                    scope.launch {
                        delay(wait)
                        // 这中间用户可能自己点了「以后再说」，也可能换了版本：只在卡片还停在
                        // 「已下载」时才续上。
                        val now = _state.value
                        if (now is State.ReadyToInstall && now.version == ready.version) {
                            install(context, scope, ready, auto = auto)
                        }
                    }
                } else {
                    markSkippedAndHandOff(context, ready, result, requestInstaller = true)
                }
            }

            else -> markSkippedAndHandOff(context, ready, result, requestInstaller = false)
        }
    }

    /**
     * 这一版不再自动装：记下来、记一笔失败次数，然后把已经在本地的包交给系统安装器。
     *
     * 不再退回「可以下载」那张卡片：包就在手机里，再下一遍只是同一份字节。交给系统安装器也不等于
     * 装上了，所以状态停在 [State.HandedOff] 或 [State.FailedWith]。
     */
    private suspend fun markSkippedAndHandOff(
        context: Context,
        ready: State.ReadyToInstall,
        result: AppUpdateManager.InstallResult,
        requestInstaller: Boolean,
    ) {
        val installerOpened = when (result.outcome) {
            AppUpdateManager.InstallOutcome.INSTALLER_OPENED -> true
            AppUpdateManager.InstallOutcome.PERMISSION_REQUIRED,
            AppUpdateManager.InstallOutcome.SHIZUKU_PERMISSION_REQUIRED -> false
            AppUpdateManager.InstallOutcome.FAILED ->
                requestInstaller && AppUpdateManager.requestInstall(context, ready.apkFile)
            else -> false
        }
        when {
            installerOpened -> {
                UpdateInstallReceipt.updateChannel("系统安装器")
                UpdateInstallReceipt.finishWithoutInstall("系统安装器")
                UpdateGate.markSkipped(ready.version)
                UpdateLog.installI("系统安装器已打开 version=${ready.version}")
                _state.value = State.HandedOff(ready.version)
                withContext(Dispatchers.Main) {
                    context.toast(context.getString(R.string.update_install_handed_off, ready.version))
                }
            }

            result.outcome == AppUpdateManager.InstallOutcome.PERMISSION_REQUIRED ||
                result.outcome == AppUpdateManager.InstallOutcome.SHIZUKU_PERMISSION_REQUIRED -> {
                UpdateLog.installW("安装权限未准备好，留在已下载状态；用户继续时只提示一次权限要求 version=${ready.version}")
                _state.value = State.ReadyToInstall(ready.version, ready.apkFile)
                if (result.outcome == AppUpdateManager.InstallOutcome.PERMISSION_REQUIRED) {
                    withContext(Dispatchers.Main) {
                        context.toast(R.string.update_install_permission_required)
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        context.toast(R.string.update_install_shizuku_permission)
                    }
                }
            }

            else -> {
                UpdateLog.installW("静默安装失败，安装器未接收 APK version=${ready.version} detail=${result.detail}")
                UpdateGate.markSkipped(ready.version)
                UpdateGate.bumpFailure(ready.version)
                _state.value = State.FailedWith(
                    context.getString(R.string.update_install_kept_local, ready.version)
                )
                withContext(Dispatchers.Main) { context.toastError(R.string.update_install_refused) }
            }
        }
        installing = false
    }

    /**
     * 记一次「运行时没就绪」，回答下一次该等多久；0 表示不再自动试。
     *
     * 额度要跨进程算：这一条以前只在内存里数，而「装不上」那条路最后一步恰恰是让应用退出 ——
     * 用户再打开，计数器又是 0，于是再等一轮、再失败、再退出。
     */
    private fun noteNotReady(version: String): Long {
        if (notReadyVersion != version) {
            notReadyVersion = version
            notReadyRetries = 0
        }
        val used = UpdateGate.failureCount(version) + notReadyRetries
        val wait = UpdatePolicy.notReadyRetryDelay(used)
        if (wait <= 0L) return 0L
        notReadyRetries += 1
        return wait
    }

    /** 停掉正在跑的下载；状态退回「可以下载」那个版本，而不是一张空白。 */
    fun cancelDownload() {
        if (_state.value !is State.Downloading) return
        downloading = false
        downloadJob?.cancel()
        downloadAuto = false
        val release = lastRelease
        _state.value = release?.let {
            State.Available(it.latestVersion.orEmpty(), it)
        } ?: State.Idle
    }

    /**
     * 自动下载开关被关掉：如果正在下的那一趟就是自动开的，就停下。
     *
     * 关开关的意思是「别替我下」，包括当下这一份；人手点的那一趟不受影响。
     */
    fun onAutoDownloadDisabled() {
        if (!downloadAuto || _state.value !is State.Downloading) return
        UpdateLog.i("自动下载已关闭：停掉正在跑的这一趟")
        cancelDownload()
    }

    fun openDownloadPage(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(AppConfig.APP_UPDATE_PAGE_URL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { UpdateLog.w("打不开下载页：$it") }
    }

    /**
     * 安装替换了正在运行的这个包，先让「装上了」那句话被看见，再结束本进程。
     *
     * 核心服务跑在 `:daemon` 进程里，结束界面进程不会断掉已经建立的连接。
     */
    private fun restartAfterInstall() {
        Process.killProcess(Process.myPid())
    }
}
