package com.v2ray.ang.ui.mobile.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateProgress
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.handler.UpdateHistoryEntry
import com.v2ray.ang.handler.UpdatePolicy

/**
 * 关于页那张更新卡片：最近一次检查说了什么，以及「再来一次」的那个点击。
 *
 * 整行都是按钮，所以没有小得点不中的地方。这张卡片画的是 [UpdateCenter.state] —— 启动时那条自动
 * 下载进来，这里照样有进度条在动，而不是「只有手点才有动画」。参考项目（unicanta）的做法一样，
 * 只是它的容器是它自己的卡片体系。
 */
@Composable
fun UpdateCard(
    state: UpdateCenter.State,
    onCheck: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    /** 「已下载」时点这一行就是安装：包已经在本地，不该让人再点一次「检查」。 */
    onInstall: () -> Unit = {},
    /** 已知存在更新的构建：在那一行戴上红点，直到它自己说出是哪一版。 */
    fresh: Boolean = false,
    /**
     * 「开发版」这个开关就长在更新卡里，和「检查」并排：它决定检查走哪条通道，
     * 不是一件独立的事，单独一行会把它和"检查"分开（参考 unicanta 的关于页）。
     */
    devChecked: Boolean = false,
    onDevToggle: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val failed = state is UpdateCenter.State.Failed || state is UpdateCenter.State.FailedWith
    val status = updateStatusText(state)
    val statusColor = when {
        failed -> scheme.error
        state is UpdateCenter.State.Latest ||
            state is UpdateCenter.State.Available ||
            state is UpdateCenter.State.Downloading ||
            state is UpdateCenter.State.Installing ||
            state is UpdateCenter.State.ReadyToInstall ||
            state is UpdateCenter.State.HandedOff -> scheme.primary

        else -> scheme.onSurfaceVariant
    }
    val openable = state is UpdateCenter.State.Available
    // 下载中可以点 —— 点它就是「停止」。检查中和安装中不给点：那两个阶段由一个协程占着，
    // 半路再点一次只会把状态和真实的动作错开。
    val busy = state is UpdateCenter.State.Checking || state is UpdateCenter.State.Installing
    val bar = updateBarFraction(state)
    val showsBar = state is UpdateCenter.State.Downloading ||
        state is UpdateCenter.State.Installing

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainerLow)
            .clickable(enabled = !busy) {
                when {
                    openable -> onStartDownload()
                    state is UpdateCenter.State.Downloading -> onCancelDownload()
                    state is UpdateCenter.State.ReadyToInstall -> onInstall()
                    else -> onCheck()
                }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.update_check_for_update),
                    style = AppText.subheadline,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                )
                if (fresh) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(scheme.error)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 转圈只属于「没东西可量」的那一个状态：下载和安装下面有进度条，不再叠一个小圈。
                if (state is UpdateCenter.State.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(11.dp),
                        strokeWidth = 1.5.dp,
                        color = scheme.primary
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = status,
                    style = AppText.footnote,
                    color = statusColor,
                    // 失败的理由里会点名代理或配额，允许换行，不要截成一个看不懂的省略号。
                    maxLines = if (failed) 3 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showsBar) {
                Spacer(Modifier.height(8.dp))
                UpdateProgressBar(fraction = bar)
            }
        }
        if (onDevToggle != null) {
            Text(
                text = stringResource(R.string.about_dev_channel),
                style = AppText.caption1,
                color = if (devChecked) scheme.primary else scheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDevToggle)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        if (openable) {
            Text(
                text = stringResource(R.string.update_card_open),
                style = AppText.caption1,
                color = scheme.primary,
            )
        } else if (state is UpdateCenter.State.Downloading) {
            Text(
                text = stringResource(R.string.update_card_cancel),
                style = AppText.caption1,
                color = scheme.primary,
            )
        } else if (state is UpdateCenter.State.ReadyToInstall) {
            Text(
                text = stringResource(R.string.update_card_install),
                style = AppText.caption1,
                color = scheme.primary,
            )
        } else if (!busy) {
            Text(
                text = stringResource(R.string.update_card_check),
                style = AppText.caption1,
                color = scheme.primary,
            )
        }
    }
}

/**
 * 一条进度条，下载与安装共用。
 *
 * [fraction] 为 null 时画不确定进度条：服务器没给长度、或者安装正处在 `pm install` 这种自己不报
 * 进度的阶段 —— 那种时候数字是假的，条在动才是真的。
 */
@Composable
fun UpdateProgressBar(fraction: Float?, modifier: Modifier = Modifier) {
    if (fraction == null) {
        LinearProgressIndicator(
            modifier = modifier
                .fillMaxWidth()
                .height(3.dp),
            color = MaterialTheme.colorScheme.primary,
        )
        return
    }
    val animated by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        label = "update-progress"
    )
    LinearProgressIndicator(
        progress = { animated },
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp),
        color = MaterialTheme.colorScheme.primary,
    )
}

/**
 * 顶栏那一条常驻进度：更新在跑的时候，每一页都看得见「到哪儿了」。
 *
 * 数据只有一份：[UpdateCenter.state]。关于页的卡片和这里读的是同一个状态，所以不会出现「卡片在动、
 * 顶栏不动」。参考项目同样把它挂在全局顶栏上（见它的 `UpdateProgress`），理由也一样：一次下载跑几
 * 分钟，人在别的页面时不能什么都没有。
 */
@Composable
fun UpdateTopBarProgress() {
    val state by UpdateCenter.state.collectAsStateWithLifecycle()
    if (state !is UpdateCenter.State.Downloading && state !is UpdateCenter.State.Installing) return
    UpdateProgressBar(fraction = updateBarFraction(state))
}

/**
 * 状态 → 一句话。
 *
 * 失败不写「检查失败」四个字：代理没通、GitHub 配额被用光、上游答得不对，这三件事的对策完全不同，
 * 卡片的下一行要说出是哪一件（清单读不到时由调用方给一句原因）。
 */
@Composable
private fun updateStatusText(state: UpdateCenter.State): String = when (state) {
    UpdateCenter.State.Idle -> stringResource(R.string.update_card_idle)
    UpdateCenter.State.Checking -> stringResource(R.string.update_checking_for_update)
    UpdateCenter.State.Latest -> stringResource(R.string.update_already_latest_version)
    is UpdateCenter.State.Available ->
        stringResource(R.string.update_available_summary, state.version)

    is UpdateCenter.State.Failed ->
        state.reason.ifBlank { stringResource(R.string.update_check_failed) }

    UpdateCenter.State.StoreManaged -> stringResource(R.string.update_store_managed)

    is UpdateCenter.State.Downloading -> {
        // 百分号在代码里拼：资源里的 `%%` 会被打印成两个符号，这一行以前就显示过「42%%」。
        val speed = UpdatePolicy.formatSpeed(state.bytesPerSecond)
        val source = updateSourceLabel(state.source)
        val progress = if (state.percent == UpdateProgress.PROGRESS_UNKNOWN) {
            stringResource(R.string.update_downloading_started)
        } else {
            stringResource(R.string.update_downloading, state.percent) + "%"
        }
        listOf(source, progress, speed).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    is UpdateCenter.State.ReadyToInstall ->
        stringResource(R.string.update_ready_to_install, state.version)

    is UpdateCenter.State.Installing -> {
        // `pm install` 不报进度，数字按阶段折算（见 UpdatePolicy.shownPercent），但读的人要的是
        // 「到哪了」，不是「在装」。
        val percent = UpdatePolicy.shownPercent(state.stage, state.percent)
        if (percent == null) {
            stringResource(R.string.update_installing_version, state.version)
        } else {
            stringResource(R.string.update_installing_percent, state.version, percent) + "%"
        }
    }

    is UpdateCenter.State.HandedOff ->
        stringResource(R.string.update_install_handed_off, state.version)

    is UpdateCenter.State.FailedWith -> state.reason
}

/** 下载与安装两段的进度折算成一个 0..1 的比例；`null` 表示这一步量不出来。 */
private fun updateBarFraction(state: UpdateCenter.State): Float? = when (state) {
    is UpdateCenter.State.Downloading ->
        if (state.percent == UpdateProgress.PROGRESS_UNKNOWN) null
        else state.percent.coerceIn(0, 100) / 100f

    is UpdateCenter.State.Installing ->
        UpdatePolicy.shownPercent(state.stage, state.percent)?.let { it.coerceIn(0, 100) / 100f }

    else -> null
}

/** 线路的人话标签：图床写「国内镜像」，GitHub 就写 GitHub。 */
@Composable
private fun updateSourceLabel(source: UpdateChannel?): String = when (source) {
    UpdateChannel.IMAGE_BED -> stringResource(R.string.update_source_image_bed)
    UpdateChannel.GITHUB -> stringResource(R.string.update_source_github)
    null -> ""
}

/**
 * 最近几个版本改了什么：一版一个小标题，下面几行要点。默认折叠，点标题那一行展开。
 *
 * 数据是 CI 每次构建写进 `update.json` 的那份 `history`，所以这里不发 GitHub API 请求，也就不吃
 * 匿名配额 —— 格子里的字不会因为别人用完出口 IP 的额度而消失。
 */
@Composable
fun UpdateHistoryCard(
    entries: List<UpdateHistoryEntry>,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 嵌进别的卡片里时不画自己的卡片外壳（外边距、圆角、底色、内边距）：
     * 「最近更新」在关于页现在长在「最新版本下载」那张卡里面，外壳会把它切成两张卡。
     */
    embedded: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (embedded) {
                    Modifier.padding(horizontal = 14.dp, vertical = 0.dp)
                } else {
                    Modifier
                        .padding(horizontal = 13.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.surfaceContainerLow)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                }
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.update_history_title),
                style = AppText.subheadline,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            // 折叠时给出「有几个版本」，展开时换成「收起」：两种状态各自说清点一下会怎样。
            Text(
                text = if (expanded) {
                    stringResource(R.string.update_history_collapse)
                } else {
                    stringResource(R.string.update_history_expand, entries.size)
                },
                style = AppText.caption1,
                color = scheme.primary,
            )
        }
        if (expanded) {
            entries.forEach { entry ->
                Spacer(Modifier.height(10.dp))
                Text(
                    text = historyHeading(entry),
                    style = AppText.caption1,
                    color = scheme.primary,
                )
                entry.notes.forEach { note ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "· $note",
                        style = AppText.footnote,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * 一版的小标题：`2.4.10`，开发版是 `2.4.10 (dev 123)`，有发布日期就补上 `MM-dd`。
 *
 * 日期只截 `MM-dd`：这一栏要的是「多久之前」，不是秒级时间戳。
 */
private fun historyHeading(entry: UpdateHistoryEntry): String {
    val label = entry.heading()
    val date = entry.publishedAt
        .takeIf { it.length >= 10 }
        ?.substring(5, 10)
        .orEmpty()
    return if (date.isEmpty()) label else "$label · $date"
}
