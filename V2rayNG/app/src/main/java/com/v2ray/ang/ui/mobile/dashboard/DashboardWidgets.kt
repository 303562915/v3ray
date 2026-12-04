package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.geometry.Offset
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

/** Everything a tile needs to draw itself, sampled once per tick. */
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
)

/** Callbacks the tiles raise; kept together so every widget takes the same arguments. */
internal data class DashboardCallbacks(
    val onToggle: () -> Unit,
    val onTestCurrent: () -> Unit,
    val onTestAll: () -> Unit,
    val onUpdateSubscriptions: () -> Unit,
    val onOpenPerApp: () -> Unit,
    /** False in edit mode: a tap there means "resize", so tiles must not run their action. */
    val interactive: Boolean = true,
)

internal val TILE_SHAPE = RoundedCornerShape(24.dp)
internal val TILE_PADDING = 16.dp

/**
 * Card shell shared by every tile: 24 dp corners, 16 dp padding and Bettbox's oversized watermark
 * icon in the corner.
 */
@Composable
internal fun DashboardTileCard(
    watermarkRes: Int? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(TILE_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = 0.7.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                shape = TILE_SHAPE
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        if (watermarkRes != null) {
            Icon(
                painter = painterResource(watermarkRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(80.dp)
                    .padding(4.dp)
            )
        }
        Column(modifier = Modifier.padding(TILE_PADDING)) { content() }
    }
}

@Composable
internal fun TileHeader(
    iconRes: Int,
    title: String,
    trailing: @Composable () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

@Composable
private fun TileValue(text: String, emphasized: Boolean = true, secondaryColor: Boolean = false) {
    Text(
        text = text,
        style = if (emphasized) {
            MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        color = if (secondaryColor) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** Bettbox draws a live polyline behind its speed value; same idea with a plain canvas. */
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

@Composable
private fun ConnectKnob(
    sizeDp: Int,
    isRunning: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val isDarkTheme = LocalDarkTheme.current
    Box(
        modifier = modifier
            .size(sizeDp.dp)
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
            modifier = Modifier.size((sizeDp * 0.43f).dp)
        )
    }
}

@Composable
private fun DelayChip(delay: Long?, testing: Boolean) {
    val color = when {
        delay == null && testing -> MaterialTheme.colorScheme.primary
        delay == null -> MaterialTheme.colorScheme.onSurfaceVariant
        delay < 0 -> colorPingRed
        delay < 600 -> colorPing
        else -> colorFabActive
    }
    val text = when {
        delay == null && testing -> "…"
        delay == null -> "—"
        delay < 0 -> stringResource(R.string.dashboard_timeout)
        else -> "$delay ms"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** Renders one widget at the footprint it was given. */
@Composable
internal fun DashboardTileBody(
    widget: DashboardWidget,
    size: TileSize,
    view: DashboardViewState,
    callbacks: DashboardCallbacks,
) {
    when (widget) {
        DashboardWidget.Start -> StartTile(size, view, callbacks)
        DashboardWidget.Profile -> ProfileTile(size, view, callbacks)
        DashboardWidget.Speed -> SpeedTile(size, view, callbacks)
        DashboardWidget.Traffic -> TrafficTile(size, view)
        DashboardWidget.Exit -> ExitTile(size, view, callbacks)
        DashboardWidget.Intranet -> IntranetTile(size, view)
        DashboardWidget.Memory -> MemoryTile(size, view)
        DashboardWidget.Quick -> QuickTile(size, callbacks)
    }
}

@Composable
private fun StartTile(size: TileSize, view: DashboardViewState, callbacks: DashboardCallbacks) {
    val uptime = formatUptime(view.tick.uptimeMillis)
    DashboardTileCard(watermarkRes = R.drawable.ic_home_24dp, onClick = if (callbacks.interactive) callbacks.onToggle else null) {
        if (size.rows == 2) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ConnectKnob(
                    sizeDp = 56,
                    isRunning = view.isRunning,
                    onToggle = callbacks.onToggle,
                    enabled = callbacks.interactive
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (view.isRunning) uptime else stringResource(R.string.dashboard_status_stopped),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                DelayChip(delay = view.delayMillis, testing = view.testing)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectKnob(
                    sizeDp = if (size.cross == 1) 40 else 48,
                    isRunning = view.isRunning,
                    onToggle = callbacks.onToggle,
                    enabled = callbacks.interactive
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (view.isRunning) R.string.dashboard_status_running
                            else R.string.dashboard_status_stopped
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (view.isRunning) {
                        Text(
                            text = uptime,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                DelayChip(delay = view.delayMillis, testing = view.testing)
            }
        }
    }
}

@Composable
private fun ProfileTile(size: TileSize, view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardTileCard(watermarkRes = R.drawable.ic_qu_switch_24dp, onClick = if (callbacks.interactive) callbacks.onTestCurrent else null) {
        TileHeader(
            iconRes = R.drawable.ic_qu_switch_24dp,
            title = stringResource(R.string.dashboard_current_node),
            trailing = { DelayChip(delay = view.delayMillis, testing = view.testing) }
        )
        Spacer(Modifier.height(if (size.rows == 2) 12.dp else 6.dp))
        Text(
            text = view.profileName.ifEmpty { stringResource(R.string.dashboard_no_profile) },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = view.profileServer.ifEmpty { view.statusText },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (size.rows == 2) {
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.dashboard_uptime),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                TileValue(
                    text = if (view.isRunning) formatUptime(view.tick.uptimeMillis) else "—",
                    emphasized = false
                )
            }
        }
    }
}

@Composable
private fun SpeedTile(size: TileSize, view: DashboardViewState, callbacks: DashboardCallbacks) {
    val tick = view.tick
    DashboardTileCard(watermarkRes = R.drawable.ic_promotion_24dp, onClick = if (callbacks.interactive) callbacks.onTestCurrent else null) {
        if (size.cross == 2) {
            TileHeader(
                iconRes = R.drawable.ic_promotion_24dp,
                title = stringResource(R.string.dashboard_speed_title)
            )
        }
        Spacer(Modifier.height(if (size.cross == 2) 8.dp else 4.dp))
        if (size.cross == 2) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    TileValue(text = formatRate(tick.downBps))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "↑ ${formatRate(tick.upBps)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (size.rows == 2) {
                    Spacer(Modifier.width(12.dp))
                    SpeedSparkline(
                        samples = tick.speedHistory,
                        modifier = Modifier
                            .width(132.dp)
                            .height(56.dp)
                    )
                }
            }
        } else {
            TileValue(text = formatRate(tick.downBps))
            Text(
                text = "↑ ${formatRate(tick.upBps)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (size.rows == 2 && size.cross == 1) {
            Spacer(Modifier.weight(1f))
            SpeedSparkline(samples = tick.speedHistory, modifier = Modifier.fillMaxWidth().height(48.dp))
        }
    }
}

@Composable
private fun TrafficTile(size: TileSize, view: DashboardViewState) {
    val total = view.tick.totalDown + view.tick.totalUp
    val downFraction = if (total <= 0L) 0f else (view.tick.totalDown.toFloat() / total).coerceIn(0f, 1f)
    DashboardTileCard(watermarkRes = R.drawable.ic_cloud_download_24dp) {
        TileHeader(
            iconRes = R.drawable.ic_cloud_download_24dp,
            title = stringResource(R.string.dashboard_traffic_title)
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.dashboard_download),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            TileValue(text = formatBytes(view.tick.totalDown), emphasized = false)
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.dashboard_upload),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(6.dp))
            TileValue(text = formatBytes(view.tick.totalUp), emphasized = false)
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(downFraction)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(if (downFraction >= 1f) 0.0001f else 1f - downFraction)
                    .background(colorFabActive.copy(alpha = 0.55f))
            )
        }
        if (size.rows == 2) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.dashboard_total_traffic, formatBytes(total)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExitTile(size: TileSize, view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardTileCard(watermarkRes = R.drawable.ic_explore_24dp, onClick = if (callbacks.interactive) callbacks.onTestCurrent else null) {
        TileHeader(
            iconRes = R.drawable.ic_explore_24dp,
            title = stringResource(R.string.dashboard_exit_title),
            trailing = { DelayChip(delay = view.delayMillis, testing = view.testing) }
        )
        Spacer(Modifier.height(if (size.rows == 2) 12.dp else 6.dp))
        Text(
            text = view.country?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.dashboard_no_country),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = view.ipAddress?.takeIf { it.isNotBlank() } ?: if (view.testing) "…" else "—",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (size.rows == 2) {
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.dashboard_exit_ip),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun IntranetTile(size: TileSize, view: DashboardViewState) {
    DashboardTileCard(watermarkRes = R.drawable.ic_explore_24dp) {
        TileHeader(
            iconRes = R.drawable.ic_explore_24dp,
            title = stringResource(R.string.dashboard_intranet_title),
            trailing = {
                view.tick.intranetTransport?.let { transport ->
                    TileValue(text = transport, emphasized = false, secondaryColor = true)
                }
            }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = view.tick.intranetIp ?: "—",
            style = if (size.cross == 1) {
                MaterialTheme.typography.bodyMedium
            } else {
                MaterialTheme.typography.titleMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (size.cross == 2) {
            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.dashboard_intranet_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MemoryTile(size: TileSize, view: DashboardViewState) {
    val memory = view.tick.memory
    DashboardTileCard(watermarkRes = R.drawable.ic_source_code_24dp) {
        TileHeader(
            iconRes = R.drawable.ic_source_code_24dp,
            title = stringResource(R.string.dashboard_memory_title),
            trailing = {
                TileValue(text = formatBytes(memory.processBytes), emphasized = false)
            }
        )
        Spacer(Modifier.height(8.dp))
        if (size.cross == 2) {
            Text(
                text = stringResource(
                    R.string.dashboard_memory_usage,
                    formatBytes(memory.systemUsedBytes),
                    formatBytes(memory.systemTotalBytes)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.weight(1f))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(memory.systemFraction)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun QuickTile(size: TileSize, callbacks: DashboardCallbacks) {
    DashboardTileCard(watermarkRes = R.drawable.ic_flash_on_24dp) {
        TileHeader(
            iconRes = R.drawable.ic_flash_on_24dp,
            title = stringResource(R.string.dashboard_shortcuts)
        )
        Spacer(Modifier.height(8.dp))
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
                        QuickChip(
                            iconRes = iconRes,
                            labelRes = labelRes,
                            onClick = action,
                            modifier = Modifier.weight(1f),
                            enabled = callbacks.interactive
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (size.rows == 2) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun QuickChip(
    iconRes: Int,
    labelRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

//region formatting

internal fun formatRate(bps: Long): String = when {
    bps >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
    bps >= 1024L -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

internal fun formatUptime(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

//endregion
