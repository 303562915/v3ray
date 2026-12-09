package com.v2ray.ang.handler

import android.util.Log

/**
 * 测速（体检）专用日志分区。
 *
 * 与 [SwitchLog] 同一套思路：直接写 logcat、带 `[PROBE]` 关键词，日志页按关键词分到「测速」分类，
 * 不受核心日志级别影响。排查「测了半天一个都没结果」时，这里应当能看出每个节点死在哪一步：
 * 端口、配置、核心启动、真连接延迟、IP 查询、下载。
 *
 * 不记录服务器地址、UUID、密码等凭据；节点只写备注（截断）与 GUID。
 */
object ProbeLog {
    const val TAG = "Probe"

    private fun nodeLabel(guid: String, remarks: String?): String {
        val name = remarks?.trim().orEmpty().take(32).ifBlank { "<unnamed>" }
        return "$name ($guid)"
    }

    /** 一个节点开始体检。 */
    fun start(guid: String, remarks: String?, protocol: String?) {
        Log.i(TAG, "[PROBE] start ${nodeLabel(guid, remarks)} type=$protocol")
    }

    /** TCP 预检结果；[millis] <= 0 表示端口不通。 */
    fun tcp(guid: String, millis: Long) {
        Log.i(TAG, "[PROBE] tcp ${nodeLabel(guid, null)} = ${if (millis > 0) "${millis}ms" else "timeout"}")
    }

    /** 配置生成结果。 */
    fun config(guid: String, ok: Boolean, detail: String = "") {
        Log.i(TAG, "[PROBE] config ${nodeLabel(guid, null)} = ${if (ok) "ok" else "fail $detail"}")
    }

    /** 核心启动与端口就绪。 */
    fun core(guid: String, ready: Boolean, waitedMs: Long) {
        Log.i(TAG, "[PROBE] core ${nodeLabel(guid, null)} = ${if (ready) "ready" else "not-ready"} ${waitedMs}ms")
    }

    /** 真连接延迟的 5 次采样汇总。 */
    fun delay(guid: String, medianMillis: Long, lossPercent: Int, samples: List<Long>) {
        Log.i(
            TAG,
            "[PROBE] delay ${nodeLabel(guid, null)} median=${medianMillis}ms loss=$lossPercent% " +
                "samples=${samples.joinToString(",")}"
        )
    }

    /** 出口信息查询结果；不写 IP，只写国家与线路类型。 */
    fun geo(guid: String, ok: Boolean, country: String?, quality: String?) {
        Log.i(
            TAG,
            "[PROBE] geo ${nodeLabel(guid, null)} = ${if (ok) "ok $country $quality" else "fail"}"
        )
    }

    /** 下载测速结果；[stage] 是 quick / deep，附带字节数、耗时与命中的目标。 */
    fun speed(guid: String, stage: String, stats: SpeedtestManager.DownloadStats) {
        Log.i(
            TAG,
            "[PROBE] speed ${nodeLabel(guid, null)} $stage=${"%.2f".format(stats.mbps)}Mbps " +
                "bytes=${stats.bytes} elapsed=${stats.elapsedMs}ms target=${stats.url ?: "none"}"
        )
    }

    /** 一个步骤的耗时，用于判断慢在哪里。 */
    fun step(guid: String, name: String, elapsedMs: Long) {
        Log.i(TAG, "[PROBE] step ${nodeLabel(guid, null)} $name ${elapsedMs}ms")
    }

    /** 真连接延迟的逐次采样；[index] 从 1 开始。 */
    fun sample(guid: String, index: Int, total: Int, millis: Long) {
        Log.i(
            TAG,
            "[PROBE] sample ${nodeLabel(guid, null)} $index/$total " +
                (if (millis > 0) "${millis}ms" else "failed")
        )
    }

    /** 批量汇总：成功 / 失败 / 总耗时。 */
    fun summary(success: Int, failed: Int, total: Int, elapsedMs: Long) {
        Log.i(
            TAG,
            "[PROBE] summary success=$success failed=$failed total=$total elapsed=${elapsedMs}ms"
        )
    }

    /** 一个节点的最终结果。 */
    fun done(guid: String, delayMillis: Long, lossPercent: Int, downMbps: Double) {
        Log.i(
            TAG,
            "[PROBE] done ${nodeLabel(guid, null)} delay=${delayMillis}ms loss=$lossPercent% " +
                "down=${"%.2f".format(downMbps)}Mbps"
        )
    }

    /** 指定步骤失败并放弃该节点。 */
    fun fail(guid: String, step: String, detail: String = "") {
        Log.w(TAG, "[PROBE] fail ${nodeLabel(guid, null)} at=$step $detail".trim())
    }

    /** 批量开始 / 结束 / 取消。 */
    fun batch(action: String, count: Int, detail: String = "") {
        Log.i(TAG, "[PROBE] batch $action count=$count $detail".trim())
    }
}
