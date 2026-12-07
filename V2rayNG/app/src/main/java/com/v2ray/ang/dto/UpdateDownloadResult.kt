package com.v2ray.ang.dto

import java.io.File

/**
 * 一次下载进度的回调值。
 *
 * [percent] 是 0..100，[PROGRESS_UNKNOWN] 表示服务器没给长度（这时不画百分比，画不确定进度条）。
 * [bytesPerSecond] 是最近一段时间的实测速度，刚起步或量不出来时是 0。
 *
 * 速度要单独报，是因为「感觉慢」这件事只有数字能对齐：没有它用户只能说「比浏览器慢」，有了就能说
 * 「应用里 0.4 MB/s、浏览器 5 MB/s」，问题立刻有方向（源、代理、还是单流限速）。
 */
data class UpdateProgress(
    val percent: Int,
    val bytesPerSecond: Long = 0L,
) {
    companion object {
        /** 服务器没给 `Content-Length`。 */
        const val PROGRESS_UNKNOWN = -1
    }
}

/** 下载为什么没成。每一条都有自己的句子，页面上不把四种原因糊成「下载失败」。 */
enum class UpdateDownloadFailure {
    /** 请求根本没答上来：DNS、连接被拒、TLS、节点已死。 */
    NETWORK,

    /** 很久没有数据，按卡死处理，不按慢处理。 */
    TIMEOUT,

    /** 字节写不下去：空间不够、目录不可写。 */
    STORAGE,

    /** 换了几个源、下了几轮，字节都对不上清单里的校验值。 */
    CHECKSUM,

    /** 兜底。 */
    UNKNOWN,
}

/** [com.v2ray.ang.handler.AppUpdateManager.download] 的结果。 */
sealed interface UpdateDownloadResult {
    /** 包已经在磁盘上，[bytes] 是它的长度。 */
    data class Done(val file: File, val bytes: Long) : UpdateDownloadResult

    /** 没下完；[reachedPercent] 是停在哪，[PROGRESS_UNKNOWN] 表示不知道。 */
    data class Failed(
        val failure: UpdateDownloadFailure,
        val reachedPercent: Int = UpdateProgress.PROGRESS_UNKNOWN,
    ) : UpdateDownloadResult

    /**
     * 慢到不值得再等，被主动停掉了；已下的字节留在磁盘上，下一次续传。
     *
     * 和 [Failed] 分开，是因为接下来的动作不一样：失败是「换个源/等一会儿再试」，太慢是「别耗了，
     * 去下载页」。
     */
    data class TooSlow(val reachedPercent: Int = UpdateProgress.PROGRESS_UNKNOWN) : UpdateDownloadResult
}
