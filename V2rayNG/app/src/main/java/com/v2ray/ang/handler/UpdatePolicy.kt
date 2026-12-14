package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UpdateInstallStage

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
     * 一份包最多下几轮。每轮都从已落盘的字节续传，所以几轮不是「下几遍」，而是几次让代理缓过来的
     * 机会。
     *
     * 6 与参考项目一致：单条线路的 6 次尝试里，前几次多半是代理节点在重连，真正下完的往往是第
     * 2–3 次；给到 6 是为了让「网络抖一下」不必变成用户再点一次。
     */
    const val DOWNLOAD_ATTEMPTS = 6

    /**
     * 第 [attempt] 次（从 1 起）失败之后等多久再试：`5s → 10s → 20s → 40s → 60s`（封顶 60 s）。
     *
     * 递增的理由：断流之后立刻重连通常又断；而等太久会让「网刚才抖了一下」变成一分钟的空白。
     */
    fun downloadRetryDelayMillis(attempt: Int): Long {
        val table = longArrayOf(5_000L, 10_000L, 20_000L, 40_000L, MAX_RETRY_DELAY_MILLIS)
        return table.getOrElse(attempt - 1) { MAX_RETRY_DELAY_MILLIS }
    }

    /** 重试间隔的上限：再久就不像「在重连」，像「卡住了」。 */
    const val MAX_RETRY_DELAY_MILLIS = 60_000L

    /** 一次连接的建立超时：代理端口没开时会立刻拒绝，慢的是节点握手。 */
    const val CONNECT_TIMEOUT_SECONDS = 20L

    /** 一个 socket 这么久没动静就是断了，不是慢。 */
    const val STALL_TIMEOUT_SECONDS = 45L

    /** 一次下载的总上限，防止「一直有字节但永远下不完」把界面钉死。 */
    const val DOWNLOAD_TIMEOUT_MILLIS = 10 * 60 * 1000L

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
     * Old combined-picker selection that disabled both silent routes becomes automatic silent install.
     *
     * InstallerX is no longer one of the channels the picker offers, so any stored `installer_x`
     * falls back to the automatic fallback installer: the `off + installer_x` pair returns to the
     * automatic silent route it used to disable, and every other pair keeps its silent route.
     */
    fun migrateLegacyInstallerChoice(silentRoute: String, installer: String): Pair<String, String> =
        when {
            installer != AppConfig.INSTALLER_X -> silentRoute to installer
            silentRoute == AppConfig.INSTALL_ROUTE_OFF ->
                AppConfig.INSTALL_ROUTE_AUTO to AppConfig.INSTALLER_AUTO
            else -> silentRoute to AppConfig.INSTALLER_AUTO
        }

    /**
     * 这次安装失败该不该「等一会儿自己再试」。
     *
     * 只有一种情况值得等：**运行时在跑，但这一次没连上**（用户服务还没绑好、调用超时、binder 死了）。
     * 运行时根本没在（没装 / 被关掉 / 没授权）不属于这一种 —— 等 20 → 30 → 60 → 120 秒也不会把它
     * 等起来，直接交给安装器才是对的。参考项目把这两种分开，也是因为线上一大半「下载了却不装」就是
     * 被这一条空转拖出来的。
     *
     * [pmReached] 为真时也不必等：`pm` 已经看过这个包并给了答复，再问一次是同一句话。
     */
    fun waitForRuntime(runtimeAbsent: Boolean, pmReached: Boolean): Boolean =
        !pmReached && !runtimeAbsent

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

    /**
     * 安装走到哪一步，折算成一个 0–100 的百分比；`null` 表示这一步自己报不出进度。
     *
     * `pm install` 不报进度，所以数字是按阶段折算的。不折算的话，界面上就只有一句「正在安装」和一条
     * 全程不动的条 —— 用户读到的就是「卡住了」。推送阶段搬的字节最多，所以它占最宽的一段。
     *
     * 各段与参考项目一致：准备 5、推送到临时目录 15、推送中 15–85、`pm` 90、root 20。
     * 交给系统安装器（[UpdateInstallStage.SYSTEM]）不属于本应用能测的阶段，回答 `null`。
     */
    fun shownPercent(stage: UpdateInstallStage?, percent: Int): Int? = when (stage) {
        null -> null
        UpdateInstallStage.PREPARING -> 5
        UpdateInstallStage.STAGING -> 15
        UpdateInstallStage.PUSHING ->
            if (percent < 0) null else 15 + (percent.coerceIn(0, 100) * 70) / 100

        UpdateInstallStage.INSTALLING -> 90
        UpdateInstallStage.ROOT -> 20
        UpdateInstallStage.SYSTEM -> null
    }

    // ---------------------------------------------------------------- 「最近更新」卡片

    /** 关于页画几个版本。 */
    const val HISTORY_VERSIONS = 4

    /** 每个版本画几条要点：一条一条都是人话，多了只会变成一屏 commit 标题。 */
    const val HISTORY_NOTES_PER_VERSION = 6

    /** 一条要点最多这么长，超出截断：commit 标题里的括号说明经常比正文还长。 */
    const val NOTE_MAX_CHARS = 88

    /** 说明里不带信息量的行：发版提交、回滚、CI 修补，读了等于没读。 */
    private val NOISE_NOTES = listOf(
        "chore(release)",
        "chore: 发版",
        "Revert ",
        "fix(ci)",
        "docs(agents)",
        "docs: ",
        "Merge branch",
        "Merge pull request",
    )

    /**
     * 从发布说明里挑要点：只要 `- ` 开头的行，去掉噪音，截断过长的。
     *
     * 只认 `- ` 是因为发布说明的正文（发版标题、构建号那一行）不是给人看「改了什么」的；要点一律
     * 由 CI 或发版脚本写成列表。
     */
    fun pickNotes(notes: String?, max: Int = HISTORY_NOTES_PER_VERSION): List<String> =
        notes.orEmpty().lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("- ") }
            .map { it.removePrefix("- ") }
            .filterNot { line -> NOISE_NOTES.any { line.startsWith(it) } }
            .map { if (it.length > NOTE_MAX_CHARS) it.take(NOTE_MAX_CHARS - 1) + "…" else it }
            .take(max)
            .toList()
}
