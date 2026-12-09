package com.v2ray.ang.handler

import android.util.Log

/**
 * 会话生命周期的日志分区：连接开关、切换节点、选择/修改策略。
 *
 * 与核心「日志级别」解耦：这几类事件直接写进 logcat，不经过 [com.v2ray.ang.util.LogUtil] 的
 * 级别闸门——即使核心日志级别设成 warning 或 none，它们也照常记录，因为它们就是排查
 * 「连不上 / 切不动 / 策略不生效」的全部依据。
 *
 * 日志页按行内的 `[POWER]` / `[NODE]` / `[STRATEGY]` 关键词分到对应分类；行首的
 * `MM-DD HH:mm:ss.mmm` 由 `logcat -v time` 提供，是每个事件的精确发生时间。
 */
object SwitchLog {
    const val TAG = "Switch"

    /** 连接开关。`detail` 附带当前出口备注，便于把一次开关和具体节点对上。 */
    fun power(on: Boolean, detail: String = "") {
        val line = buildString {
            append("[POWER] ")
            append(if (on) "on" else "off")
            if (detail.isNotBlank()) {
                append(" · ")
                append(detail)
            }
        }
        Log.i(TAG, line)
    }

    /** 切换节点 / 策略组。 */
    fun node(detail: String) = Log.i(TAG, "[NODE] $detail")

    /** 默认策略组自动切换节点：leastPing 探测超时/降级后换到下一个。 */
    fun autoSwitch(from: String, to: String) = Log.i(TAG, "[NODE] [AUTO] $from → $to")

    /** 观测探针结果：某成员存活/延迟 或 死亡原因。 */
    fun probe(tag: String, alive: Boolean, delayMs: Long, reason: String = "") {
        val line = if (alive) {
            "[NODE] [PROBE] $tag alive ${delayMs}ms"
        } else {
            "[NODE] [PROBE] $tag dead" + if (reason.isNotBlank()) " · $reason" else ""
        }
        Log.i(TAG, line)
    }

    /** 选择 / 修改策略（负载均衡类型）。 */
    fun strategy(detail: String) = Log.i(TAG, "[STRATEGY] $detail")

    /** 启动失败等需要醒目标出的异常。 */
    fun error(detail: String, t: Throwable? = null) {
        if (t == null) {
            Log.e(TAG, "[ERROR] $detail")
        } else {
            Log.e(TAG, "[ERROR] $detail", t)
        }
    }
}
