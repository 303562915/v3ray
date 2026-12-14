package com.v2ray.ang.handler

import com.v2ray.ang.util.LogUtil

/**
 * 更新链路的日志分区。
 *
 * 为什么单开两个 tag：更新出问题时（下不动、装不上、被商店拒），用户能在日志页里只看这一段，
 * 而不是在几千行内核日志里翻。参考项目用的是同样的做法（`Update` / `Route` 两个 tag），所以两边的
 * 日志习惯一致：`Update` 说「这一步发生了什么」，`Route` 说「这一趟走的是哪条线（图床 / GitHub）」
 * —— 换源、掉回 GitHub 都会在 `Route` 上留一行，正好解释「为什么慢」。
 *
 * 没有后端可以上报（参考项目会 POST 到它自己的服务器），所以这些日志就是排查的全部依据：检查、
 * 下载、安装、交给安装器，每一段结束都留一行带结果的记录。
 */
object UpdateLog {

    /** 安装诊断子分类，保持主 tag=Update，日志页仍能统一筛选。 */
    const val INSTALL_PREFIX = "软件更新安装 · "

    /** 更新这一整条链路：检查、下载、安装、闸门。 */
    const val TAG = "Update"

    /** 这一趟走的是哪条线路：图床 / GitHub、直连 / 代理。 */
    const val ROUTE_TAG = "Route"

    fun i(message: String) = LogUtil.i(TAG, message)
    fun i(message: String, error: Throwable) = LogUtil.i(TAG, message, error)
    fun w(message: String) = LogUtil.w(TAG, message)
    fun w(message: String, error: Throwable) = LogUtil.w(TAG, message, error)
    fun e(message: String) = LogUtil.e(TAG, message)
    fun e(message: String, error: Throwable) = LogUtil.e(TAG, message, error)

    fun installI(message: String) = i(INSTALL_PREFIX + message)
    fun installW(message: String) = w(INSTALL_PREFIX + message)
    fun installE(message: String) = e(INSTALL_PREFIX + message)
    fun installE(message: String, error: Throwable) = e(INSTALL_PREFIX + message, error)

    /** 一条线路记录：`更新包 · 国内图床`。 */
    fun route(line: String) = LogUtil.i(ROUTE_TAG, line)

    internal fun persistedLines(): List<String> = UpdateLogFile.read()
}
