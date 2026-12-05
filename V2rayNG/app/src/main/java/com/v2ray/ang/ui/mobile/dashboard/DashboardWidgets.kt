package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.enums.IpQuality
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
    val ipQuality: IpQuality?,
    val ipOrganization: String?,
    val profileName: String,
    val profileServer: String,
    /** The outbound the app is currently on; a group row marks itself when its id matches. */
    val selectedGuid: String? = null,
    val tick: DashboardTick,
    val groups: List<DashboardGroupEntry> = emptyList(),
)

/** Callbacks the cards raise; kept together so every card takes the same arguments. */
internal data class DashboardCallbacks(
    val onToggle: () -> Unit,
    val onTestCurrent: () -> Unit,
    val onTestAll: () -> Unit,
    val onUpdateSubscriptions: () -> Unit,
    /** Leaves for the nodes tab; the group card's "all" chip is the shortcut into it. */
    val onOpenNodes: () -> Unit,
    /** Switches the exit to a policy group, or creates the group a region row stands for. */
    val onPickGroup: (DashboardGroupEntry) -> Unit,
    val onOpenPerApp: () -> Unit,
    /** False in edit mode: a tap there means nothing, so cards must not run their action. */
    val interactive: Boolean = true,
)

/** FlClash prints every dashboard figure in tabular digits, so counters do not jitter. */
internal const val TABULAR_FIGURES = "tnum"

internal val CARD_SHAPE = RoundedCornerShape(DashboardMetrics.CARD_RADIUS.dp)
internal val BLOCK_SHAPE = RoundedCornerShape(DashboardMetrics.BLOCK_RADIUS.dp)
internal val CHIP_SHAPE = RoundedCornerShape(percent = 50)

/** FlClash's mobile inner tile: 22 dp corners, height = width / 1.45. */
private val TILE_SHAPE = RoundedCornerShape(DashboardMetrics.TILE_RADIUS.dp)
private const val SPEED_TILE_ASPECT = 1.45f

/** Sparkline scale floor, so an idle tunnel draws a flat line instead of amplifying noise. */
private const val SPARKLINE_FLOOR_BPS = 8L * 1024L

/** How many policy groups the home card lists before its "all groups" entry takes over. */
private const val GROUP_ROWS = 6

/**
 * Card shell, matching FlClash's mobile card: 34 dp corners, 20 × 18 padding, content decides the
 * height. The fill is a soft top-to-bottom gradient instead of one flat swatch, and [glow] adds the
 * accent bloom the reference client shows behind a running tunnel.
 */
@Composable
internal fun DashboardCardShell(
    onClick: (() -> Unit)? = null,
    glow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    val bottom = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CARD_SHAPE)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(
                width = 0.7.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                shape = CARD_SHAPE
            )
            .drawBehind {
                if (!glow) return@drawBehind
                val center = Offset(size.width * 0.92f, size.height * 0.08f)
                val radius = size.width * 0.62f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.18f), Color.Transparent),
                        center = center,
                        radius = radius
                    ),
                    radius = radius,
                    center = center
                )
            }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(
                horizontal = DashboardMetrics.CARD_PADDING_H.dp,
                vertical = DashboardMetrics.CARD_PADDING_V.dp
            ),
        content = content
    )
}

/** Card title row: glyph, title, and an optional chip right after the title, as FlClash does. */
@Composable
private fun CardHeader(
    iconRes: Int,
    title: String,
    inline: (@Composable () -> Unit)? = null,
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
            modifier = if (inline == null) Modifier.weight(1f) else Modifier
        )
        if (inline != null) {
            Spacer(Modifier.width(8.dp))
            inline()
            Spacer(Modifier.weight(1f))
        }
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

/** Capsule label; [dot] adds FlClash's 6 dp status dot in front of the text, breathing while live. */
@Composable
private fun Chip(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    dot: Boolean = false,
) {
    Row(
        modifier = Modifier
            .clip(CHIP_SHAPE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            BreathingDot(color = color)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1
        )
    }
}

/**
 * The status dot. Its alpha is read inside [graphicsLayer], so the breath repaints the dot without
 * recomposing the card around it, and it is only created where a dot is actually shown.
 */
@Composable
private fun BreathingDot(color: Color) {
    val pulse = rememberInfiniteTransition(label = "statusDot").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "statusDotAlpha"
    )
    Box(
        Modifier
            .size(6.dp)
            .graphicsLayer { alpha = pulse.value }
            .clip(CircleShape)
            .background(color)
    )
}

/** Big number with a small unit, the way FlClash prints "355.9 MB". */
@Composable
private fun ValueWithUnit(value: String, unit: String?, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            text = value,
            style = MaterialTheme.typography.displaySmall.copy(
                fontFeatureSettings = TABULAR_FIGURES
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        if (!unit.isNullOrEmpty()) {
            Spacer(Modifier.width(3.dp))
            Text(
                text = unit,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

/** Two-tone usage bar with an end dot, like the quota bar in FlClash's config card. */
@Composable
private fun UsageBar(primaryFraction: Float, secondaryFraction: Float, primaryColor: Color) {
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
                    .background(primaryColor)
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

/** FlClash's 88 dp start/stop knob: it presses in, and breathes a halo while the tunnel is up. */
@Composable
private fun ConnectKnob(isRunning: Boolean, onToggle: () -> Unit, enabled: Boolean) {
    val isDarkTheme = LocalDarkTheme.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "knobScale"
    )
    val halo = rememberInfiniteTransition(label = "knobHalo").animateFloat(
        initialValue = 0.16f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "knobHaloAlpha"
    )
    Box(
        modifier = Modifier
            .size(88.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.55f)
            .drawBehind {
                if (!isRunning) return@drawBehind
                drawCircle(
                    color = colorFabActive.copy(alpha = halo.value),
                    radius = size.minDimension * 0.64f
                )
            }
            .clip(CircleShape)
            .background(
                if (isRunning) colorFabActive
                else if (isDarkTheme) colorFabInactiveDark
                else colorFabInactiveLight
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onToggle
            ),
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
            modifier = Modifier.size(34.dp)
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
    Chip(text = text, color = color, dot = isRunning && !testing)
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

/**
 * A bottom-anchored line over the samples. FlClash clamps the scale to an 8 KiB/s floor so an idle
 * tunnel draws a flat line instead of amplifying noise, and so does this.
 */
@Composable
private fun SpeedSparkline(samples: List<Long>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val points = if (samples.isEmpty()) listOf(0L, 0L) else samples
        val peak = (points.maxOrNull() ?: 0L).coerceAtLeast(SPARKLINE_FLOOR_BPS)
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
        drawPath(
            path = area,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = 0.3f), Color.Transparent),
                startY = 0f,
                endY = size.height
            )
        )
        drawPath(path, color = color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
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
        DashboardCard.Speed -> SpeedCard(view)
        DashboardCard.Groups -> GroupsCard(view, callbacks)
        DashboardCard.Memory -> MemoryCard(view)
        DashboardCard.Intranet -> IntranetCard(view)
        DashboardCard.Quick -> QuickCard(callbacks)
    }
}

@Composable
private fun StatusCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardCardShell(glow = view.isRunning) {
        CardHeader(
            iconRes = R.drawable.ic_qu_switch_24dp,
            title = stringResource(R.string.dashboard_state_title),
            inline = { StatusChip(view.isRunning, view.testing, view.delayMillis) }
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CountryBadge(
                country = view.country,
                enabled = callbacks.interactive,
                onClick = callbacks.onTestCurrent
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = view.ipAddress?.takeIf { it.isNotBlank() } ?: "—",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFeatureSettings = TABULAR_FIGURES
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DelayLabel(view.delayMillis, view.testing)
                    if (view.ipQuality != null) {
                        QualityChip(view.ipQuality)
                    }
                }
                view.ipOrganization?.takeIf { it.isNotBlank() }?.let { organization ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = organization,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            ConnectKnob(
                isRunning = view.isRunning,
                onToggle = callbacks.onToggle,
                enabled = callbacks.interactive
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            MetricCell(
                label = stringResource(R.string.dashboard_uptime),
                value = if (view.isRunning) formatUptime(view.tick.uptimeMillis) else "—",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = stringResource(R.string.dashboard_current_node),
                value = view.profileName.ifBlank { "—" },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** FlClash's exit badge: a 48 dp tile carrying the two-letter region code, tap re-probes the IP. */
@Composable
private fun CountryBadge(country: String?, enabled: Boolean, onClick: () -> Unit) {
    val code = country?.trim()?.uppercase(Locale.ROOT)?.take(2)?.takeIf { it.length == 2 }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (code != null) {
            Text(
                text = code,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_explore_24dp),
                contentDescription = stringResource(R.string.dashboard_refresh),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Residential / datacenter / mobile / proxy — the exit type label the reference client shows.
 * A tinted capsule with a coloured dot, not a filled chip: it has to be noticed next to the exit
 * address without competing with it.
 */
@Composable
private fun QualityChip(quality: IpQuality) {
    val labelRes = when (quality) {
        IpQuality.Residential -> R.string.dashboard_ip_residential
        IpQuality.Datacenter -> R.string.dashboard_ip_datacenter
        IpQuality.Mobile -> R.string.dashboard_ip_mobile
        IpQuality.Proxy -> R.string.dashboard_ip_proxy
        IpQuality.Unknown -> R.string.dashboard_ip_unknown
    }
    val color = when (quality) {
        IpQuality.Residential -> colorPing
        IpQuality.Proxy -> colorPingRed
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .clip(CHIP_SHAPE)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1
        )
    }
}

/** Small label-over-value pair; FlClash puts run time and the exit details side by side. */
@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpeedCard(view: DashboardViewState) {
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_promotion_24dp,
            title = stringResource(R.string.dashboard_speed_title)
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SpeedTile(
                labelRes = R.string.dashboard_upload,
                arrow = "↑",
                rate = view.tick.upBps,
                total = view.tick.totalUp,
                samples = view.tick.upHistory,
                accent = colorFabActive,
                modifier = Modifier.weight(1f)
            )
            SpeedTile(
                labelRes = R.string.dashboard_download,
                arrow = "↓",
                rate = view.tick.downBps,
                total = view.tick.totalDown,
                samples = view.tick.speedHistory,
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** FlClash keeps each direction in its own 1.45-ratio tile with its own line behind the figure. */
@Composable
private fun SpeedTile(
    labelRes: Int,
    arrow: String,
    rate: Long,
    total: Long,
    samples: List<Long>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val tileHeight = (maxWidth / SPEED_TILE_ASPECT).coerceAtLeast(96.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(tileHeight)
                .clip(TILE_SHAPE)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            SpeedSparkline(
                samples = samples,
                color = accent,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(tileHeight * 0.62f)
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 10.dp)
            ) {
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
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontFeatureSettings = TABULAR_FIGURES
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = formatRateUnit(rate),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.dashboard_total_traffic, formatBytes(total)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Policy groups as the home page's switch: one row per group, the current exit marked, and a tap
 * makes that group the exit — the balancer inside keeps choosing the best member by itself, which
 * is what Bettbox's url-test group does with its health-check interval.
 *
 * A row that names a region without a group yet is created on tap, so "pick Japan" works on a
 * subscription that never had a group built for it.
 *
 * The subscription card is gone on purpose — a subscription is what groups are made of, so the
 * home page talks about groups only.
 */
@Composable
private fun GroupsCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    val hasGroups = view.groups.isNotEmpty()
    DashboardCardShell {
        CardHeader(
            iconRes = R.drawable.ic_folder_shared_24dp,
            title = stringResource(R.string.dashboard_groups_title),
            trailing = {
                if (hasGroups) {
                    Row(
                        modifier = Modifier
                            .clip(CHIP_SHAPE)
                            .clickable(
                                enabled = callbacks.interactive,
                                onClick = callbacks.onOpenNodes
                            )
                            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_groups_all),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_expand_more_24dp),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(-90f)
                        )
                    }
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        if (hasGroups) {
            view.groups.take(GROUP_ROWS).forEach { group ->
                GroupRow(
                    group = group,
                    selected = group.id == view.selectedGuid,
                    enabled = callbacks.interactive,
                    onClick = { callbacks.onPickGroup(group) }
                )
            }
        } else {
            Text(
                text = stringResource(R.string.dashboard_groups_empty_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.dashboard_groups_empty_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupRow(
    group: DashboardGroupEntry,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    else MaterialTheme.colorScheme.surfaceContainerHigh
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = group.name.trim().firstOrNull()?.toString().orEmpty(),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = group.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.dashboard_group_nodes, group.nodeCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        when {
            // A region row has no profile yet: the plus says the tap will create the group.
            group.preset != null -> Icon(
                painter = painterResource(R.drawable.ic_add_24dp),
                contentDescription = stringResource(R.string.dashboard_add_widget_hint),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )

            selected -> Icon(
                painter = painterResource(R.drawable.ic_action_done),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )

            // Otherwise the chevron says the row opens the member sheet, like a Bettbox group card.
            else -> Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = stringResource(R.string.dashboard_groups_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(-90f)
            )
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
        UsageBar(
            primaryFraction = primary,
            secondaryFraction = secondary,
            primaryColor = MaterialTheme.colorScheme.primary
        )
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
            style = MaterialTheme.typography.displaySmall.copy(
                fontFeatureSettings = TABULAR_FIGURES
            ),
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

//endregion
