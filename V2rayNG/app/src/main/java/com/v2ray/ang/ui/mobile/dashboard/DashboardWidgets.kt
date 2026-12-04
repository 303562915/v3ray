package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveDark
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveLight
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import java.util.Locale

/** Everything a card needs to draw itself, sampled once per tick. */
internal data class DashboardViewState(
    val isRunning: Boolean,
    val statusText: String,
    val delayMillis: Long?,
    val testing: Boolean,
    val country: String?,
    val ipAddress: String?,
    val profileName: String,
    val profileServer: String,
    val tick: DashboardTick,
    val subscriptionName: String = "",
    val subscriptionUpdatedAt: Long = 0L,
    val usageUsed: Long = 0L,
    val usageTotal: Long = 0L,
    val usageExpireSeconds: Long = 0L,
    val groupNames: List<String> = emptyList(),
)

/** Callbacks the cards raise; kept together so every card takes the same arguments. */
internal data class DashboardCallbacks(
    val onToggle: () -> Unit,
    val onTestCurrent: () -> Unit,
    val onTestAll: () -> Unit,
    val onUpdateSubscriptions: () -> Unit,
    val onOpenPerApp: () -> Unit,
    /** False in edit mode: a tap there means nothing, so cards must not run their action. */
    val interactive: Boolean = true,
)

internal val CARD_SHAPE = RoundedCornerShape(DashboardMetrics.CARD_RADIUS.dp)
internal val BLOCK_SHAPE = RoundedCornerShape(DashboardMetrics.BLOCK_RADIUS.dp)
internal val CHIP_SHAPE = RoundedCornerShape(percent = 50)

/**
 * Card shell, matching FlClash's mobile card: 34 dp corners, 20 × 18 padding, content decides the
 * height.
 */
@Composable
internal fun DashboardCardShell(
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                horizontal = DashboardMetrics.CARD_PADDING_H.dp,
                vertical = DashboardMetrics.CARD_PADDING_V.dp
            ),
        content = content
    )
}

/** Card title row: glyph, title, optional chips on the right. */
@Composable
private fun CardHeader(
    iconRes: Int,
    title: String,
    trailing: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** Grey inner panel FlClash uses for the speed pair and the service pair. */
@Composable
private fun InfoBlock(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .clip(BLOCK_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content
    )
}

@Composable
private fun Chip(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(CHIP_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** Big number with a small unit, the way FlClash prints "355.9 MB". */
@Composable
private fun ValueWithUnit(value: String, unit: String?, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        if (!unit.isNullOrEmpty()) {
            Spacer(Modifier.width(3.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Two-tone usage bar with an end dot, like the quota bar in FlClash's config card. */
@Composable
private fun UsageBar(primaryFraction: Float, secondaryFraction: Float) {
    val first = primaryFraction.coerceIn(0f, 1f)
    val second = secondaryFraction.coerceIn(0f, 1f - first)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .weight(first.coerceAtLeast(0.0001f))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .weight(second.coerceAtLeast(0.0001f))
                    .background(colorFabActive.copy(alpha = 0.55f))
            )
            Box(
                Modifier
                    .fillMaxHeight()
                    .weight((1f - first - second).coerceAtLeast(0.0001f))
                    .background(Color.Transparent)
            )
        }
    }
}

@Composable
private fun ConnectKnob(isRunning: Boolean, onToggle: () -> Unit, enabled: Boolean) {
    val isDarkTheme = LocalDarkTheme.current
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(
                if (isRunning) colorFabActive
                else if (isDarkTheme) colorFabInactiveDark
                else colorFabInactiveLight
            )
            .clickable(enabled = enabled, onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(
                if (isRunning) R.drawable.ic_stop_24dp else R.drawable.ic_play_24dp
            ),
            contentDescription = stringResource(
                if (isRunning) R.string.acc_stop else R.string.acc_start
            ),
            tint = Color.White,
            modifier = Modifier.size(30.dp)
        )
    }
}

/** Status capsule: running, stopped, or probing delay. */
@Composable
private fun StatusChip(isRunning: Boolean, testing: Boolean, delay: Long?) {
    val color = when {
        isRunning && delay != null && delay >= 0 -> colorPing
        isRunning -> colorFabActive
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val text = when {
        testing -> "…"
        isRunning -> stringResource(R.string.dashboard_status_running)
        else -> stringResource(R.string.dashboard_status_stopped)
    }
    Chip(text = text, color = color)
}

@Composable
private fun DelayLabel(delay: Long?, testing: Boolean) {
    val text = when {
        testing -> "…"
        delay == null -> "—"
        delay < 0 -> stringResource(R.string.dashboard_timeout)
        else -> "$delay ms"
    }
    val color = when {
        delay != null && delay < 0 -> colorPingRed
        delay != null && delay < 600 -> colorPing
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        maxLines = 1
    )
}

@Composable
private fun SpeedSparkline(samples: List<Long>, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.primary
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val points = if (samples.isEmpty()) listOf(0L, 0L) else samples
        val peak = points.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val path = Path()
        val area = Path()
        points.forEachIndexed { index, value ->
            val x = index * stepX
            val y = size.height - (value.toFloat() / peak) * size.height
            if (index == 0) {
                path.moveTo(x, y)
                area.moveTo(x, size.height)
                area.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
        }
        area.lineTo(size.width, size.height)
        area.close()
        drawPath(area, color = fill)
        drawPath(path, color = line, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Draws one card; every card sizes itself from its content like FlClash's mobile cards. */
@Composable
internal fun DashboardCardBody(
    card: DashboardCard,
    view: DashboardViewState,
    callbacks: DashboardCallbacks,
) {
    when (card) {
        DashboardCard.Status -> StatusCard(view, callbacks)
        DashboardCard.Speed -> SpeedCard(view, callbacks)
        DashboardCard.Profile -> ProfileCard(view, callbacks)
        DashboardCard.Groups -> GroupsCard(view)
        DashboardCard.Memory -> MemoryCard(view)
        DashboardCard.Intranet -> IntranetCard(view)
        DashboardCard.Quick -> QuickCard(callbacks)
    }
}

@Composable
private fun StatusCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardCardShell(
        onClick = if (callbacks.interactive) callbacks.onTestCurrent else null
    ) {
        CardHeader(
            iconRes = R.drawable.ic_qu_switch_24dp,
            title = stringResource(R.string.dashboard_state_title),
            trailing = { StatusChip(view.isRunning, view.testing, view.delayMillis) }
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = view.country?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.dashboard_no_country),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    DelayLabel(view.delayMillis, view.testing)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = view.ipAddress?.takeIf { it.isNotBlank() } ?: "—",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(
                        text = if (view.isRunning) {
                            formatUptime(view.tick.uptimeMillis)
                        } else {
                            stringResource(R.string.dashboard_status_stopped)
                        }
                    )
                    if (view.profileName.isNotEmpty()) {
                        Chip(text = view.profileName)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            ConnectKnob(
                isRunning = view.isRunning,
                onToggle = callbacks.onToggle,
                enabled = callbacks.interactive
            )
        }
    }
}

@Composable
private fun SpeedCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_promotion_24dp,
            title = stringResource(R.string.dashboard_speed_title),
            trailing = { if (callbacks.interactive) DelayLabel(view.delayMillis, view.testing) }
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeedBlock(
                labelRes = R.string.dashboard_upload,
                arrow = "↑",
                rate = view.tick.upBps,
                total = view.tick.totalUp,
                modifier = Modifier.weight(1f)
            )
            SpeedBlock(
                labelRes = R.string.dashboard_download,
                arrow = "↓",
                rate = view.tick.downBps,
                total = view.tick.totalDown,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        SpeedSparkline(
            samples = view.tick.speedHistory,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
        )
    }
}

@Composable
private fun SpeedBlock(
    labelRes: Int,
    arrow: String,
    rate: Long,
    total: Long,
    modifier: Modifier = Modifier,
) {
    InfoBlock(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = arrow,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = formatRateValue(rate),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(Modifier.width(2.dp))
            Text(
                text = formatRateUnit(rate),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.dashboard_total_traffic, formatBytes(total)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun ProfileCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    val hasQuota = view.usageTotal > 0L
    val usedFraction = if (hasQuota) {
        (view.usageUsed.toFloat() / view.usageTotal).coerceIn(0f, 1f)
    } else {
        0f
    }
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_description_24dp,
            title = stringResource(R.string.dashboard_profile_title),
            trailing = {
                if (callbacks.interactive) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh_24dp),
                        contentDescription = stringResource(R.string.dashboard_profile_refresh),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable(onClick = callbacks.onUpdateSubscriptions)
                    )
                }
            }
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = view.subscriptionName.ifEmpty { view.profileName.ifEmpty {
                stringResource(R.string.dashboard_no_profile)
            } },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (view.subscriptionUpdatedAt > 0L) {
                    stringResource(
                        R.string.dashboard_updated_at,
                        formatRelativeTime(view.subscriptionUpdatedAt)
                    )
                } else {
                    view.profileServer
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (view.usageExpireSeconds > 0L) {
                Text(
                    text = stringResource(
                        R.string.dashboard_remaining_days,
                        remainingDays(view.usageExpireSeconds)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colorFabActive,
                    maxLines = 1
                )
            }
        }
        if (hasQuota) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${(usedFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.dashboard_used_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${formatBytes(view.usageUsed)} / ${formatBytes(view.usageTotal)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            UsageBar(primaryFraction = usedFraction, secondaryFraction = 0f)
        }
    }
}

@Composable
private fun GroupsCard(view: DashboardViewState) {
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_folder_shared_24dp,
            title = stringResource(R.string.dashboard_groups_title)
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = view.groupNames.size.toString(),
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.dashboard_group_unit),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 3.dp, bottom = 4.dp)
            )
        }
        if (view.groupNames.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                view.groupNames.take(4).forEach { name ->
                    Chip(text = name.take(1))
                }
                if (view.groupNames.size > 4) {
                    Chip(text = "+${view.groupNames.size - 4}")
                }
            }
        }
    }
}

@Composable
private fun MemoryCard(view: DashboardViewState) {
    val memory = view.tick.memory
    val app = memory.processBytes
    val other = (memory.systemUsedBytes - app).coerceAtLeast(0L)
    val primary = if (memory.systemTotalBytes > 0L) {
        (app.toFloat() / memory.systemTotalBytes).coerceIn(0f, 1f)
    } else {
        0f
    }
    val secondary = if (memory.systemTotalBytes > 0L) {
        (other.toFloat() / memory.systemTotalBytes).coerceIn(0f, 1f)
    } else {
        0f
    }
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_source_code_24dp,
            title = stringResource(R.string.dashboard_memory_title)
        )
        Spacer(Modifier.height(12.dp))
        ValueWithUnit(value = formatBytesValue(app), unit = formatBytesUnit(app))
        Spacer(Modifier.height(10.dp))
        UsageBar(primaryFraction = primary, secondaryFraction = secondary)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LegendDot(MaterialTheme.colorScheme.primary, stringResource(R.string.dashboard_memory_app, formatBytes(app)))
            LegendDot(
                colorFabActive.copy(alpha = 0.55f),
                stringResource(R.string.dashboard_memory_other, formatBytes(other))
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun IntranetCard(view: DashboardViewState) {
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_explore_24dp,
            title = stringResource(R.string.dashboard_intranet_title),
            trailing = { view.tick.intranetTransport?.let { Chip(text = it) } }
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = view.tick.intranetIp ?: "—",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickCard(callbacks: DashboardCallbacks) {
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_flash_on_24dp,
            title = stringResource(R.string.dashboard_shortcuts)
        )
        Spacer(Modifier.height(12.dp))
        val actions = listOf(
            Triple(R.drawable.ic_stopwatch_24dp, R.string.dashboard_test_current, callbacks.onTestCurrent),
            Triple(R.drawable.ic_refresh_24dp, R.string.dashboard_test_all, callbacks.onTestAll),
            Triple(
                R.drawable.ic_cloud_download_24dp,
                R.string.dashboard_update_subscriptions,
                callbacks.onUpdateSubscriptions
            ),
            Triple(R.drawable.ic_per_apps_24dp, R.string.per_app_proxy_settings, callbacks.onOpenPerApp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (iconRes, labelRes, action) ->
                        InfoBlock(
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = callbacks.interactive, onClick = action)
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

//region formatting

/** "1.2" style number without the unit, for the big value in a speed block. */
internal fun formatRateValue(bps: Long): String = when {
    bps >= 1024L * 1024L -> String.format(Locale.US, "%.1f", bps / (1024.0 * 1024.0))
    bps >= 1024L -> String.format(Locale.US, "%.1f", bps / 1024.0)
    else -> bps.toString()
}

internal fun formatRateUnit(bps: Long): String = when {
    bps >= 1024L * 1024L -> "MB/s"
    bps >= 1024L -> "KB/s"
    else -> "B/s"
}

internal fun formatBytes(bytes: Long): String = formatBytesValue(bytes) + formatBytesUnit(bytes)

internal fun formatBytesValue(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f", bytes / 1024.0)
    else -> bytes.toString()
}

internal fun formatBytesUnit(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "GB"
    bytes >= 1024L * 1024L -> "MB"
    bytes >= 1024L -> "KB"
    else -> "B"
}

internal fun formatUptime(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

/** Coarse "5 分钟 / 2 小时 / 3 天" text for the subscription's last update. */
internal fun formatRelativeTime(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return ""
    val minutes = ((System.currentTimeMillis() - timestampMillis) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 60L -> "${minutes}m"
        minutes < 60L * 24L -> "${minutes / 60L}h"
        else -> "${minutes / (60L * 24L)}d"
    }
}

internal fun remainingDays(expireEpochSeconds: Long): Long {
    if (expireEpochSeconds <= 0L) return 0L
    val millisLeft = expireEpochSeconds * 1000L - System.currentTimeMillis()
    return (millisLeft / 86_400_000L).coerceAtLeast(0L)
}

//endregion
