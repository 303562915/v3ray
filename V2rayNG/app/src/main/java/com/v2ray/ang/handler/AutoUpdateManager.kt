package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.toast
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 启动后的自动更新：应用在前台时每 [UpdatePolicy.POLL_INTERVAL_MILLIS] 问一次发布清单。
 *
 * 和上一版的区别（上一版是「启动查一次就结束」）：
 *
 * - **会重复问**：开一次 App 就错过整个会话期间发布的版本，而一直开着 App 的人恰恰最想不重启就拿到
 *   新版本。轮询只读静态清单（图床 / gh-pages），不吃 GitHub 的匿名 API 配额。
 * - **只在开发版通道跑**：稳定版的人要的是「有新版本自己点」，不是被替着装一个包。
 * - **发现即停**：查到比当前新的版本就交给 [UpdateCenter] 下载并停止轮询 —— 再问也不会让已经在
 *   本地的包更新。
 * - **记住装不上的那一版**：这一版自动安装失败过，只提示一句、继续轮询，下一版仍然正常下载。
 */
object AutoUpdateManager {

    private var pollJob: Job? = null

    /** 这一版已经提示过「自动安装暂停」，同一轮会话不再重复说。 */
    private val warnedSkipped = mutableSetOf<String>()

    /**
     * 开始轮询；已经在跑就什么也不做。
     *
     * 循环本身不判断「应用是否可见」：调用方（`MainActivity` 的 onStart / onStop）用 [stopPolling]
     * 表达这件事，省掉一个需要同步的可见性状态。
     */
    fun startPolling(context: Context, scope: CoroutineScope) {
        if (pollJob?.isActive == true) return
        if (!UpdateCenter.autoDownloadAllowed()) {
            LogUtil.i(AppConfig.TAG, "启动自动更新：开关关着（或不是开发版通道），不轮询")
            return
        }
        LogUtil.i(
            AppConfig.TAG,
            "启动自动更新：开始轮询（每 ${UpdatePolicy.POLL_INTERVAL_MILLIS} ms）"
        )
        pollJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                // 开关可能在轮询途中被关掉：每一轮都重新问，而不是只在启动时读一次。
                if (!UpdateCenter.autoDownloadAllowed()) {
                    LogUtil.i(AppConfig.TAG, "自动更新已关闭：停止轮询")
                    return@launch
                }
                try {
                    val result = UpdateCenter.poll()
                    if (result != null && result.hasUpdate) {
                        val version = result.latestVersion.orEmpty()
                        LogUtil.i(AppConfig.TAG, "轮询发现新版本：$version")
                        if (version == UpdateGate.skippedVersion()) {
                            // 这一版自动装过、没装上：说一句就够，**但不能 return** —— 那会让之后整个
                            // 会话都不再查更新，用户就再也收不到「下一版已经好了」的提示。
                            if (warnedSkipped.add(version)) {
                                withContext(Dispatchers.Main) {
                                    context.toast(
                                        context.getString(
                                            R.string.update_auto_install_paused,
                                            version
                                        )
                                    )
                                }
                            }
                            delay(UpdatePolicy.POLL_INTERVAL_MILLIS)
                            continue
                        }
                        if (UpdatePolicy.failureGateClosed(
                                UpdateGate.failureCounts(),
                                version
                            )
                        ) {
                            LogUtil.i(
                                AppConfig.TAG,
                                "轮询发现 $version，但失败次数到顶：停在「可下载」等手点"
                            )
                            delay(UpdatePolicy.POLL_INTERVAL_MILLIS)
                            continue
                        }
                        // 下载、进度、安装全在 UpdateCenter 里；它会把状态写给更新页。
                        UpdateCenter.startDownload(context, scope, result, auto = true)
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 下一次轮询就是重试：自动路径失败不说话。
                    LogUtil.w(AppConfig.TAG, "轮询更新失败（下一次再试）", e)
                }
                delay(UpdatePolicy.POLL_INTERVAL_MILLIS)
            }
        }
    }

    /** 应用离开前台：停掉轮询。回到前台由 [startPolling] 重新起一条。 */
    fun stopPolling() {
        if (pollJob?.isActive != true) return
        pollJob?.cancel()
        pollJob = null
        LogUtil.i(AppConfig.TAG, "自动更新：应用不在前台，停止轮询")
    }
}
