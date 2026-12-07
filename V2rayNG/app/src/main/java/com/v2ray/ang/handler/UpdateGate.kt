package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil

/**
 * 自动更新的两道闸门，落盘在设置里。
 *
 * 它们回答的是同一个问题：**这一版还要不要再自动下一遍**。答案必须是跨进程的 —— 自动安装失败那条
 * 路的最后一步是结束本应用（交给系统安装器），内存里的计数器每次启动都从 0 开始，于是「下载 → 装不上
 * → 退出 → 再打开 → 再下载」可以无限循环。参考项目线上实测同一台机器同一版本下载 41 次，就是这么来的。
 */
object UpdateGate {

    /** 上次自动安装失败的版本；下一次启动只提示一句，不再自动下载。 */
    fun skippedVersion(): String =
        MmkvManager.decodeSettingsString(AppConfig.PREF_UPDATE_SKIPPED_VERSION, "").orEmpty().trim()

    fun markSkipped(version: String) {
        val label = version.trim()
        if (label.isEmpty()) return
        MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_SKIPPED_VERSION, label)
        LogUtil.i(AppConfig.TAG, "更新：$label 自动安装过但没装上，记下，之后停在「可下载」")
    }

    fun clearSkipped() {
        MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_SKIPPED_VERSION, "")
    }

    /** 「运行时没就绪」失败了几次（跨进程）。 */
    fun failureCounts(): Map<String, Int> =
        UpdatePolicy.parseInstallFailureCounts(
            MmkvManager.decodeSettingsString(AppConfig.PREF_UPDATE_INSTALL_FAILURES, "")
        )

    fun failureCount(label: String): Int = failureCounts()[label] ?: 0

    /** 这一版失败次数加一，回答加完之后的值。 */
    fun bumpFailure(label: String): Int {
        val counts = failureCounts().toMutableMap()
        val next = (counts[label] ?: 0) + 1
        counts[label] = next
        persist(counts)
        LogUtil.w(AppConfig.TAG, "更新：$label 自动安装失败次数 = $next")
        return next
    }

    /** 装上了就把这一版的计数清掉，别留到下一次误伤。 */
    fun clearFailure(label: String) {
        val counts = failureCounts()
        if (!counts.containsKey(label)) return
        persist(counts - label)
    }

    private fun persist(counts: Map<String, Int>) {
        MmkvManager.encodeSettings(
            AppConfig.PREF_UPDATE_INSTALL_FAILURES,
            UpdatePolicy.formatInstallFailureCounts(counts)
        )
    }
}
