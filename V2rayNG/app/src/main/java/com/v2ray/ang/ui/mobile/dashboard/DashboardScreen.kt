package com.v2ray.ang.ui.mobile.dashboard

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max

/** Card metrics shared by every dashboard tile, taken from FlClash/Bettbox. */
private val CARD_RADIUS = RoundedCornerShape(24.dp)
private val CARD_PADDING = 16.dp
private val CARD_GAP = 12.dp
private const val HISTORY_SIZE = 30

/**
 * Home dashboard: connection state, outbound identity, live throughput and shortcuts.
 *
 * Mirrors the card stack FlClash and Bettbox open on. Everything is sampled on one 1 s loop; the
 * traffic counters are read from the core, which resets them on every read, so the delta over the
 * elapsed interval is the current rate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    isRunning: Boolean,
    status: MainStatus,
    displayText: String,
    selectedGuid: String?,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPaddingBottom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    val traffic = rememberTraffic(isRunning)
    val uptimeMillis = rememberUptime(isRunning)
    val profile = remember(selectedGuid) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val test = (status as? MainStatus.ConnectionTest)?.result

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.menu_home)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 16.dp + contentPaddingBottom
            ),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            item(key = "connection") {
                ConnectionCard(
                    isRunning = isRunning,
                    uptimeMillis = uptimeMillis,
                    profileName = profile?.remarks.orEmpty(),
                    profileServer = profile?.server.orEmpty(),
                    displayText = displayText,
                    delay = test?.delayMillis,
                    onToggle = { onAction(MainAction.ToggleService) },
                    onTest = { onAction(MainAction.TestCurrentServer) }
                )
            }
            item(key = "identity") {
                OutboundCard(
                    result = test,
                    dataDescription = displayText,
                    onRefresh = { onAction(MainAction.TestCurrentServer) }
                )
            }
            item(key = "speed") {
                SpeedCard(traffic = traffic)
            }
            item(key = "shortcuts") {
                ShortcutCard(
                    onTest = { onAction(MainAction.TestCurrentServer) },
                    onTestAll = { onAction(MainAction.TestAllServers) },
                    onUpdateSubscriptions = { onAction(MainAction.UpdateSubscriptions) },
                    onOpenPerApp = {
                        context.startActivity(
                            android.content.Intent(
                                context,
                                com.v2ray.ang.ui.mobile.PerAppProxyActivity::class.java
                            )
                        )
                    }
                )
            }
        }
    }
}

//region sampling

private data class DashboardTraffic(
    val downBps: Long = 0,
    val upBps: Long = 0,
    val totalDown: Long = 0,
    val totalUp: Long = 0,
    val downHistory: List<Float> = emptyList(),
)

@Composable
private fun rememberTraffic(isRunning: Boolean): DashboardTraffic {
    var state by remember { mutableStateOf(DashboardTraffic()) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            state = DashboardTraffic()
            return@LaunchedEffect
        }
        var lastAt = SystemClock.elapsedRealtime()
        var totalDown = 0L
        var totalUp = 0L
        val history = ArrayDeque<Float>(HISTORY_SIZE)

        while (isActive) {
            val now = SystemClock.elapsedRealtime()
            val seconds = max(1L, now - lastAt) / 1000.0
            lastAt = now

            val sample = withContext(Dispatchers.IO) {
                var down = 0L
                var up = 0L
                CoreServiceManager.queryAllOutboundTrafficStats().forEach { stat ->
                    when (stat.direction) {
                        AppConfig.DOWNLINK -> down += stat.value
                        AppConfig.UPLINK -> up += stat.value
                    }
                }
                down to up
            }
            totalDown += sample.first
            totalUp += sample.second

            val downBps = (sample.first / seconds).toLong()
            if (history.size >= HISTORY_SIZE) history.removeFirst()
            history.addLast(downBps.toFloat())

            state = DashboardTraffic(
                downBps = downBps,
                upBps = (sample.second / seconds).toLong(),
                totalDown = totalDown,
                totalUp = totalUp,
                downHistory = history.toList()
            )
            delay(1000)
        }
    }
    return state
}

@Composable
private fun rememberUptime(isRunning: Boolean): Long {
    var uptime by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isRunning) {
        if (!isRunning) {
            uptime = 0L
            return@LaunchedEffect
        }
        val startedAt = SystemClock.elapsedRealtime()
        while (isActive) {
            uptime = SystemClock.elapsedRealtime() - startedAt
            delay(1000)
        }
    }
    return uptime
}

//endregion

//region cards

@Composable
private fun ConnectionCard(
    isRunning: Boolean,
    uptimeMillis: Long,
    profileName: String,
    profileServer: String,
    displayText: String,
    delay: Long?,
    onToggle: () -> Unit,
    onTest: () -> Unit,
) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_qu_switch_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_current_node),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            StatusChip(isRunning = isRunning)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profileName.ifEmpty { stringResource(R.string.dashboard_no_profile) },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (profileServer.isNotEmpty()) profileServer else displayText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isRunning) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${stringResource(R.string.dashboard_uptime)} ${formatUptime(uptimeMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            ConnectKnob(isRunning = isRunning, onToggle = onToggle)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DelayBadge(delay = delay, onClick = onTest)
        }
    }
}

@Composable
private fun OutboundCard(
    result: ConnectionTestResult?,
    dataDescription: String,
    onRefresh: () -> Unit,
) {
    DashboardCard(onClick = onRefresh) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.dashboard_outbound),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Icon(
                painter = painterResource(R.drawable.ic_refresh_24dp),
                contentDescription = stringResource(R.string.dashboard_refresh),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        val ip = result?.ipAddress
        val country = result?.country
        Text(
            text = ip ?: "—",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                !country.isNullOrEmpty() && ip != null -> country
                ip != null -> stringResource(R.string.dashboard_no_country)
                else -> dataDescription
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpeedCard(traffic: DashboardTraffic) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_promotion_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_speed_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(
                    R.string.dashboard_total_traffic,
                    formatBytes(traffic.totalDown + traffic.totalUp)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                SpeedValue(label = stringResource(R.string.dashboard_download), bps = traffic.downBps)
                Spacer(Modifier.height(6.dp))
                SpeedValue(
                    label = stringResource(R.string.dashboard_upload),
                    bps = traffic.upBps,
                    secondary = true
                )
            }
            Spacer(Modifier.width(12.dp))
            Sparkline(
                values = traffic.downHistory,
                modifier = Modifier
                    .width(120.dp)
                    .height(56.dp)
            )
        }
    }
}

@Composable
private fun ShortcutCard(
    onTest: () -> Unit,
    onTestAll: () -> Unit,
    onUpdateSubscriptions: () -> Unit,
    onOpenPerApp: () -> Unit,
) {
    DashboardCard {
        Text(
            text = stringResource(R.string.dashboard_shortcuts),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortcutChip(
                iconRes = R.drawable.ic_stopwatch_24dp,
                label = stringResource(R.string.dashboard_test_current),
                onClick = onTest,
                modifier = Modifier.weight(1f)
            )
            ShortcutChip(
                iconRes = R.drawable.ic_refresh_24dp,
                label = stringResource(R.string.dashboard_test_all),
                onClick = onTestAll,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortcutChip(
                iconRes = R.drawable.ic_cloud_download_24dp,
                label = stringResource(R.string.dashboard_update_subscriptions),
                onClick = onUpdateSubscriptions,
                modifier = Modifier.weight(1f)
            )
            ShortcutChip(
                iconRes = R.drawable.ic_per_apps_24dp,
                label = stringResource(R.string.per_app_proxy_settings),
                onClick = onOpenPerApp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

//endregion

//region pieces

@Composable
private fun DashboardCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = CARD_RADIUS
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(CARD_PADDING),
        content = content
    )
}

@Composable
private fun StatusChip(isRunning: Boolean) {
    val color = if (isRunning) colorPing else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(
                if (isRunning) R.string.dashboard_status_running else R.string.dashboard_status_stopped
            ),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun ConnectKnob(isRunning: Boolean, onToggle: () -> Unit) {
    val actionLabel = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(if (isRunning) colorFabActive else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
            .clickable(onClick = onToggle)
            .semantics {
                contentDescription = actionLabel
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(
                if (isRunning) R.drawable.ic_stop_24dp else R.drawable.ic_play_24dp
            ),
            contentDescription = null,
            tint = if (isRunning) Color.White else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun SpeedValue(label: String, bps: Long, secondary: Boolean = false) {
    Row(verticalAlignment = Alignment.Bottom) {
        Icon(
            painter = painterResource(
                if (secondary) R.drawable.ic_promotion_24dp else R.drawable.ic_cloud_download_24dp
            ),
            contentDescription = null,
            tint = if (secondary) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatRate(bps),
                style = if (secondary) {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                } else {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                },
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun Sparkline(values: List<Float>, modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.primary
    val fillColor = lineColor.copy(alpha = 0.18f)
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val maxValue = values.max().coerceAtLeast(1f)
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = stepX * index
            val y = size.height - (value / maxValue) * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply {
            addPath(path)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(
            path = fill,
            brush = Brush.verticalGradient(listOf(fillColor, Color.Transparent))
        )
        drawPath(path = path, color = lineColor, style = Stroke(width = 2.dp.toPx()))
        drawCircle(
            color = lineColor,
            radius = 2.5.dp.toPx(),
            center = Offset(size.width, size.height - (values.last() / maxValue) * size.height)
        )
    }
}

@Composable
private fun DelayBadge(delay: Long?, onClick: () -> Unit) {
    val (text, color) = when {
        delay == null -> "—" to MaterialTheme.colorScheme.onSurfaceVariant
        delay < 0 -> stringResource(R.string.dashboard_timeout) to colorPingRed
        delay < 600 -> "$delay ms" to colorPing
        else -> "$delay ms" to colorFabActive
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = "${stringResource(R.string.dashboard_delay)} $text",
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun ShortcutChip(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

//endregion

//region formatting

private fun formatRate(bps: Long): String = when {
    bps >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
    bps >= 1024L -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatUptime(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

//endregion
