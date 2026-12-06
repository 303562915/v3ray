package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.enums.IpQuality
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.ui.mobile.compose.AppIconRow
import com.v2ray.ang.ui.mobile.compose.AppPolicyRouteNode
import com.v2ray.ang.ui.mobile.compose.cubicAt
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
    /** 0-100 cleanliness of the exit; null when the type lookup never answered. */
    val ipPurity: Int? = null,
    val ipOrganization: String?,
    val profileName: String,
    val profileServer: String,
    /** The outbound the app is currently on; a group row marks itself when its id matches. */
    val selectedGuid: String? = null,
    /** Exit address read over the system network; the page shows this while the tunnel is off. */
    val direct: SpeedtestManager.RemoteEndpointInfo? = null,
    val tick: DashboardTick,
    val groups: List<DashboardGroupEntry> = emptyList(),
    /** Stored app policies, read once whenever the page comes back to the front. */
    val topology: List<AppPolicyRouteNode> = emptyList(),
    /** Icons of the apps the sketch shows, loaded on demand and dropped with the page. */
    val topologyIcons: Map<String, ImageBitmap> = emptyMap(),
    /** What each sketched outbound resolves to, so its node can print the node and delay. */
    val topologyTargets: Map<String, RouteTargetStatus> = emptyMap(),
    /**
     * Live bytes per second per outbound tag, from the daemon's traffic sample. The sketch scales
     * each edge by the entry for that edge's tag, so an app that is idle stops moving.
     */
    val trafficByTag: Map<String, Long> = emptyMap(),
)

/** Callbacks the cards raise; kept together so every card takes the same arguments. */
internal data class DashboardCallbacks(
    val onToggle: () -> Unit,
    val onTestCurrent: () -> Unit,
    val onTestAll: () -> Unit,
    val onUpdateSubscriptions: () -> Unit,
    /** Leaves for the nodes tab; the policy sheet's footer chip is the shortcut into it. */
    val onOpenNodes: () -> Unit,
    /** Opens the policy picker sheet from the status card's choice cell. */
    val onOpenGroupSheet: () -> Unit,
    val onOpenPerApp: () -> Unit,
    /** Opens the routing-policy page; the topology card is its dashboard entry. */
    val onOpenAppPolicies: () -> Unit,
    /** Opens the editor of one policy from its node on the routing sketch. */
    val onTopologyOpenPolicy: (String) -> Unit = {},
    /** Re-points one policy at another outbound straight from the sketch. */
    val onTopologySetOutbound: (String, String) -> Unit = { _, _ -> },
    /** Enables or disables one policy from the sketch, keeping its stored settings. */
    val onTopologyToggleEnabled: (String, Boolean) -> Unit = { _, _ -> },
    /** Reorders two policies; the sketch moves the dragged node to the target node's slot. */
    val onTopologyMove: (fromPolicyId: String, toPolicyId: String) -> Unit = { _, _ -> },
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

/**
 * Card shell, matching FlClash's mobile card: 34 dp corners, 20 × 18 padding, content decides the
 * height. The fill is a soft top-to-bottom gradient instead of one flat swatch, and [glow] adds the
 * accent bloom the reference client shows behind a running tunnel.
 *
 * [flower] paints FlClash's corner rosette: a large twelve-lobed shape that bleeds past the card's
 * edge, clipped to the card, and turns one facet plus grows a little while the tunnel is up.
 */
@Composable
internal fun DashboardCardShell(
    onClick: (() -> Unit)? = null,
    glow: Boolean = false,
    flower: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val top = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f)
    val bottom = MaterialTheme.colorScheme.surfaceContainerLow
    val accent = MaterialTheme.colorScheme.primary
    Box(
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
    ) {
        if (flower) {
            CardFlower(
                active = glow,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 74.dp, y = (-78).dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = DashboardMetrics.CARD_PADDING_H.dp,
                    vertical = DashboardMetrics.CARD_PADDING_V.dp
                ),
            content = content
        )
    }
}

/** Size of the corner rosette; large enough that only one corner of it sits inside the card. */
private val FLOWER_SIZE = 250.dp

/**
 * FlClash's card decoration: a twelve-lobed rosette pinned past the card's top-end corner. It rests
 * as a plain disc in the card's own tone and, while the tunnel is up, turns half a facet
 * (`2π / 12 / 2`) and grows 12 % while picking up 12 % of the accent colour.
 */
@Composable
private fun CardFlower(active: Boolean, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = 520,
            easing = CubicBezierEasing(0.34f, 1.42f, 0.64f, 1f)
        ),
        label = "cardFlower"
    )
    val scheme = MaterialTheme.colorScheme
    val resting = scheme.surfaceContainerHigh
    val live = scheme.primary.copy(alpha = 0.14f).compositeOver(scheme.surfaceContainerLow)
    val fill = lerp(resting, live, progress)
    Canvas(
        modifier = modifier
            .size(FLOWER_SIZE)
            .graphicsLayer {
                rotationZ = 15f * progress
                val scale = 0.9f + 0.1f * progress
                scaleX = scale
                scaleY = scale
            }
    ) {
        drawPath(cookiePath(lobes = 12, progress = 1f, size = size), color = fill)
    }
}

/**
 * A path between a circle ([progress] = 0) and a lobed disc ([progress] = 1): every second vertex
 * is pulled in to [innerRatio] of the radius, which is the "cookie" shape Material uses for a
 * running surface.
 */
private fun cookiePath(lobes: Int, progress: Float, size: Size, innerRatio: Float = 0.78f): Path {
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    val outer = size.minDimension * 0.47f
    val path = Path()
    val steps = lobes * 2
    for (index in 0 until steps) {
        val angle = -PI / 2 + index * PI / lobes
        val target = if (index % 2 == 0) outer else outer * innerRatio
        val radius = outer + (target - outer) * progress
        val x = centerX + cos(angle).toFloat() * radius
        val y = centerY + sin(angle).toFloat() * radius
        if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

/** Card title row: glyph, title, and an optional chip right after the title, as FlClash does. */
@Composable
private fun CardHeader(
    iconRes: Int,
    title: String,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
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
            style = titleStyle,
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
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    Row(
        modifier = Modifier
            .clip(CHIP_SHAPE)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            BreathingDot(color = color)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = fontWeight),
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

/**
 * FlClash's 88 dp start/stop knob: a plain filled circle, so the glyph is the only thing that
 * changes shape when the tunnel comes up. The running state adds a breathing halo behind the disc
 * and crossfades the glyph to pause — the same "the button itself is the state" reading as the
 * reference client.
 */
@Composable
private fun ConnectKnob(
    isRunning: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = LocalDarkTheme.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
        label = "knobScale"
    )
    val halo = rememberInfiniteTransition(label = "knobHalo").animateFloat(
        initialValue = 0.10f,
        targetValue = 0.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "knobHaloAlpha"
    )
    val fill = when {
        isRunning -> colorFabActive
        isDarkTheme -> colorFabInactiveDark
        else -> colorFabInactiveLight
    }
    Box(
        modifier = modifier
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
                    radius = size.minDimension * 0.62f
                )
            }
            .clip(CircleShape)
            .background(fill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onToggle
            ),
        contentAlignment = Alignment.Center
    ) {
        Crossfade(
            targetState = isRunning,
            animationSpec = tween(durationMillis = 200),
            label = "knobGlyph"
        ) { running ->
            Icon(
                painter = painterResource(
                    if (running) R.drawable.ic_pause_24dp else R.drawable.ic_play_24dp
                ),
                contentDescription = stringResource(
                    if (running) R.string.acc_stop else R.string.acc_start
                ),
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
    }
}

/**
 * Status capsule: running, stopped, or probing delay. FlClash tints the running capsule's own
 * container with the ok tone, so the chip reads as a state at a glance instead of plain text.
 */
@Composable
private fun StatusChip(isRunning: Boolean, testing: Boolean, delay: Long?) {
    val target = when {
        testing -> MaterialTheme.colorScheme.onSurfaceVariant
        isRunning && delay != null && delay >= 0 -> colorPing
        isRunning -> colorFabActive
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 260),
        label = "statusChipColor"
    )
    val container by animateColorAsState(
        targetValue = if (isRunning && !testing) {
            colorPing.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(durationMillis = 260),
        label = "statusChipContainer"
    )
    val text = when {
        testing -> "…"
        isRunning -> stringResource(R.string.dashboard_status_running)
        else -> stringResource(R.string.dashboard_status_stopped)
    }
    Chip(
        text = text,
        color = color,
        dot = isRunning && !testing,
        container = container,
        fontWeight = FontWeight.SemiBold
    )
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
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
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
        DashboardCard.Topology -> TopologyCard(view, callbacks)
        DashboardCard.Speed -> SpeedCard(view)
        DashboardCard.Memory -> MemoryCard(view)
        DashboardCard.Intranet -> IntranetCard(view)
        DashboardCard.Quick -> QuickCard(callbacks)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    DashboardCardShell(glow = view.isRunning, flower = true) {
        CardHeader(
            iconRes = R.drawable.ic_qu_switch_24dp,
            title = stringResource(R.string.dashboard_state_title),
            titleStyle = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold
            ),
            inline = { StatusChip(view.isRunning, view.testing, view.delayMillis) }
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // While the tunnel is off the figures come from the DIRECT lookup instead, so the card
            // always answers "what am I on" rather than going blank.
            val exitCountry = if (view.isRunning) view.country else view.direct?.country
            val exitIp = if (view.isRunning) view.ipAddress else view.direct?.ipAddress
            val exitQuality = if (view.isRunning) view.ipQuality else view.direct?.quality
            val exitPurity = if (view.isRunning) view.ipPurity else view.direct?.purity
            val exitOrganization = if (view.isRunning) view.ipOrganization else view.direct?.organization
            CountryBadge(
                country = exitCountry,
                checking = view.testing,
                enabled = callbacks.interactive,
                onClick = callbacks.onTestCurrent
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                if (exitIp.isNullOrBlank()) {
                    // Nothing known yet is a loading state, not a dash.
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(30.dp),
                        shape = RoundedCornerShape(8.dp)
                    )
                } else {
                    Text(
                        text = exitIp,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.6).sp,
                            fontFeatureSettings = TABULAR_FIGURES
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(4.dp))
                // A wrapping row, not a plain Row: delay + type + purity can be wider than this
                // column on a narrow phone, and a plain Row would clip the trailing chip down to its
                // background — the purity pill must keep its number.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (view.isRunning) {
                        DelayLabel(view.delayMillis, view.testing)
                    } else {
                        Chip(
                            text = stringResource(R.string.dashboard_direct),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (exitQuality != null) {
                        QualityChip(exitQuality)
                    }
                    if (exitPurity != null) {
                        PurityChip(exitPurity)
                    }
                }
                if (exitOrganization.isNullOrBlank()) {
                    if (!view.isRunning && view.direct == null) {
                        Spacer(Modifier.height(4.dp))
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth(0.42f)
                                .height(11.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = exitOrganization,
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
                enabled = callbacks.interactive,
                // Anchor to the top so the knob never drifts when the exit figures load in:
                // the row it sits in grows and shrinks as skeletons swap for real values.
                modifier = Modifier.align(Alignment.Top)
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            MetricCell(
                label = stringResource(R.string.dashboard_uptime),
                value = if (view.isRunning) formatUptime(view.tick.uptimeMillis) else "—",
                modifier = Modifier.weight(1f)
            )
            // Bettbox puts the current selection on the profile card; here it is the policy line:
            // the group when a group is the exit, the node when one node is pinned, and a tap opens
            // the picker instead of a card full of group rows.
            val activePolicy = view.groups.firstOrNull { it.id == view.selectedGuid }?.name
                ?.takeIf { it.isNotBlank() }
                ?: view.profileName.ifBlank { stringResource(R.string.dashboard_no_profile) }
            ChoiceCell(
                label = stringResource(R.string.dashboard_current_policy),
                value = activePolicy,
                enabled = callbacks.interactive,
                onClick = callbacks.onOpenGroupSheet,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * FlClash's exit badge: a 48 dp clover carrying the opposite flag, tap re-probes the exit. Its lobes
 * turn a quarter while the probe runs — a clover looks the same every quarter turn, so it can stop
 * on the next one. Until a region is known the tile is a skeleton, so an unknown badge never looks
 * like a value.
 */
@Composable
private fun CountryBadge(
    country: String?,
    checking: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val code = remember(country) { countryCodeOf(country) }
    if (code == null) {
        SkeletonBox(
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp)
        )
        return
    }
    val turn = remember { Animatable(0f) }
    LaunchedEffect(checking) {
        if (checking) {
            while (true) {
                // Keep the angle small: a probe can repeat for minutes and a growing float would
                // eventually stop moving by a visible quarter turn.
                turn.snapTo(turn.value % 360f)
                turn.animateTo(
                    targetValue = turn.value + 90f,
                    animationSpec = tween(durationMillis = 1_500, easing = LinearEasing)
                )
            }
        } else {
            // Stop on the nearest quarter, which is where a quarter-turn-symmetric clover rests.
            val rest = ceil(turn.value / 90f) * 90f
            turn.animateTo(
                targetValue = rest,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
            )
        }
    }
    val fill = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer { rotationZ = turn.value }
        ) {
            drawClover(fill)
        }
        Text(
            text = flagEmoji(code),
            fontSize = 21.sp,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Four lobes plus a centre, which is the clover the reference badge is cut from. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawClover(color: Color) {
    val radius = size.minDimension * 0.285f
    val shift = size.minDimension * 0.175f
    val cx = size.width / 2f
    val cy = size.height / 2f
    drawCircle(color, radius, Offset(cx - shift, cy))
    drawCircle(color, radius, Offset(cx + shift, cy))
    drawCircle(color, radius, Offset(cx, cy - shift))
    drawCircle(color, radius, Offset(cx, cy + shift))
    drawCircle(color, radius * 0.92f, Offset(cx, cy))
}

/**
 * The two-letter region a flag needs. Endpoints answer with either an ISO code or a country name,
 * so a name is mapped back through the platform's own locale data instead of a hand-kept table.
 */
private fun countryCodeOf(country: String?): String? {
    val raw = country?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val upper = raw.uppercase(Locale.ROOT)
    if (upper.length == 2 && upper.all { it in 'A'..'Z' }) return upper
    return countryNameToCode[upper.lowercase(Locale.ROOT)]
}

private val countryNameToCode: Map<String, String> by lazy {
    val map = HashMap<String, String>(512)
    Locale.getISOCountries().forEach { iso ->
        map[iso.lowercase(Locale.ROOT)] = iso
        map[Locale("", iso).displayCountry.lowercase(Locale.ROOT)] = iso
        map[Locale("en", iso).displayCountry.lowercase(Locale.ROOT)] = iso
    }
    map
}

/** "JP" becomes the regional-indicator pair the system emoji font draws as a flag. */
private fun flagEmoji(code: String): String {
    if (code.length != 2) return code
    val builder = StringBuilder()
    code.uppercase(Locale.ROOT).forEach { letter ->
        if (letter in 'A'..'Z') {
            builder.appendCodePoint(0x1F1E6 + (letter - 'A'))
        }
    }
    return builder.toString()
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
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = color,
            maxLines = 1
        )
    }
}

/**
 * Cleanliness of the exit on the same 0-100 scale a reputation API reports, printed right behind the
 * type chip so "what kind of line is it" and "how clean is it" read as one statement.
 *
 * It is an estimate derived from the type answer the card already has (see `IpPurity`), which is why
 * it never costs a second request and never shows a score the type itself does not support. Green
 * above [PURITY_GOOD], amber in between, red below [PURITY_FAIR] — the same three-way split the
 * quality chip uses, only with the number spelled out.
 */
@Composable
private fun PurityChip(score: Int) {
    val color = when {
        score >= PURITY_GOOD -> colorPing
        score >= PURITY_FAIR -> MaterialTheme.colorScheme.tertiary
        else -> colorPingRed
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
        // The number leads and is set in a bigger, bold face; the label trails and is small. That
        // way the score is the first thing the eye lands on and the one thing a tight row can never
        // hide behind the label.
        Text(
            text = score.toString(),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = TABULAR_FIGURES
            ),
            color = color,
            maxLines = 1
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = stringResource(R.string.dashboard_ip_purity),
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.85f),
            maxLines = 1
        )
    }
}

/** Score at or above which an exit reads as clean, and the floor for a "usable" one. */
private const val PURITY_GOOD = 85
private const val PURITY_FAIR = 60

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

/**
 * The same label-over-value pair, except the value is a choice: it carries a chevron and the whole
 * cell opens the policy picker sheet.
 */
@Composable
private fun ChoiceCell(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_FIGURES
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(16.dp)
            )
        }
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

/** A node of the dashboard's routing sketch; the policy page draws the full map. */
private val TOPOLOGY_NODE_HEIGHT = 56.dp
private val TOPOLOGY_NODE_GAP = 8.dp
private val TOPOLOGY_NODE_SHAPE = RoundedCornerShape(14.dp)

/** The dashboard only sketches the first few policies; tapping through shows every one. */
internal const val MAX_HOME_TOPOLOGY_NODES = 4

/**
 * Packet timing per edge, in milliseconds for one crossing of the edge.
 *
 * An edge is driven by the outbound it points at, not by one global clock:
 * [TOPOLOGY_FLOW_QUIET_MILLIS] is the slow drift of an outbound carrying nothing,
 * [TOPOLOGY_FLOW_BUSY_MILLIS] the cap for a firehose, and anything in between is interpolated from
 * the measured rate by [topologyEdgeCycleMillis].
 *
 * The scale is logarithmic between [TOPOLOGY_FLOW_FLOOR_BPS] and [TOPOLOGY_FLOW_CEIL_BPS], because
 * real link speeds do not sit in a narrow band: a text page and a 4K stream are three orders of
 * magnitude apart, and a linear scale would pin both ends (everything above a few tens of KB/s
 * read as "full speed"). On this curve 30 KB/s, 300 KB/s and 3 MB/s all look clearly different, and
 * the crawl of an idle edge is never mistaken for a busy one.
 */
private const val TOPOLOGY_FLOW_QUIET_MILLIS = 7000
private const val TOPOLOGY_FLOW_BUSY_MILLIS = 260

/** Below this rate an edge is treated as idle and only drifts, in bytes per second. */
private const val TOPOLOGY_FLOW_FLOOR_BPS = 2 * 1024f

/** At this rate an edge reaches the busy cap, in bytes per second. */
private const val TOPOLOGY_FLOW_CEIL_BPS = 8 * 1024 * 1024f

/**
 * How quickly an edge adopts a new rate, in seconds. Speeding up is meant to be felt within a frame
 * or two of the sample arriving, while slowing down is deliberately lazier so the end of a burst
 * settles instead of snapping the packet back to a crawl.
 */
private const val TOPOLOGY_FLOW_SPEED_UP_SECONDS = 0.25f
private const val TOPOLOGY_FLOW_SLOW_DOWN_SECONDS = 0.6f

/** Each edge starts this far into the cycle, so several packets never line up. */
private const val TOPOLOGY_FLOW_STAGGER = 0.17f

/** Outbounds a node can be re-pointed at without opening the policy editor. */
private val TOPOLOGY_QUICK_TARGETS = listOf(
    AppConfig.TAG_PROXY,
    AppConfig.TAG_DIRECT,
    AppConfig.TAG_BLOCKED
)

/**
 * The routing map as a dashboard card: policies on the left, the outbound each one resolves to on
 * the right. Reading the map is what most people open the home page for, so a tap on the card's
 * empty area still opens the page that edits it.
 *
 * The nodes are live: a policy node opens a menu (edit, re-point, enable) and long-press drags to
 * another priority slot, while an outbound node highlights the edges ending on it. Both callbacks
 * write through the same handlers the policy page uses, so the sketch never holds a second copy.
 *
 * No app icons and no exit probe are read here: the sketch must stay cheap, and the page behind it
 * resolves both on demand.
 */
@Composable
private fun TopologyCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    val nodes = view.topology
    val interactive = callbacks.interactive
    DashboardCardShell(
        onClick = if (interactive) callbacks.onOpenAppPolicies else null
    ) {
        CardHeader(
            iconRes = R.drawable.ic_share_24dp,
            title = stringResource(R.string.dashboard_topology_title),
            titleStyle = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold
            )
        )
        Spacer(Modifier.height(10.dp))
        if (nodes.isEmpty()) {
            Text(
                text = stringResource(R.string.dashboard_topology_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            TopologyGraph(
                nodes = nodes.take(MAX_HOME_TOPOLOGY_NODES),
                appIcons = view.topologyIcons,
                targetStatus = view.topologyTargets,
                trafficByTag = view.trafficByTag,
                running = view.isRunning,
                interactive = interactive,
                onOpenPolicy = callbacks.onTopologyOpenPolicy,
                onSetOutbound = callbacks.onTopologySetOutbound,
                onToggleEnabled = callbacks.onTopologyToggleEnabled,
                onMove = callbacks.onTopologyMove
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.dashboard_topology_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TopologyGraph(
    nodes: List<AppPolicyRouteNode>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    /** Live bytes per second per outbound tag: each edge travels at the rate it is carrying. */
    trafficByTag: Map<String, Long>,
    /** False while the tunnel is down: no packets then, because nothing is being carried. */
    running: Boolean,
    interactive: Boolean,
    onOpenPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMove: (fromPolicyId: String, toPolicyId: String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val tags = remember(nodes) { nodes.map { it.tag }.distinct() }
    // The outbound one tap is holding open: its edges stay bright while the rest fade back.
    var highlightedTag by remember(nodes) { mutableStateOf<String?>(null) }
    // Reorder state: which node is held and how far it has travelled on this gesture.
    var draggingIndex by remember(nodes) { mutableStateOf(-1) }
    var dragDelta by remember(nodes) { mutableStateOf(0f) }

    // The same travelling packet the policy page draws, but one clock per edge: each edge advances
    // at the rate the outbound behind it is really carrying, so an app that is idle drifts almost
    // imperceptibly while the one streaming crosses in under a third of a second. Phases start
    // staggered, the way the single shared clock used to offset them, and are then accumulated
    // rather than restarted, so a rate change never teleports a packet: only the speed it travels at
    // changes, and that speed eases in over [TOPOLOGY_FLOW_SPEED_UP_SECONDS] instead of snapping to
    // the new sample. The loop only runs while this card is composed, which is exactly while the
    // home tab is on screen.
    val phases = remember(nodes.size) {
        mutableStateListOf<Float>().apply {
            repeat(nodes.size) { index -> add((index * TOPOLOGY_FLOW_STAGGER) % 1f) }
        }
    }
    // The crossing time each edge is currently drawn at. Plain array: the phases above are state and
    // already drive recomposition every frame, so this rides along without a second snapshot write.
    val cycles = remember(nodes.size) {
        FloatArray(nodes.size) { TOPOLOGY_FLOW_QUIET_MILLIS.toFloat() }
    }
    // The packets belong to the tunnel, not to the sketch: they fade in the instant it starts and
    // out the instant it stops, which is the state change that has to read first — the first traffic
    // sample only arrives a second later.
    val flowAlpha by animateFloatAsState(
        targetValue = if (running) 1f else 0f,
        animationSpec = tween(durationMillis = if (running) 220 else 320),
        label = "topologyFlow"
    )
    val latestNodes by rememberUpdatedState(nodes)
    val latestTraffic by rememberUpdatedState(trafficByTag)
    val latestRunning by rememberUpdatedState(running)
    LaunchedEffect(nodes.size) {
        var previousFrame = 0L
        // True once a stopped tunnel has parked its packets: rewriting the same zero every frame
        // would keep waking the snapshot system for nothing.
        var parked = false
        while (true) {
            withFrameNanos { now ->
                // The frame clock stops while the host is not visible, so a single step is capped
                // instead of letting packets jump most of an edge when the card comes back.
                val elapsed = if (previousFrame == 0L) {
                    0f
                } else {
                    ((now - previousFrame) / 1_000_000f).coerceAtMost(0.25f)
                }
                previousFrame = now
                if (elapsed <= 0f) return@withFrameNanos
                if (!latestRunning) {
                    // Every packet goes back to its start and stops there, so starting the service
                    // launches them from the app side instead of resuming a stale mid-edge run, and
                    // a stopped service never shows a packet moving with nothing behind it.
                    if (!parked) {
                        parked = true
                        cycles.fill(TOPOLOGY_FLOW_QUIET_MILLIS.toFloat())
                        for (index in phases.indices) phases[index] = 0f
                    }
                    return@withFrameNanos
                }
                parked = false
                latestNodes.forEachIndexed { index, node ->
                    if (index >= phases.size) return@forEachIndexed
                    val target = topologyEdgeCycleMillis(
                        topologyEdgeBps(node, latestTraffic)
                    )
                    val current = cycles.getOrElse(index) { target }
                    val tau = if (target < current) {
                        TOPOLOGY_FLOW_SPEED_UP_SECONDS
                    } else {
                        TOPOLOGY_FLOW_SLOW_DOWN_SECONDS
                    }
                    val next = current + (target - current) *
                        (1f - exp(-elapsed / tau))
                    cycles[index] = next
                    phases[index] = (phases[index] + elapsed / (next / 1_000f)) % 1f
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
    ) {
        val density = LocalDensity.current
        val connector = 26.dp
        // Read once: inside the Box the BoxScope's own width shadows the constraint scope's.
        val graphWidth = maxWidth
        val rightWidth = (graphWidth * 0.32f).coerceIn(70.dp, 112.dp)
        val leftWidth = (graphWidth - rightWidth - connector).coerceAtLeast(96.dp)
        val row = TOPOLOGY_NODE_HEIGHT + TOPOLOGY_NODE_GAP
        val rowPx = with(density) { row.toPx() }
        val leftHeight = row * nodes.size.toFloat() - TOPOLOGY_NODE_GAP
        val rightHeight = row * tags.size.toFloat() - TOPOLOGY_NODE_GAP
        val graphHeight = maxOf(leftHeight, rightHeight)
        val rightTop = (graphHeight - rightHeight) / 2f

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(graphHeight)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val startX = leftWidth.toPx()
                val endX = size.width - rightWidth.toPx()
                val control = connector.toPx() * 0.5f
                // One path reused per edge keeps the draw pass allocation-free.
                val path = Path()
                nodes.forEachIndexed { index, node ->
                    val targetIndex = tags.indexOf(node.tag)
                    if (targetIndex < 0) return@forEachIndexed
                    val pinned = highlightedTag == node.tag
                    val dimmed = highlightedTag != null && !pinned
                    val startY = (row * index.toFloat() + TOPOLOGY_NODE_HEIGHT / 2f).toPx()
                    val endY = (rightTop + row * targetIndex.toFloat() +
                        TOPOLOGY_NODE_HEIGHT / 2f).toPx()
                    path.reset()
                    path.moveTo(startX, startY)
                    path.cubicTo(startX + control, startY, endX - control, endY, endX, endY)
                    drawPath(
                        path = path,
                        color = topologyColor(node.tag, scheme).copy(
                            alpha = when {
                                dimmed -> 0.12f
                                node.enabled -> 0.65f
                                else -> 0.25f
                            }
                        ),
                        style = Stroke(
                            width = (if (pinned) 2.dp else 1.3.dp).toPx(),
                            cap = StrokeCap.Round
                        )
                    )
                    // A packet running along the edge, toward the outbound only, so the direction of
                    // the route reads without a legend. Its position comes from this edge's own
                    // phase, which the clock advances at the rate this outbound is carrying, and it
                    // only exists while the tunnel does.
                    if (flowAlpha > 0.01f) {
                        val travel = phases.getOrElse(index) { 0f }
                        drawCircle(
                            color = topologyColor(node.tag, scheme).copy(
                                alpha = (if (dimmed) 0.2f else 0.95f) * flowAlpha
                            ),
                            radius = 2.2.dp.toPx(),
                            center = Offset(
                                cubicAt(startX, startX + control, endX - control, endX, travel),
                                cubicAt(startY, startY, endY, endY, travel)
                            )
                        )
                    }
                }
            }
            nodes.forEachIndexed { index, node ->
                val dragging = index == draggingIndex
                var menuOpen by remember(node.policyId) { mutableStateOf(false) }
                Box(
                    modifier = Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .offset(
                            x = 0.dp,
                            y = row * index.toFloat() + if (dragging) {
                                with(density) { dragDelta.toDp() }
                            } else {
                                0.dp
                            }
                        )
                        .width(leftWidth)
                        .height(TOPOLOGY_NODE_HEIGHT)
                ) {
                    TopologyPolicyBox(
                        node = node,
                        appIcons = appIcons,
                        onClick = if (interactive) ({ menuOpen = true }) else null,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(node.policyId, rowPx, interactive) {
                                if (!interactive) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingIndex = index
                                        dragDelta = 0f
                                    },
                                    onDragCancel = {
                                        draggingIndex = -1
                                        dragDelta = 0f
                                    },
                                    onDragEnd = {
                                        val shift = if (rowPx > 0f) {
                                            (dragDelta / rowPx).roundToInt()
                                        } else {
                                            0
                                        }
                                        val target = (index + shift)
                                            .coerceIn(0, nodes.lastIndex)
                                        if (target != index) {
                                            onMove(node.policyId, nodes[target].policyId)
                                        }
                                        draggingIndex = -1
                                        dragDelta = 0f
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDelta += amount.y
                                    }
                                )
                            }
                    )
                    TopologyPolicyMenu(
                        expanded = menuOpen,
                        node = node,
                        onDismiss = { menuOpen = false },
                        onOpenPolicy = onOpenPolicy,
                        onSetOutbound = onSetOutbound,
                        onToggleEnabled = onToggleEnabled
                    )
                }
            }
            tags.forEachIndexed { index, tag ->
                TopologyTargetBox(
                    tag = tag,
                    color = topologyColor(tag, scheme),
                    selected = highlightedTag == tag,
                    status = targetStatus[tag],
                    onClick = if (interactive) {
                        { highlightedTag = if (highlightedTag == tag) null else tag }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .offset(x = graphWidth - rightWidth, y = rightTop + row * index.toFloat())
                        .width(rightWidth)
                        .height(TOPOLOGY_NODE_HEIGHT)
                )
            }
        }
    }
}

/**
 * The one menu a policy node opens: everything the policy page can do to a stored policy except
 * deleting it, which stays on the page that lists the apps.
 */
@Composable
private fun TopologyPolicyMenu(
    expanded: Boolean,
    node: AppPolicyRouteNode,
    onDismiss: () -> Unit,
    onOpenPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.app_policy_edit_title)) },
            onClick = {
                onDismiss()
                onOpenPolicy(node.policyId)
            }
        )
        Text(
            text = stringResource(R.string.dashboard_topology_outbound),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
        (TOPOLOGY_QUICK_TARGETS + node.tag).distinct().forEach { tag ->
            val current = tag == node.tag
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(topologyColor(tag, MaterialTheme.colorScheme))
                        )
                        Text(
                            text = tag,
                            color = if (current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                },
                onClick = {
                    onDismiss()
                    if (!current) onSetOutbound(node.policyId, tag)
                }
            )
        }
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (node.enabled) {
                            R.string.app_policy_route_map_disable
                        } else {
                            R.string.app_policy_route_map_enable
                        }
                    )
                )
            },
            onClick = {
                onDismiss()
                onToggleEnabled(node.policyId, !node.enabled)
            }
        )
    }
}

/**
 * Bytes per second the edge behind [node] is carrying right now.
 *
 * The core counts per outbound tag, and each enabled policy gets its own copy
 * (`apppolicy-<policy id>`, group members under `apppolicy-<policy id>-…`), so the policy's own
 * counters are read first: that is what makes one edge follow the app it belongs to instead of
 * following every app that happens to share the same node. A policy with no copy — a builtin
 * target, or per-app routing turned off — falls back to its shared outbound, which is the most the
 * shared counter can say.
 */
private fun topologyEdgeBps(node: AppPolicyRouteNode, byTag: Map<String, Long>): Long {
    if (byTag.isEmpty()) return 0L

    val cloneTag = "${AppConfig.TAG_APP_POLICY_PREFIX}-${node.policyId}"
    val clonePrefix = "$cloneTag-"
    var clonedTotal: Long? = byTag[cloneTag]
    byTag.forEach { (key, value) ->
        if (key.startsWith(clonePrefix)) clonedTotal = (clonedTotal ?: 0L) + value
    }
    clonedTotal?.let { return it }

    var shared = byTag[node.tag] ?: 0L
    val memberPrefix = AppConfig.TAG_PROXY + "-" + node.tag + "-"
    byTag.forEach { (key, value) ->
        if (key.startsWith(memberPrefix)) shared += value
    }
    return shared
}

/**
 * Milliseconds one crossing of an edge takes at [bps].
 *
 * The scale is logarithmic between [TOPOLOGY_FLOW_FLOOR_BPS] and [TOPOLOGY_FLOW_CEIL_BPS]: an edge
 * carrying nothing drifts at [TOPOLOGY_FLOW_QUIET_MILLIS], one carrying the ceiling or more crosses
 * in [TOPOLOGY_FLOW_BUSY_MILLIS], and every step in between is an order of magnitude of the real
 * rate, so the sketch keeps following the link instead of pinning at full speed as soon as any
 * traffic starts.
 */
private fun topologyEdgeCycleMillis(bps: Long): Float {
    val quiet = TOPOLOGY_FLOW_QUIET_MILLIS.toFloat()
    val busy = TOPOLOGY_FLOW_BUSY_MILLIS.toFloat()
    val rate = bps.toFloat()
    if (rate <= 0f) return quiet
    val idleBps = TOPOLOGY_FLOW_FLOOR_BPS
    val fullBps = TOPOLOGY_FLOW_CEIL_BPS
    val load = if (rate <= idleBps) {
        0f
    } else {
        val span = ln(1f + (fullBps - idleBps) / idleBps)
        (ln(1f + (rate - idleBps) / idleBps) / span).coerceIn(0f, 1f)
    }
    return quiet - (quiet - busy) * load
}

/** One outbound keeps the colour it has on the policy page, so the two maps read the same. */
private fun topologyColor(tag: String, scheme: ColorScheme): Color = when (tag) {
    AppConfig.TAG_PROXY -> scheme.primary
    AppConfig.TAG_DIRECT -> scheme.tertiary
    AppConfig.TAG_BLOCKED -> scheme.error
    else -> listOf(scheme.secondary, scheme.primary, scheme.tertiary, scheme.error)[
        Math.floorMod(tag.hashCode(), 4)
    ]
}

@Composable
private fun TopologyPolicyBox(
    node: AppPolicyRouteNode,
    appIcons: Map<String, ImageBitmap>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(TOPOLOGY_NODE_SHAPE)
            .background(MaterialTheme.colorScheme.surface)
            .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant, TOPOLOGY_NODE_SHAPE)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        // Icons on top and the label underneath: the app row is what identifies the policy at a
        // glance, so it takes the larger half of the node, the same way the policy page draws it.
        AppIconRow(
            node = node,
            appIcons = appIcons,
            colorScheme = MaterialTheme.colorScheme,
            iconSize = 20.dp
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (node.untitled) {
                stringResource(R.string.app_policy_route_map_untitled)
            } else {
                node.title
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = if (node.enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            }
        )
    }
}

@Composable
private fun TopologyTargetBox(
    tag: String,
    color: Color,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    /** The node behind this outbound and its last delay, when the page managed to resolve them. */
    status: RouteTargetStatus? = null,
    onClick: (() -> Unit)? = null
) {
    val nodeName = status?.nodeName?.takeIf { it.isNotBlank() && it != tag }
    val delayMillis = status?.delayMillis ?: 0L
    Column(
        modifier = modifier
            .clip(TOPOLOGY_NODE_SHAPE)
            .background(
                if (selected) {
                    color.copy(alpha = 0.14f)
                        .compositeOver(MaterialTheme.colorScheme.surface)
                } else {
                    MaterialTheme.colorScheme.surface
                }
            )
            .border(
                width = if (selected) 1.2.dp else 0.6.dp,
                color = if (selected) color else MaterialTheme.colorScheme.outlineVariant,
                shape = TOPOLOGY_NODE_SHAPE
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Text(
                text = tag,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (nodeName != null || delayMillis > 0L) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (nodeName != null) {
                    Text(
                        text = nodeName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (delayMillis > 0L) {
                    Text(
                        text = stringResource(R.string.server_test_delay_value, delayMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorPing,
                        maxLines = 1
                    )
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
