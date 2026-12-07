package com.v2ray.ang.handler

/**
 * 更新流程里所有「纯判断」都放在这里：没有 Android、没有网络，只有常数和函数。
 *
 * 这样做的直接原因是这些数值以前散在三处（下载器、启动自动更新、更新页），改一个忘一个，
 * 就会出现「自动那趟说太慢就停、手点那趟还傻等」这种自相矛盾。现在两边读的是同一份，
 * 单元测试也只需要这一个文件（`UpdatePolicyTest`）。
 */
internal object UpdatePolicy {

    /** 应用在前台时多久问一次发布信息。 */
    const val POLL_INTERVAL_MILLIS = 300_000L

    /** 关于页两次「进来就自己查一次」之间至少隔多久。 */
    const val ENTER_CHECK_INTERVAL_MS = 60_000L

    /**
     * 一份包最多下几轮。每轮都从已落盘的字节续传，所以三轮不是「下三遍」，而是三次让代理缓过来的
     * 机会。
     */
    const val DOWNLOAD_ROUNDS = 3

    /** 两轮之间等多久：够代理重连，又不至于让进度条看起来冻住。 */
    const val DOWNLOAD_ROUND_DELAY_MILLIS = 5_000L

    /** 测速取样间隔：400 ms 一次，够稳也够跟手。 */
    const val SPEED_SAMPLE_MILLIS = 400L

    /** 20 秒还没到 5%：这条连接明显不正常。 */
    const val SLOW_EARLY_SECONDS = 20L
    const val SLOW_EARLY_PERCENT = 5

    /** 12 秒一个百分点都没动：不是慢，是断了。 */
    const val SLOW_STALL_SECONDS = 12L

    /** 装完之后先让「装上了」那句话被看见，再结束进程；立刻消失和崩溃在用户眼里没有区别。 */
    const val INSTALL_DONE_LINGER_MILLIS = 1_800L

    /**
     * 「运行时没就绪」这一版最多自己再试几次，以及两次之间等多久（20 → 30 → 60 → 120 秒）。
     *
     * 次数与节奏照参考项目线上 `NOT_READY` 的实测分布定的：先开 App、再去开 Shizuku 是最常见的
     * 顺序，40 秒救不下这一拍；而真的没装 Shizuku 的手机不该一直停在「正在安装」，所以上限仍然
     * 存在，用完之后走旧兜底（交给系统安装器 + 这一版不再自动装）。
     */
    val NOT_READY_RETRY_DELAYS_MILLIS = longArrayOf(20_000L, 30_000L, 60_000L, 120_000L)

    /**
     * 这条下载是不是慢到该停下。
     *
     * [elapsedSeconds] 是这次下载已经跑了多久，[stalledSeconds] 是距离上一次百分比变化多久，
     * [percent] 为负表示服务器没给长度（这时量不出速度，不猜）。快下完时也不打断：剩下那点时间比
     * 重新去网页下载短。
     */
    fun isDownloadTooSlow(elapsedSeconds: Long, stalledSeconds: Long, percent: Int): Boolean {
        if (percent < 0) return false
        if (percent >= 95) return false
        if (stalledSeconds >= SLOW_STALL_SECONDS) return true
        return percent <= SLOW_EARLY_PERCENT && elapsedSeconds >= SLOW_EARLY_SECONDS
    }

    /** 第 [used] 次（从 0 起）「运行时没就绪」之后该等多久；0 表示不再自动试。 */
    fun notReadyRetryDelay(used: Int): Long = NOT_READY_RETRY_DELAYS_MILLIS.getOrNull(used) ?: 0L

    /** 这一版的自动重试额度已经用尽，不该再自动下一遍。 */
    fun failureGateClosed(counts: Map<String, Int>, label: String): Boolean =
        (counts[label] ?: 0) >= NOT_READY_RETRY_DELAYS_MILLIS.size

    /**
     * 落盘的失败次数表：一行 `label=count`。
     *
     * 用这个格式而不是 JSON：标签里本来就有括号和点，JSON 转义要看两遍才知道读了什么，而这个文件
     * 只在这里读写。解析失败的行直接丢掉，不让一条脏数据把整张表变成「全都 0 次」。
     */
    fun parseInstallFailureCounts(raw: String?): Map<String, Int> =
        raw.orEmpty().lineSequence()
            .mapNotNull { line ->
                val at = line.lastIndexOf('=')
                if (at <= 0) return@mapNotNull null
                val label = line.substring(0, at).trim()
                val count = line.substring(at + 1).trim().toIntOrNull() ?: return@mapNotNull null
                if (label.isEmpty() || count <= 0) null else label to count
            }
            .toMap()

    fun formatInstallFailureCounts(counts: Map<String, Int>): String =
        counts.entries
            .filter { it.value > 0 }
            .joinToString("\n") { "${it.key}=${it.value}" }

    /**
     * 失败原因的第一行，用于 toast。
     *
     * 安装失败的文字是一份逐通道的报告（每行一条通道），整份进日志；屏幕上只放得下第一行，
     * 也就是第一条通道自己说的那句。
     */
    fun firstReason(report: String): String =
        report.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            ?.take(140)
            .orEmpty()

    /**
     * 速度的人话写法：`2.4 MB/s` / `860 KB/s`；不大于 0 时是空串（还没量出来，不写「0 KB/s」）。
     */
    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0) return ""
        val kb = bytesPerSecond / 1024.0
        if (kb < 1024) return "${kb.toInt()} KB/s"
        val tenths = ((kb / 1024) * 10).toInt()
        return "${tenths / 10}.${tenths % 10} MB/s"
    }
}
