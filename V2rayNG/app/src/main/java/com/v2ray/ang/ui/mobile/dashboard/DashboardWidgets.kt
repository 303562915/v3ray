package com.v2ray.ang.ui.mobile.dashboard

import android.graphics.BlurMaskFilter
import android.graphics.Paint as FrameworkPaint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.lerp as lerpOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate as scopeRotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DefaultProxyAppTraffic
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.IpQuality
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.ui.mobile.compose.AppIconRow
import com.v2ray.ang.ui.mobile.compose.FlagIcon
import com.v2ray.ang.ui.mobile.compose.flClashCardShadow
import com.v2ray.ang.ui.mobile.compose.AppPolicyRouteNode
import com.v2ray.ang.ui.mobile.compose.cubicAt
import com.v2ray.ang.ui.mobile.compose.rememberTopologyFlow
import com.v2ray.ang.ui.mobile.compose.rememberVectorResource
import com.v2ray.ang.ui.mobile.compose.topologyEdgeTotal
import com.v2ray.ang.ui.mobile.compose.activePolicyIconPackages
import com.v2ray.ang.ui.mobile.compose.topologyEdgeBps
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import com.v2ray.ang.ui.mobile.main.ConnectionRequest
import java.util.Locale

/** Everything a card needs to draw itself, sampled once per tick. */
internal data class DashboardViewState(
    val isRunning: Boolean,
    val statusText: String,
    val connectionRequest: ConnectionRequest?,
    val needsImport: Boolean,
    val importing: Boolean,
    val delayMillis: Long?,
    val testing: Boolean,
    val country: String?,
    val ipAddress: String?,
    val ipQuality: IpQuality?,
    /** Whether the slower type/purity lookup has settled for this exit. */
    val ipQualityChecked: Boolean = false,
    /**
     * True when the exit lookup finished without an address (every endpoint failed). The card then
     * prints the unknown state and keeps its retry tap, instead of shimmering until the tunnel stops.
     */
    val exitLookupFailed: Boolean = false,
    /** One status-card shimmer phase, shared by all placeholders and read only while drawing. */
    val skeletonSweep: State<Float>? = null,
    /** 0-100 cleanliness of the exit; null when the type lookup never answered. */
    val ipPurity: Int? = null,
    val ipOrganization: String?,
    val profileName: String,
    val profileServer: String,
    val profileType: EConfigType? = null,
    /** The outbound the app is currently on; a group row marks itself when its id matches. */
    val selectedGuid: String? = null,
    /** Exit address read over the system network; the page shows this while the tunnel is off. */
    val direct: SpeedtestManager.RemoteEndpointInfo? = null,
    val tick: DashboardTick,
    val showInlineSpeed: Boolean = true,
    val groups: List<DashboardGroupEntry> = emptyList(),
    /** Stored app policies, read once whenever the page comes back to the front. */
    val topology: List<AppPolicyRouteNode> = emptyList(),
    val policyReady: Boolean,
    /** Icons of the apps the sketch shows, loaded on demand and dropped with the page. */
    val topologyIcons: Map<String, ImageBitmap> = emptyMap(),
    /** What each sketched outbound resolves to, so its node can print the node and delay. */
    val topologyTargets: Map<String, RouteTargetStatus> = emptyMap(),
    /**
     * Live bytes per second per outbound tag, from the daemon's traffic sample. The sketch scales
     * each edge by the entry for that edge's tag, so an app that is idle stops moving.
     */
    val trafficByTag: Map<String, Long> = emptyMap(),
    /** Cumulative bytes per outbound tag since connect; drives the per-policy "used" figures. */
    val trafficByTagTotal: Map<String, Long> = emptyMap(),
    val activePolicyApps: Map<String, Set<String>> = emptyMap(),
    val defaultProxyApps: List<DefaultProxyAppTraffic> = emptyList(),
)

/** Callbacks the cards raise; kept together so every card takes the same arguments. */
internal data class DashboardCallbacks(
    /** Carries the target instead of "flip it": a fast second tap has to be able to cancel. */
    val onToggle: (running: Boolean) -> Unit,
    val onPaste: () -> Unit,
    val onScan: () -> Unit,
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
    /** Opens the shared current-policy sheet on the group represented by a topology outbound tag. */
    val onTopologyOpenGroup: (String) -> Unit = {},
    /** Makes a policy group the default proxy, using the same SelectServer action as the sheet. */
    val onTopologySetDefaultGroup: (String) -> Unit = {},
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
    bottomPadding: Dp = DashboardMetrics.CARD_PADDING_V.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val top = if (flower) {
        scheme.primary.copy(alpha = if (glow) 0.32f else 0.18f).compositeOver(scheme.surfaceContainerHigh)
    } else {
        scheme.surfaceContainerHigh.copy(alpha = 0.72f)
    }
    val bottom = scheme.surfaceContainerLow
    val accent = scheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .flClashCardShadow(DashboardMetrics.CARD_RADIUS.dp)
            .clip(CARD_SHAPE)
            .background(Brush.verticalGradient(listOf(top, bottom)))
            .border(
                width = 0.7.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        if (flower) accent.copy(alpha = 0.50f) else scheme.outlineVariant.copy(alpha = 0.75f),
                        scheme.outlineVariant.copy(alpha = 0.30f)
                    )
                ),
                shape = CARD_SHAPE
            )
            .drawWithCache {
                val center = Offset(size.width * 0.92f, size.height * 0.08f)
                val radius = (size.width * 0.72f).coerceAtLeast(1f)
                val bloom = if (flower) {
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = if (glow) 0.28f else 0.10f), Color.Transparent),
                        center = center,
                        radius = radius
                    )
                } else null
                onDrawBehind {
                    if (bloom != null) drawCircle(bloom, radius, center)
                }
            }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        if (flower) {
            CardFlower(
                active = glow,
                modifier = Modifier
                    // The decoration follows the content bounds without contributing to card height.
                    .matchParentSize()
                    .wrapContentSize(align = Alignment.TopEnd, unbounded = true)
                    .offset(x = 60.dp, y = (-66).dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = DashboardMetrics.CARD_PADDING_H.dp,
                    top = DashboardMetrics.CARD_PADDING_V.dp,
                    end = DashboardMetrics.CARD_PADDING_H.dp,
                    bottom = bottomPadding
                ),
            content = content
        )
    }
}

/** Size of the corner rosette; large enough that only one corner of it sits inside the card. */
private val FLOWER_SIZE = 240.dp

/** A twelve-lobed backdrop in both states; running adds accent tint, rotation and scale. */
@Composable
private fun CardFlower(active: Boolean, modifier: Modifier = Modifier) {
    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = START_MORPH_MS,
            easing = EaseOutBack
        ),
        label = "cardFlower"
    )
    val scheme = MaterialTheme.colorScheme
    val resting = scheme.surfaceContainerHigh
    val live = scheme.primary.copy(alpha = 0.12f).compositeOver(scheme.surfaceContainerLow)
    Box(
        modifier = modifier
            .size(FLOWER_SIZE)
            .drawWithCache {
                val outline = Path()
                CARD_COOKIE.into(
                    out = outline,
                    progress = 1f,
                    size = size,
                    depth = COOKIE_DEPTH,
                    radiusFraction = 0.47f
                )
                onDrawBehind {
                    val phase = progress
                    val zoom = 1f + 0.12f * phase
                    withTransform({
                        rotate(360f / 12f * phase)
                        scale(zoom, zoom)
                    }) {
                        drawPath(outline, color = lerp(resting, live, phase.coerceIn(0f, 1f)))
                    }
                }
            }
    )
}

/**
 * The "cookie" outline Material draws for a running surface, sampled densely instead of as one
 * vertex per lobe: the radius follows a cosine between lobe and valley, so the shape has no
 * corners at any scale and no facet is ever visible while it turns.
 *
 * Sampling density is chosen by geometry, not by feel. A chord across the old one-vertex-per-lobe
 * polygon misses the true arc by `R(1 - cos(π/lobes))` — 1.52 % of the radius at 18 points, which
 * is a visible flat side on an 88 dp button. The table is [samplesPerLobe] points a lobe, and the
 * sagitta there is `R(1 - cos(π/(lobes * samplesPerLobe)))`: at 64 points a lobe that is 1021 times
 * smaller for the nine-lobe button and 1022 times for the twelve-lobe rosette, which puts the worst
 * error under a hundredth of a pixel at any density. Past that the outline is only limited by the
 * float grid, which is why the table is not denser.
 *
 * The trig is evaluated once at construction; a frame then only multiplies and translates.
 */
private class CookieTable(lobes: Int, samplesPerLobe: Int) {
    private val samples = lobes * samplesPerLobe
    private val cosTable = FloatArray(samples)
    private val sinTable = FloatArray(samples)
    /** 0 at a lobe tip, 1 in a valley; the cosine that shapes the outline. */
    private val lobeTable = FloatArray(samples)

    init {
        for (index in 0 until samples) {
            val angle = -PI / 2 + 2.0 * PI * index / samples
            cosTable[index] = cos(angle).toFloat()
            sinTable[index] = sin(angle).toFloat()
            lobeTable[index] = ((1.0 - cos(lobes * angle)) / 2.0).toFloat()
        }
    }

    /**
     * Writes the outline for [progress] (0 = circle, 1 = full cookie) into [out] reusing it, so a
     * per-frame morph allocates nothing. [depth] is how far a valley sits inside a lobe tip.
     */
    fun into(out: Path, progress: Float, size: Size, depth: Float, radiusFraction: Float) {
        out.reset()
        if (size.width <= 0f || size.height <= 0f) return
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val outer = size.minDimension * radiusFraction
        val dip = depth * progress
        for (index in 0 until samples) {
            val radius = outer * (1f - dip * lobeTable[index])
            val x = centerX + radius * cosTable[index]
            val y = centerY + radius * sinTable[index]
            if (index == 0) out.moveTo(x, y) else out.lineTo(x, y)
        }
        out.close()
    }
}

/** How far a valley sits inside a lobe tip — the 0.82 inner radius the old outline used. */
private const val COOKIE_DEPTH = 0.18f

/**
 * The start button's cookie-9. 64 samples a lobe is the density at which the outline's
 * worst error is 1021 times smaller than the 18-point polygon it replaced — every point of which
 * still costs one multiply per frame, so this is the flat part of the curve.
 */
private val START_COOKIE = CookieTable(lobes = START_LOBES, samplesPerLobe = 64)

/** The card's corner rosette: 768 points, 1022 times the precision of its 24-point predecessor. */
private val CARD_COOKIE = CookieTable(lobes = 12, samplesPerLobe = 64)

/** Card title row: glyph, title, and an optional chip right after the title, as FlClash does. */
@Composable
private fun CardHeader(
    iconRes: Int,
    title: String,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
    inline: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = rememberVectorResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        CappedRow(
            modifier = Modifier.weight(1f),
            start = {
                Text(
                    text = title,
                    style = titleStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (inline != null) {
                    Spacer(Modifier.width(8.dp))
                    inline()
                }
            },
            end = trailing,
        )
    }
}

/**
 * FlClash's `DashboardCappedRow`: the end group is laid out first, capped at [share] of the row and
 * scaled down past that, so a chip can never be pushed off the card by a long title or a large
 * font — which is what happens on German and Russian at 200 % text size. The start group takes
 * what is left.
 */
@Composable
private fun CappedRow(
    start: @Composable RowScope.() -> Unit,
    end: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    share: Float = 0.5f,
    spacing: Dp = 8.dp,
) {
    if (end == null) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = start
        )
        return
    }
    BoxWithConstraints(modifier) {
        val cap = ((maxWidth - spacing) * share).coerceAtLeast(0.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing)
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = start
            )
            Box(Modifier.widthIn(max = cap).clipToBounds(), contentAlignment = Alignment.CenterEnd) { end() }
        }
    }
}

/**
 * FlClash's `DashboardFitText`: a figure is shrunk down to [minScale] before it is ellipsised, so a
 * full IPv6 address stays readable instead of losing its tail; past that floor it truncates.
 */
@Composable
private fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    minScale: Float = 0.75f,
) {
    val fontSize = style.fontSize
    val autoSize = remember(fontSize, minScale) {
        if (fontSize.isSp) TextAutoSize.StepBased(fontSize * minScale, fontSize) else null
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = MaterialTheme.colorScheme.onSurface),
        autoSize = autoSize,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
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

/**
 * Capsule label; [dot] adds FlClash's 6 dp status dot in front of the text, breathing while
 * [dotPulses] and steady otherwise — an idle state keeps its mark, it just stops moving.
 */
@Composable
private fun Chip(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    dot: Boolean = false,
    dotPulses: Boolean = true,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    fontWeight: FontWeight = FontWeight.Medium,
) {
    Row(
        modifier = Modifier
            .background(container, CHIP_SHAPE)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            if (dotPulses) BreathingDot(color = color) else SteadyDot(color = color)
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

/** The same 6 dp mark with no animation, for a state that is not moving. */
@Composable
private fun SteadyDot(color: Color) {
    Spacer(Modifier.size(6.dp).background(color, CircleShape))
}

/**
 * The status dot. Its alpha is read during drawing, so the breath repaints the dot without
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
    Canvas(Modifier.size(6.dp)) { drawCircle(color, alpha = pulse.value) }
}

/** Big number with a small unit, the way FlClash prints "355.9 MB". */
@Composable
private fun ValueWithUnit(value: String, unit: String?, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (slideInVertically(tween(180, easing = DashboardValueEasing)) { height -> height / 3 } +
                    fadeIn(tween(140, easing = DashboardValueEasing))) togetherWith
                    (slideOutVertically(tween(180, easing = DashboardValueEasing)) { height -> -height / 3 } +
                        fadeOut(tween(140, easing = DashboardValueEasing)))
            },
            label = "memoryValue"
        ) { animatedValue ->
            Text(
                text = animatedValue,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFeatureSettings = TABULAR_FIGURES
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
        if (!unit.isNullOrEmpty()) {
            Spacer(Modifier.width(3.dp))
            AnimatedContent(
                targetState = unit,
                transitionSpec = {
                    fadeIn(tween(180, easing = DashboardValueEasing)) togetherWith
                        fadeOut(tween(140, easing = DashboardValueEasing))
                },
                label = "memoryUnit"
            ) { animatedUnit ->
                Text(
                    text = animatedUnit,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/** Two-tone usage bar with an end dot, like the quota bar in FlClash's config card. */
@Composable
private fun UsageBar(primaryFraction: Float, secondaryFraction: Float, primaryColor: Color) {
    val firstTarget = primaryFraction.coerceIn(0f, 1f)
    val secondTarget = secondaryFraction.coerceIn(0f, 1f - firstTarget)
    val first by animateFloatAsState(
        targetValue = firstTarget,
        animationSpec = tween(durationMillis = 420, easing = DashboardValueEasing),
        label = "usagePrimary"
    )
    val second by animateFloatAsState(
        targetValue = secondTarget,
        animationSpec = tween(durationMillis = 420, easing = DashboardValueEasing),
        label = "usageSecondary"
    )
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

/** FlClash's morph timing, `_morphDuration`; the button and the card decoration share it. */
private const val START_MORPH_MS = 450

/** A gentle ease-out curve for changing dashboard values, adapted from bezier-easing. */
private val DashboardValueEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** The number of lobes on the start button. */
private const val START_LOBES = 9

/** FlClash's mobile start button: an 88 dp shape in an 88 dp slot, glyph at 34 % of it. */
private val START_BUTTON_SIZE = 88.dp
private val START_BUTTON_SLOT = 88.dp
private val START_GLYPH_SIZE = 30.dp

/**
 * The exit column's rows are given their heights rather than measured: IP 34, gap 4, the strip 26.
 * A skeleton and the figure that replaces it therefore occupy the same box.
 */
private val EXIT_IP_ROW_HEIGHT = 34.dp
private val EXIT_CHIP_ROW_HEIGHT = 26.dp
private val EXIT_COLUMN_HEIGHT = 64.dp

/** Width of the placeholder that stands in for an unknown organisation on the strip. */
private val EXIT_ORG_SKELETON_WIDTH = 52.dp

/** Punctuation, so it needs no per-locale resource; the badge's meaning comes from the IP line. */
private const val UNKNOWN_BADGE_TEXT = "--"

/** A circular play button that morphs into a softly scalloped pause button while running. */
@Composable
private fun StartToggle(
    isRunning: Boolean,
    starting: Boolean,
    pending: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "startPress"
    )
    val morph by animateFloatAsState(
        targetValue = if (isRunning) 1f else 0f,
        animationSpec = tween(START_MORPH_MS, easing = FastOutSlowInEasing),
        label = "connectionState"
    )
    val label = stringResource(if (isRunning || starting) R.string.acc_stop else R.string.acc_start)
    val outline = remember { Path() }
    // One blurred paint for the whole morph: constructing a BlurMaskFilter allocates a native
    // object, and the shape repaints on every frame of the 450 ms curve and on every tick after it.
    val density = LocalDensity.current
    val shadowShift = with(density) { 6.dp.toPx() }
    val shadowBlur = with(density) { 7.dp.toPx() }
    val shadowPaint = remember(shadowBlur) {
        FrameworkPaint().apply {
            isAntiAlias = true
            maskFilter = BlurMaskFilter(shadowBlur, BlurMaskFilter.Blur.NORMAL)
        }
    }
    Box(
        modifier = Modifier
            .size(START_BUTTON_SIZE)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
                alpha = if (enabled) 1f else 0.55f
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onToggle
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = morph
            val ring = size.minDimension / 2f + 5.dp.toPx()
            val accent = scheme.primary
            drawCircle(accent.copy(alpha = 0.08f + 0.09f * progress), radius = ring)
            drawCircle(
                color = accent.copy(alpha = 0.28f),
                radius = ring,
                style = Stroke(width = 1.dp.toPx())
            )
            if (progress > 0f) {
                drawArc(
                    color = accent,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(center.x - ring, center.y - ring),
                    size = Size(ring * 2f, ring * 2f),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(
                    color = accent.copy(alpha = 0.22f * progress),
                    radius = ring + 7.dp.toPx() * progress,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            START_COOKIE.into(
                out = outline,
                progress = progress,
                size = size,
                depth = 0.08f,
                radiusFraction = 0.5f
            )
            if (enabled) {
                // A CSS-style soft shadow needs a blur, which only the framework paint carries.
                shadowPaint.color = accent.copy(alpha = 0.12f + 0.18f * progress).toArgb()
                drawContext.canvas.nativeCanvas.apply {
                    save()
                    translate(0f, shadowShift)
                    drawPath(outline.asAndroidPath(), shadowPaint)
                    restore()
                }
            }
            scopeRotate(degrees = 360f / START_LOBES * progress, pivot = center) {
                drawPath(outline, color = lerp(scheme.primaryContainer, accent, progress))
            }
            if (!pending) {
                drawPlayPauseGlyph(progress, lerp(scheme.onPrimaryContainer, scheme.onPrimary, progress))
            }
        }
        if (pending) {
            CircularProgressIndicator(
                modifier = Modifier.size(START_GLYPH_SIZE),
                color = if (isRunning) scheme.onPrimary else scheme.onPrimaryContainer
            )
        }
    }
}

/**
 * The play triangle to the pause bars, drawn as three round strokes so the two states share a
 * geometry: the triangle's arms straighten and the base shrinks to a point, which is the same
 * movement Material's play/pause morph makes. FlClash interpolates MDI paths; strokes keep the
 * interpolation in one place and cost no extra drawable.
 */
private fun DrawScope.drawPlayPauseGlyph(progress: Float, color: Color) {
    val side = START_GLYPH_SIZE.toPx()
    translate(center.x - side / 2f, center.y - side / 2f) {
        val unit = side / GLYPH_UNITS
        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        val armOneStart = lerpOffset(at(7f, 4f), at(8.6f, 4f), progress)
        val armOneEnd = lerpOffset(at(19f, 12f), at(8.6f, 20f), progress)
        val armTwoStart = lerpOffset(at(19f, 12f), at(15.4f, 4f), progress)
        val armTwoEnd = lerpOffset(at(7f, 20f), at(15.4f, 20f), progress)
        val baseStart = lerpOffset(at(7f, 20f), at(12f, 12f), progress)
        val baseEnd = lerpOffset(at(7f, 4f), at(12f, 12f), progress)
        // The triangle's arms are a touch heavier than the pause bars; the weight follows the same
        // progress so the two states do not change visual mass as they cross.
        val stroke = (2.9f - 0.3f * progress) * unit
        drawLine(color, armOneStart, armOneEnd, stroke, StrokeCap.Round)
        drawLine(color, armTwoStart, armTwoEnd, stroke, StrokeCap.Round)
        if (progress < 0.98f) {
            drawLine(color, baseStart, baseEnd, stroke, StrokeCap.Round)
        }
    }
}

/** The glyph is laid out on the 24-unit grid Material icons use. */
private const val GLYPH_UNITS = 24f

/**
 * Status capsule: running, stopped, or probing delay. FlClash gives every chip a container of its
 * own — the ok tone while running, the block tone at rest — so the state reads as a capsule rather
 * than as plain text; the card's own surface is one step away from that tone, which is why an idle
 * chip on the card used to look like it had no wrap at all.
 */
@Composable
private fun StatusChip(isRunning: Boolean, testing: Boolean, delay: Long?, request: ConnectionRequest?) {
    val target = when {
        testing -> MaterialTheme.colorScheme.onSurfaceVariant
        isRunning && delay != null && delay >= 0 -> colorPing
        isRunning -> colorFabActive
        else -> colorFabActive
    }
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 260),
        label = "statusChipColor"
    )
    val container by animateColorAsState(
        targetValue = when {
            testing -> MaterialTheme.colorScheme.surfaceContainerHighest
            isRunning -> colorPing.copy(alpha = 0.18f)
            else -> colorFabActive.copy(alpha = 0.18f)
        },
        animationSpec = tween(durationMillis = 260),
        label = "statusChipContainer"
    )
    val text = when {
        request == ConnectionRequest.AwaitingPermission -> stringResource(R.string.vpn_waiting_permission)
        request == ConnectionRequest.Starting -> stringResource(R.string.vpn_connecting)
        request == ConnectionRequest.Stopping -> stringResource(R.string.vpn_stopping)
        isRunning -> stringResource(R.string.dashboard_status_running)
        else -> stringResource(R.string.dashboard_status_stopped)
    }
    Chip(
        text = text,
        color = color,
        dot = !testing,
        dotPulses = isRunning,
        container = container,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun DelayLabel(
    delay: Long?,
    testing: Boolean,
    sweepState: State<Float>? = null,
) {
    if (delay == null) {
        if (!testing) {
            SkeletonBox(
                modifier = Modifier
                    .width(44.dp)
                    .height(16.dp),
                sweepState = sweepState
            )
            return
        }
        Text(
            text = "…",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        return
    }
    val text = if (delay < 0) stringResource(R.string.dashboard_timeout) else "$delay ms"
    val color = when {
        delay < 0 -> colorPingRed
        delay < 600 -> colorPing
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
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

@Composable
private fun StatusCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    // While the tunnel is off the figures come from the DIRECT lookup instead, so the card always
    // answers "what am I on" rather than going blank.
    val exitCountry = if (view.isRunning) view.country else view.direct?.country
    val exitIp = if (view.isRunning) view.ipAddress else view.direct?.ipAddress
    val exitQuality = if (view.isRunning) view.ipQuality else view.direct?.quality
    val exitQualityChecked = if (view.isRunning) view.ipQualityChecked else view.direct?.qualityChecked == true
    // The direct geo endpoint can make an operator-based estimate, but the card reserves its
    // cleanliness number for the dedicated quality lookup, matching the running-tunnel path.
    val exitPurity = if (view.isRunning) view.ipPurity else view.direct?.purity?.takeIf { exitQualityChecked }
    val exitOrganization = if (view.isRunning) view.ipOrganization else view.direct?.organization
    // A finished lookup with no address is "unknown", not "loading": the card says so and keeps its
    // tap-to-retry, which is the only thing a user can act on when every endpoint failed.
    val exitUnknown = view.exitLookupFailed
    val request = view.connectionRequest
    val starting = request == ConnectionRequest.Starting
    val stopping = request == ConnectionRequest.Stopping
    val waiting = request == ConnectionRequest.AwaitingPermission
    val canCheckExit = callbacks.interactive && !view.testing && !starting && !stopping && !waiting
    // Keep room for the toggle shadow now that the background no longer sets the card height.
    // All status placeholders sample the same sweep State; SkeletonBox reads it during drawing.
    DashboardCardShell(glow = view.isRunning, flower = true, bottomPadding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                CardHeader(
                    iconRes = R.drawable.ic_activity_24dp,
                    title = stringResource(R.string.dashboard_state_title),
                    titleStyle = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    // The state, then what the exit is: 「运行中」「住宅 90」. The score sits behind its
                    // type instead of in a chip of its own, which is what keeps both on this line.
                    inline = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatusChip(view.isRunning, view.testing, view.delayMillis, request)
                            IpTagChip(quality = exitQuality, purity = exitPurity)
                            if (!exitIp.isNullOrBlank() && !exitQualityChecked) {
                                SkeletonBox(
                                    modifier = Modifier.size(width = 48.dp, height = 22.dp),
                                    shape = CHIP_SHAPE,
                                    sweepState = view.skeletonSweep,
                                )
                            }
                        }
                    }
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CountryBadge(
                        country = exitCountry,
                        checking = view.testing || (!exitQualityChecked && !exitIp.isNullOrBlank()),
                        unknown = exitUnknown,
                        enabled = canCheckExit,
                        onClick = callbacks.onTestCurrent,
                        sweepState = view.skeletonSweep,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(EXIT_COLUMN_HEIGHT)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(EXIT_IP_ROW_HEIGHT),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (exitIp.isNullOrBlank()) {
                                if (exitUnknown) {
                                    // The lookup already answered: there is no address to wait for.
                                    Text(
                                        text = stringResource(R.string.dashboard_ip_unknown),
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.4).sp,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    // Nothing known yet is a loading state, not a dash.
                                    SkeletonBox(
                                        modifier = Modifier
                                            .fillMaxWidth(0.6f)
                                            .height(28.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        sweepState = view.skeletonSweep,
                                    )
                                }
                            } else {
                                FitText(
                                    text = exitIp,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.4).sp,
                                        fontFeatureSettings = TABULAR_FIGURES
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        // One strip, not two: the delay (or the DIRECT capsule) and the exit's organisation
                        // share this row the way the reference keeps them on a single line.
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(EXIT_CHIP_ROW_HEIGHT),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (view.isRunning) {
                                DelayLabel(view.delayMillis, view.testing, view.skeletonSweep)
                            } else {
                                Chip(
                                    text = stringResource(R.string.dashboard_direct),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (exitOrganization.isNullOrBlank()) {
                                if (!exitUnknown && ((!view.isRunning && view.direct == null) ||
                                        (!exitIp.isNullOrBlank() && !exitQualityChecked))
                                ) {
                                    SkeletonBox(
                                        modifier = Modifier
                                            .width(EXIT_ORG_SKELETON_WIDTH)
                                            .height(11.dp),
                                        sweepState = view.skeletonSweep,
                                    )
                                }
                            } else {
                                Text(
                                    text = exitOrganization,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    MetricCell(
                        label = stringResource(R.string.dashboard_uptime),
                        value = if (view.isRunning) formatUptime(view.tick.uptimeMillis) else "—",
                        modifier = Modifier.weight(1f),
                        sweepState = view.skeletonSweep,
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
                        enabled = callbacks.interactive && !view.needsImport,
                        onClick = callbacks.onOpenGroupSheet,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.width(START_BUTTON_SLOT),
                contentAlignment = Alignment.Center
            ) {
                StartToggle(
                    isRunning = view.isRunning,
                    starting = starting,
                    pending = waiting || starting || stopping || view.importing,
                    onToggle = { callbacks.onToggle(!starting && !view.isRunning) },
                    enabled = callbacks.interactive && !waiting && !stopping && !view.needsImport
                )
            }
        }
        if (view.showInlineSpeed && !view.needsImport) {
            InlineSpeed(view.isRunning, view.tick.upBps, view.tick.downBps)
        }
        if (view.needsImport) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val canImport = callbacks.interactive && !view.importing
                TextButton(onClick = callbacks.onPaste, enabled = canImport, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.menu_item_import_config_clipboard))
                }
                TextButton(onClick = callbacks.onScan, enabled = canImport, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.menu_item_import_config_qrcode))
                }
            }
        } else if (request is ConnectionRequest.Failed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(request.reason, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { callbacks.onToggle(!view.isRunning) }, enabled = callbacks.interactive) {
                    Text(stringResource(R.string.update_retry))
                }
            }
        }
        if (exitUnknown && !view.needsImport && request !is ConnectionRequest.Failed) {
            TextButton(onClick = callbacks.onTestCurrent, enabled = canCheckExit) {
                Text(stringResource(R.string.exit_lookup_retry))
            }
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
    sweepState: State<Float>? = null,
    /** The lookup finished without a region: draw the empty badge instead of a loading one. */
    unknown: Boolean = false,
) {
    val code = remember(country) { countryCodeOf(country) }
    if (code == null && !unknown) {
        SkeletonBox(
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(16.dp),
            sweepState = sweepState,
        )
        return
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 1.25f else 1f,
        animationSpec = spring(dampingRatio = 0.593f, stiffness = 311f),
        label = "countryBadgePress"
    )
    val accessibilityLabel = if (code != null) {
        stringResource(
            R.string.dashboard_test_current_exit_accessibility,
            Locale("", code).getDisplayCountry()
        )
    } else {
        stringResource(R.string.dashboard_ip_unknown)
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = accessibilityLabel
            },
        contentAlignment = Alignment.Center
    ) {
        if (code != null) {
            FlagIcon(
                code = code,
                modifier = Modifier
                    .size(48.dp)
                    .shadow(elevation = 3.dp, shape = CircleShape, clip = false)
            )
        } else {
            // Unknown region: a neutral disc keeps the retry target where the flag sits.
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = UNKNOWN_BADGE_TEXT,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (checking && code != null) {
            // FlClash's activity ring clears the 48 dp flag (20/24 of the ring's box).
            CircularProgressIndicator(
                modifier = Modifier.size(60.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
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

/**
 * The exit as one capsule: its type and its cleanliness score, "住宅 90". FlClash keeps the two as
 * separate chips, but the score carries its own meaning to anyone who reads it, and a word in front
 * of it costs the row the width the delay label needs. The tone follows the score, so the capsule
 * still says "clean / usable / risky" at a glance: green above [PURITY_GOOD], amber down to
 * [PURITY_FAIR], red below it.
 */
@Composable
private fun IpTagChip(quality: IpQuality?, purity: Int?) {
    if (quality == null && purity == null) return
    val color = when {
        purity == null -> MaterialTheme.colorScheme.onSurfaceVariant
        purity >= PURITY_GOOD -> colorPing
        purity >= PURITY_FAIR -> MaterialTheme.colorScheme.tertiary
        else -> colorPingRed
    }
    val typeLabel = quality?.let {
        stringResource(
            when (it) {
                IpQuality.Residential -> R.string.dashboard_ip_residential
                IpQuality.Datacenter -> R.string.dashboard_ip_datacenter
                IpQuality.Mobile -> R.string.dashboard_ip_mobile
                IpQuality.Proxy -> R.string.dashboard_ip_proxy
                else -> R.string.dashboard_ip_unknown
            }
        )
    }
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), CHIP_SHAPE)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SteadyDot(color)
        Spacer(Modifier.width(5.dp))
        if (typeLabel != null) {
            Text(
                text = typeLabel,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = color,
                maxLines = 1
            )
        }
        if (purity != null) {
            if (typeLabel != null) Spacer(Modifier.width(4.dp))
            Text(
                text = purity.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = TABULAR_FIGURES
                ),
                color = color,
                maxLines = 1
            )
        }
    }
}

/** Score at or above which an exit reads as clean, and the floor for a "usable" one. */
private const val PURITY_GOOD = 85
private const val PURITY_FAIR = 60

/** Small label-over-value pair; FlClash puts run time and the exit details side by side. A null
 * [value] is still loading, so it draws the page's skeleton instead of a dash. */
@Composable
private fun MetricCell(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    sweepState: State<Float>? = null,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        if (value == null) {
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(16.dp),
                sweepState = sweepState,
            )
        } else {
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
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button }
            .padding(vertical = 4.dp)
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
                painter = rememberVectorResource(R.drawable.ic_expand_more_24dp),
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
private fun InlineSpeed(connected: Boolean, upBps: Long, downBps: Long) {
    val reveal = animateFloatAsState(
        targetValue = if (connected) 1f else 0f,
        animationSpec = tween(if (connected) 320 else 180, easing = DashboardValueEasing),
        label = "inlineSpeed"
    )
    val visible by remember { derivedStateOf { reveal.value > 0f } }
    if (!visible) return

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithContent { clipRect { this@drawWithContent.drawContent() } }
            .layout { measurable, constraints ->
                val row = measurable.measure(constraints)
                layout(row.width, (row.height * reveal.value).roundToInt()) {
                    row.placeRelative(0, 0)
                }
            }
            .padding(top = 8.dp)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.82f), BLOCK_SHAPE)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        InlineRate(upBps, upload = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.size(1.dp, 20.dp).background(MaterialTheme.colorScheme.outlineVariant))
        InlineRate(downBps, upload = false, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun InlineRate(rate: Long, upload: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val accent = if (upload) colors.tertiary else colors.primary
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        val label = stringResource(if (upload) R.string.dashboard_upload else R.string.dashboard_download)
        Canvas(Modifier.size(26.dp).semantics { contentDescription = label }) {
            drawCircle(accent.copy(alpha = 0.14f))
            val dy = if (upload) -6.dp.toPx() else 6.dp.toPx()
            val tip = Offset(center.x, center.y + dy)
            val wingY = center.y + dy * 0.25f
            val stroke = 1.6.dp.toPx()
            drawLine(accent, Offset(center.x, center.y - dy), tip, stroke, StrokeCap.Round)
            drawLine(accent, Offset(center.x - 4.5.dp.toPx(), wingY), tip, stroke, StrokeCap.Round)
            drawLine(accent, Offset(center.x + 4.5.dp.toPx(), wingY), tip, stroke, StrokeCap.Round)
        }
        Spacer(Modifier.width(6.dp))
        RollingRate(rate, modifier = Modifier.weight(1f)) { reading, position ->
            FitText(
                text = reading.text,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = TABULAR_FIGURES
                ),
                modifier = position.fillMaxWidth()
            )
        }
    }
}

internal data class RateReading(val bytesPerSecond: Long) {
    val value = formatRateValue(bytesPerSecond)
    val unit = formatRateUnit(bytesPerSecond)
    val text = "$value $unit"
}

@Composable
private fun RollingRate(
    rate: Long,
    modifier: Modifier = Modifier,
    content: @Composable (RateReading, Modifier) -> Unit,
) {
    val reading = remember(rate) { RateReading(rate) }
    var current by remember { mutableStateOf(reading) }
    var previous by remember { mutableStateOf<RateReading?>(null) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(reading.text) {
        if (current.text == reading.text) return@LaunchedEffect
        progress.snapTo(0f)
        previous = current
        current = reading
        progress.animateTo(1f, tween(320, easing = DashboardValueEasing))
        previous = null
    }
    val outgoing = previous
    val direction = if (outgoing == null || current.bytesPerSecond > outgoing.bytesPerSecond) 1f else -1f
    Box(
        modifier = modifier
            .drawWithContent { clipRect { this@drawWithContent.drawContent() } }
            .clearAndSetSemantics { contentDescription = reading.text },
        contentAlignment = Alignment.CenterStart
    ) {
        if (outgoing != null) {
            content(outgoing, Modifier.drawWithContent {
                translate(top = -size.height * direction * progress.value) { this@drawWithContent.drawContent() }
            })
        }
        content(current, Modifier.drawWithContent {
            translate(top = size.height * direction * (1f - progress.value)) { this@drawWithContent.drawContent() }
        })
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
                RollingRate(rate) { reading, position ->
                    Row(modifier = position, verticalAlignment = Alignment.Bottom) {
                        FitText(
                            text = reading.value,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontFeatureSettings = TABULAR_FIGURES
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            minScale = 0.5f
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = reading.unit,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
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
        val intranetIp = view.tick.intranetIp?.takeIf { it.isNotBlank() }
        if (intranetIp == null) {
            SkeletonBox(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(28.dp),
                shape = RoundedCornerShape(8.dp),
                sweepState = view.skeletonSweep
            )
        } else {
            Text(
                text = intranetIp,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFeatureSettings = TABULAR_FIGURES
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
private val TOPOLOGY_NODE_HEIGHT = 68.dp
private val TOPOLOGY_NODE_GAP = 8.dp
private val TOPOLOGY_NODE_SHAPE = RoundedCornerShape(14.dp)
private const val TOPOLOGY_DWELL_MS = 1_200L

/** Shared drag state for a right-column policy group and the explicit default-proxy drop target. */
internal class TopologyGroupDragState {
    var groupId by mutableStateOf<String?>(null)
    var position by mutableStateOf(Offset.Zero)
    var sourceBounds by mutableStateOf(Rect.Zero)
    var dropBounds by mutableStateOf(Rect.Zero)

    fun begin(id: String, bounds: Rect) {
        groupId = id
        sourceBounds = bounds
        position = bounds.center
    }

    fun clear() {
        groupId = null
        position = Offset.Zero
        sourceBounds = Rect.Zero
    }
}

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
 * The default branch reuses the dashboard traffic sample without starting another monitor.
 */
@Composable
private fun TopologyCard(view: DashboardViewState, callbacks: DashboardCallbacks) {
    val nodes = view.topology
    val interactive = callbacks.interactive
    val groupDrag = remember { TopologyGroupDragState() }
    var dropHover by remember { mutableStateOf(false) }
    LaunchedEffect(groupDrag.groupId, groupDrag.position, groupDrag.dropBounds) {
        val id = groupDrag.groupId
        dropHover = id != null && groupDrag.dropBounds.contains(groupDrag.position)
    }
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
        DefaultProxyTopology(view, callbacks, groupDrag, dropHover)
        if (nodes.any { it.enabled } && !view.policyReady) {
            Text(stringResource(R.string.policy_inactive), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(10.dp))
        val sketched = nodes
        if (nodes.isEmpty()) {
            Text(
                text = stringResource(R.string.dashboard_topology_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            TopologyGraph(
                nodes = sketched,
                appIcons = view.topologyIcons,
                targetStatus = view.topologyTargets,
                trafficByTag = view.trafficByTag,
                trafficByTagTotal = view.trafficByTagTotal,
                activePolicyApps = view.activePolicyApps,
                running = view.isRunning && view.policyReady,
                interactive = interactive,
                onOpenPolicy = callbacks.onTopologyOpenPolicy,
                onSetOutbound = callbacks.onTopologySetOutbound,
                onToggleEnabled = callbacks.onTopologyToggleEnabled,
                onMove = callbacks.onTopologyMove,
                policyGroups = view.groups,
                onOpenGroup = callbacks.onTopologyOpenGroup,
                onSetDefaultGroup = callbacks.onTopologySetDefaultGroup,
                onSwitchProxy = callbacks.onOpenGroupSheet,
                groupDrag = groupDrag,
            )
        }
    }
}

/** One left-column item: a single policy, or several policies merged into one box. */
private data class TopologyLeftItem(
    val key: String,
    val members: List<AppPolicyRouteNode>
)

private fun buildTopologyLeftItems(
    nodes: List<AppPolicyRouteNode>,
    groups: List<List<String>>,
): List<TopologyLeftItem> {
    val byId = nodes.associateBy { it.policyId }
    val grouped = mutableSetOf<String>()
    val items = mutableListOf<TopologyLeftItem>()
    nodes.forEach { node ->
        if (node.policyId in grouped) return@forEach
        val group = groups.firstOrNull { node.policyId in it }
        val members = if (group == null) {
            listOf(node)
        } else {
            val resolved = group.mapNotNull { byId[it] }
            if (resolved.size >= 2) {
                resolved.forEach { grouped.add(it.policyId) }
                resolved
            } else {
                listOf(node)
            }
        }
        if (members.size == 1) grouped.add(node.policyId)
        items.add(
            TopologyLeftItem(
                key = members.joinToString("+") { it.policyId },
                members = members
            )
        )
    }
    return items
}

@Composable
internal fun TopologyGraph(
    nodes: List<AppPolicyRouteNode>,
    appIcons: Map<String, ImageBitmap>,
    targetStatus: Map<String, RouteTargetStatus>,
    /** Live bytes per second per outbound tag: each edge travels at the rate it is carrying. */
    trafficByTag: Map<String, Long>,
    /** Cumulative bytes per outbound tag since connect, for the per-policy "used" figures. */
    trafficByTagTotal: Map<String, Long>,
    /** Package names with actual proxy payload in this sample, grouped by matched policy. */
    activePolicyApps: Map<String, Set<String>>,
    /** False while the tunnel is down: no packets then, because nothing is being carried. */
    running: Boolean,
    interactive: Boolean,
    onOpenPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onMove: (fromPolicyId: String, toPolicyId: String) -> Unit,
    policyGroups: List<DashboardGroupEntry> = emptyList(),
    onOpenGroup: (String) -> Unit = {},
    onSetDefaultGroup: (String) -> Unit = {},
    onSwitchProxy: (() -> Unit)?,
    groupDrag: TopologyGroupDragState? = null,
) {
    val scheme = MaterialTheme.colorScheme
    // Live rate per node, from the same per-tag counters the edges read. A tag with no per-policy
    // copy is reported on every node pointing at it, so each node shows only its own share.
    val sharedBy = remember(nodes) { nodes.groupingBy { it.tag }.eachCount() }
    val nodeBps = remember(nodes, trafficByTag, running) {
        nodes.associate { node ->
            node.policyId to if (running) {
                topologyEdgeBps(node, trafficByTag, sharedBy[node.tag] ?: 1)
            } else {
                0L
            }
        }
    }
    // Same clone-tag lookup, over the cumulative counters: this is the policy's own "used" total.
    val nodeTotal = remember(nodes, trafficByTagTotal, running) {
        nodes.associate { node ->
            node.policyId to if (running) {
                topologyEdgeTotal(node, trafficByTagTotal)
            } else {
                0L
            }
        }
    }
    // Right column lists only outbounds some policy currently points at; tags seen earlier stay
    // after the last policy pointing at them is moved away, so a merge never loses an outbound.
    // proxy / direct / blocked are not forced onto the graph: they are chosen in the policy dialog.
    val tags = remember {
        mutableStateListOf<String>().apply {
            addAll(nodes.map { it.tag }.distinct())
        }
    }
    LaunchedEffect(nodes) {
        nodes.forEach { node -> if (node.tag !in tags) tags.add(node.tag) }
    }
    var groups by remember { mutableStateOf(TopologyGroupStore.load()) }
    val displayItems = remember(nodes, groups) { buildTopologyLeftItems(nodes, groups) }
    var expandedPolicyId by remember { mutableStateOf<String?>(null) }
    // The outbound one tap is holding open: its edges stay bright while the rest fade back.
    var highlightedTag by remember(nodes) { mutableStateOf<String?>(null) }
    // Drag state: which left item is held, how far it moved, and what it hovers.
    var draggingKey by remember(nodes) { mutableStateOf<String?>(null) }
    var dragDelta by remember(nodes) { mutableStateOf(Offset.Zero) }
    var dragHoverTag by remember(nodes) { mutableStateOf<String?>(null) }
    var dragHoverItemKey by remember(nodes) { mutableStateOf<String?>(null) }
    var dragHoverProgress by remember(nodes) { mutableStateOf(0f) }
    var dragDwellDone by remember(nodes) { mutableStateOf(false) }
    val setOutbound by rememberUpdatedState(onSetOutbound)
    val openGroup by rememberUpdatedState(onOpenGroup)
    val setDefaultGroup by rememberUpdatedState(onSetDefaultGroup)
    val fallbackDrag = remember { TopologyGroupDragState() }
    val dragState = groupDrag ?: fallbackDrag
    val groupBounds = remember { mutableStateMapOf<String, Rect>() }
    var graphOrigin by remember { mutableStateOf(Offset.Zero) }

    fun updateGroups(next: List<List<String>>) {
        groups = next
        TopologyGroupStore.save(next)
    }

    // Holding a dragged policy over an outbound switches its link after the progress fills.
    LaunchedEffect(draggingKey, dragHoverTag) {
        val dragged = displayItems.firstOrNull { it.key == draggingKey } ?: return@LaunchedEffect
        val target = dragHoverTag
        if (target == null) {
            dragHoverProgress = 0f
            return@LaunchedEffect
        }
        val pending = dragged.members.filter { it.tag != target }
        if (pending.isEmpty() || dragDwellDone) {
            dragHoverProgress = 0f
            return@LaunchedEffect
        }
        dragHoverProgress = 0f
        val steps = 30
        repeat(steps) { step ->
            delay(TOPOLOGY_DWELL_MS / steps)
            dragHoverProgress = (step + 1) / steps.toFloat()
        }
        dragDwellDone = true
        pending.forEach { setOutbound(it.policyId, target) }
    }

    // A merged group is one route: members left over from older builds are aligned to the box's
    // first member so the single drawn edge and the stored policies agree.
    LaunchedEffect(displayItems) {
        displayItems
            .filter { it.members.size > 1 }
            .forEach { item ->
                val routeTag = item.members.first().tag
                item.members
                    .filter { it.tag != routeTag }
                    .forEach { setOutbound(it.policyId, routeTag) }
            }
    }

    // The same travelling packet the policy page draws, from the same clock: one packet per edge at
    // the rate that edge is really carrying, parked the moment the tunnel stops.
    val flow = rememberTopologyFlow(
        nodes = nodes,
        trafficByTag = trafficByTag,
        running = running
    )
    val nodeIndexById = remember(nodes) {
        nodes.mapIndexed { index, node -> node.policyId to index }.toMap()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp)
            .onGloballyPositioned { graphOrigin = it.boundsInRoot().topLeft }
    ) {
        val density = LocalDensity.current
        val connector = 26.dp
        // Read once: inside the Box the BoxScope's own width shadows the constraint scope's.
        val graphWidth = maxWidth
        val rightWidth = (graphWidth * 0.32f).coerceIn(70.dp, 112.dp)
        val leftWidth = (graphWidth - rightWidth - connector).coerceAtLeast(96.dp)
        val gapPx = with(density) { TOPOLOGY_NODE_GAP.roundToPx() }
        val minNodeHeightPx = with(density) { TOPOLOGY_NODE_HEIGHT.roundToPx() }
        // Boxes measure themselves: long titles or extra app icons make a node taller, and the
        // connectors follow the measured centres instead of a fixed row pitch.
        val leftHeights = remember(displayItems) { mutableStateMapOf<String, Int>() }
        val rightHeights = remember(tags) { mutableStateMapOf<String, Int>() }
        fun leftHeight(index: Int): Int = leftHeights[displayItems[index].key] ?: minNodeHeightPx
        fun leftTop(index: Int): Int {
            var y = 0
            for (i in 0 until index) y += leftHeight(i) + gapPx
            return y
        }
        fun rightHeight(index: Int): Int = rightHeights[tags[index]] ?: minNodeHeightPx
        fun rightTop(index: Int): Int {
            var y = 0
            for (i in 0 until index) y += rightHeight(i) + gapPx
            return y
        }
        val leftTotal = if (displayItems.isEmpty()) 0 else
            (0 until displayItems.size).sumOf { leftHeight(it) } +
                gapPx * (displayItems.size - 1)
        val rightTotal = if (tags.isEmpty()) 0 else
            (0 until tags.size).sumOf { rightHeight(it) } + gapPx * (tags.size - 1)
        val graphHeightPx = maxOf(leftTotal, rightTotal)
        val leftTopOffset = (graphHeightPx - leftTotal) / 2
        val rightTopOffset = (graphHeightPx - rightTotal) / 2
        val graphHeight = with(density) { graphHeightPx.toDp() }
        val graphWidthPx = with(density) { graphWidth.toPx() }
        val leftWidthPx = with(density) { leftWidth.toPx() }
        val rightWidthPx = with(density) { rightWidth.toPx() }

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
                displayItems.forEachIndexed { index, item ->
                    val startY = leftTopOffset + leftTop(index) + leftHeight(index) / 2f
                    val node = item.members.first()
                    val targetIndex = tags.indexOf(node.tag)
                    if (targetIndex < 0) return@forEachIndexed
                    val pinned = highlightedTag == node.tag
                    val dimmed = highlightedTag != null && !pinned
                    val endY = rightTopOffset + rightTop(targetIndex) +
                        rightHeight(targetIndex) / 2f
                    path.reset()
                    path.moveTo(startX, startY)
                    path.cubicTo(startX + control, startY, endX - control, endY, endX, endY)
                    drawPath(
                        path = path,
                        color = topologyColor(node.tag, scheme).copy(
                            alpha = when {
                                dimmed -> 0.12f
                                item.members.any { it.enabled } -> 0.65f
                                else -> 0.25f
                            }
                        ),
                        style = Stroke(
                            width = (if (pinned) 2.dp else 1.3.dp).toPx(),
                            cap = StrokeCap.Round
                        )
                    )
                    // A packet running along the edge, toward the outbound only, so the direction
                    // of the route reads without a legend. Its position comes from this edge's own
                    // phase, which the clock advances at the rate this outbound is carrying, and
                    // it only exists while the tunnel does.
                    if (flow.alpha > 0.01f) {
                        val travel = flow.phases.getOrElse(nodeIndexById[node.policyId] ?: 0) { 0f }
                        drawCircle(
                            color = topologyColor(node.tag, scheme).copy(
                                alpha = (if (dimmed) 0.2f else 0.95f) * flow.alpha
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
            displayItems.forEachIndexed { index, item ->
                val dragging = item.key == draggingKey
                Box(
                    modifier = Modifier
                        .zIndex(if (dragging) 1f else 0f)
                        .offset(
                            x = 0.dp,
                            y = with(density) { (leftTopOffset + leftTop(index)).toDp() }
                        )
                        .width(leftWidth)
                        .heightIn(min = TOPOLOGY_NODE_HEIGHT)
                        .onSizeChanged { leftHeights[item.key] = it.height }
                        .graphicsLayer {
                            if (dragging) {
                                translationX = dragDelta.x
                                translationY = dragDelta.y
                                scaleX = 1.04f
                                scaleY = 1.04f
                                shadowElevation = 12.dp.toPx()
                                shape = TOPOLOGY_NODE_SHAPE
                                clip = false
                            }
                        }
                ) {
                    TopologyPolicyBox(
                        node = item.members.first(),
                        appIcons = appIcons,
                        activePolicyApps = activePolicyApps,
                        running = running,
                        rateBps = item.members.sumOf { nodeBps[it.policyId] ?: 0L },
                        totalBytes = item.members.sumOf { nodeTotal[it.policyId] ?: 0L },
                        groupCount = item.members.size,
                        groupMembers = item.members,
                        highlight = dragHoverItemKey == item.key && draggingKey != item.key,
                        onClick = if (interactive) {
                            { expandedPolicyId = item.members.first().policyId }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = TOPOLOGY_NODE_HEIGHT)
                            .pointerInput(
                                item.key,
                                displayItems,
                                tags,
                                interactive,
                                graphWidthPx,
                                leftWidthPx,
                                rightWidthPx
                            ) {
                                if (!interactive) return@pointerInput
                                fun lHeight(i: Int): Int =
                                    leftHeights[displayItems[i].key] ?: minNodeHeightPx
                                fun lTop(i: Int): Int {
                                    var y = 0
                                    for (k in 0 until i) y += lHeight(k) + gapPx
                                    return y
                                }
                                fun rHeight(i: Int): Int = rightHeights[tags[i]] ?: minNodeHeightPx
                                fun rTop(i: Int): Int {
                                    var y = 0
                                    for (k in 0 until i) y += rHeight(k) + gapPx
                                    return y
                                }
                                val totalLeft = if (displayItems.isEmpty()) 0 else
                                    (0 until displayItems.size).sumOf { lHeight(it) } +
                                        gapPx * (displayItems.size - 1)
                                val totalRight = if (tags.isEmpty()) 0 else
                                    (0 until tags.size).sumOf { rHeight(it) } +
                                        gapPx * (tags.size - 1)
                                val height = maxOf(totalLeft, totalRight)
                                val lOffset = (height - totalLeft) / 2
                                val rOffset = (height - totalRight) / 2
                                fun resetDrag() {
                                    draggingKey = null
                                    dragDelta = Offset.Zero
                                    dragHoverTag = null
                                    dragHoverItemKey = null
                                    dragHoverProgress = 0f
                                    dragDwellDone = false
                                }
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggingKey = item.key
                                        dragDelta = Offset.Zero
                                        dragHoverTag = null
                                        dragHoverItemKey = null
                                        dragHoverProgress = 0f
                                        dragDwellDone = false
                                    },
                                    onDragCancel = { resetDrag() },
                                    onDragEnd = {
                                        if (!dragDwellDone) {
                                            val target = dragHoverTag
                                            val leftTarget = dragHoverItemKey
                                            if (target != null) {
                                                item.members
                                                    .filter { it.tag != target }
                                                    .forEach { setOutbound(it.policyId, target) }
                                            } else if (leftTarget != null && leftTarget != item.key) {
                                                displayItems.firstOrNull { it.key == leftTarget }
                                                    ?.let { into ->
                                                        updateGroups(
                                                            mergeTopologyGroups(
                                                                groups = groups,
                                                                from = item.members.map { it.policyId },
                                                                into = into.members.map { it.policyId }
                                                            )
                                                        )
                                                        // Merging means sharing one route: every
                                                        // merged policy adopts the target box's
                                                        // outbound, so the box has one edge only.
                                                        val routeTag = into.members.first().tag
                                                        (item.members + into.members)
                                                            .distinctBy { it.policyId }
                                                            .filter { it.tag != routeTag }
                                                            .forEach { setOutbound(it.policyId, routeTag) }
                                                    }
                                            }
                                        }
                                        resetDrag()
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragDelta += amount
                                        val pointerX = change.position.x + dragDelta.x
                                        val pointerY =
                                            lOffset + lTop(index) + dragDelta.y + change.position.y
                                        if (pointerX >= graphWidthPx - rightWidthPx) {
                                            val hoverTag = tags.indices.firstOrNull { i ->
                                                val top = rOffset + rTop(i)
                                                val h = rHeight(i)
                                                pointerY >= top && pointerY <= top + h
                                            }?.let { tags[it] }
                                            if (hoverTag != dragHoverTag) dragHoverTag = hoverTag
                                            if (dragHoverItemKey != null) dragHoverItemKey = null
                                        } else if (pointerX <= leftWidthPx) {
                                            val hoverItem = displayItems.indices.firstOrNull { i ->
                                                if (i == index) return@firstOrNull false
                                                val top = lOffset + lTop(i)
                                                val h = lHeight(i)
                                                pointerY >= top && pointerY <= top + h
                                            }?.let { displayItems[it].key }
                                            if (hoverItem != dragHoverItemKey) dragHoverItemKey = hoverItem
                                            if (dragHoverTag != null) dragHoverTag = null
                                        } else {
                                            if (dragHoverTag != null) dragHoverTag = null
                                            if (dragHoverItemKey != null) dragHoverItemKey = null
                                        }
                                    }
                                )
                            }
                    )
                }
            }
            tags.forEachIndexed { index, tag ->
                val policyGroup = topologyPolicyGroup(tag, policyGroups)
                val groupId = policyGroup?.id
                TopologyTargetBox(
                    tag = tag,
                    color = topologyColor(tag, scheme),
                    selected = highlightedTag == tag,
                    dragHover = dragHoverTag == tag,
                    dwellProgress = if (dragHoverTag == tag) dragHoverProgress else 0f,
                    status = targetStatus[tag],
                    onClick = if (interactive) {
                        when {
                            policyGroup != null -> {
                                { openGroup(policyGroup.id) }
                            }
                            tag == AppConfig.TAG_PROXY && onSwitchProxy != null -> onSwitchProxy
                            else -> { { highlightedTag = if (highlightedTag == tag) null else tag } }
                        }
                    } else {
                        null
                    },
                    onSwitchProxy = if (interactive && policyGroup == null && tag == AppConfig.TAG_PROXY) {
                        onSwitchProxy
                    } else {
                        null
                    },
                    modifier = Modifier
                        .offset(
                            x = graphWidth - rightWidth,
                            y = with(density) { (rightTopOffset + rightTop(index)).toDp() }
                        )
                        .width(rightWidth)
                        .heightIn(min = TOPOLOGY_NODE_HEIGHT)
                        .onSizeChanged { rightHeights[tag] = it.height },
                    dragModifier = if (interactive && groupId != null) {
                        Modifier
                            .onGloballyPositioned { coords ->
                                groupBounds[groupId] = coords.boundsInRoot()
                            }
                            .pointerInput(groupId, interactive) {
                                if (!interactive) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        val bounds = groupBounds[groupId] ?: Rect.Zero
                                        dragState.begin(groupId, bounds)
                                        dragState.position = bounds.topLeft + offset
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragState.position += amount
                                    },
                                    onDragEnd = {
                                        val target = dragState.groupId
                                        val hit = target != null &&
                                            dragState.dropBounds.contains(dragState.position)
                                        dragState.clear()
                                        if (hit && target != null) setDefaultGroup(target)
                                    },
                                    onDragCancel = { dragState.clear() }
                                )
                            }
                    } else {
                        Modifier
                    }
                )
            }
            val draggedGroup = dragState.groupId?.let { id ->
                policyGroups.firstOrNull { it.id == id }
            }
            if (draggedGroup != null) {
                val delta = dragState.position - dragState.sourceBounds.center
                val origin = dragState.sourceBounds.topLeft - graphOrigin + delta
                Box(
                    modifier = Modifier
                        .zIndex(2f)
                        .offset { androidx.compose.ui.unit.IntOffset(origin.x.roundToInt(), origin.y.roundToInt()) }
                        .width(rightWidth)
                        .clip(TOPOLOGY_NODE_SHAPE)
                        .background(scheme.primary.copy(alpha = 0.18f))
                        .border(1.2.dp, scheme.primary, TOPOLOGY_NODE_SHAPE)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = draggedGroup.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    val expandedItem = expandedPolicyId?.let { id ->
        displayItems.firstOrNull { item -> item.members.any { it.policyId == id } }
    }
    if (expandedItem != null) {
        TopologyPolicyDialog(
            item = expandedItem,
            tags = (TOPOLOGY_QUICK_TARGETS + tags).distinct(),
            appIcons = appIcons,
            activePolicyApps = activePolicyApps,
            running = running,
            rateByPolicy = nodeBps,
            totalByPolicy = nodeTotal,
            onDismiss = { expandedPolicyId = null },
            onOpenPolicy = onOpenPolicy,
            onSetOutbound = onSetOutbound,
            onToggleEnabled = onToggleEnabled,
            onTakeOut = { policyId ->
                updateGroups(removeFromTopologyGroups(groups, policyId))
            }
        )
    }
}

@Composable
private fun TopologyCompactAction(
    text: String,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) scheme.primary.copy(alpha = 0.18f) else scheme.surface)
            .border(
                width = 0.6.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun TopologyPolicyDialog(
    item: TopologyLeftItem,
    tags: List<String>,
    appIcons: Map<String, ImageBitmap>,
    activePolicyApps: Map<String, Set<String>>,
    running: Boolean,
    rateByPolicy: Map<String, Long>,
    totalByPolicy: Map<String, Long>,
    onDismiss: () -> Unit,
    onOpenPolicy: (String) -> Unit,
    onSetOutbound: (String, String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onTakeOut: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var selectedId by remember(item.key) { mutableStateOf(item.members.first().policyId) }
    val selected = item.members.firstOrNull { it.policyId == selectedId } ?: item.members.first()
    val fallbackTitle = stringResource(R.string.dashboard_no_profile)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = scheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = selected.title.ifBlank { fallbackTitle },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TopologyCompactAction(
                        text = stringResource(R.string.action_close),
                        onClick = onDismiss
                    )
                }
                if (item.members.size > 1) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item.members.forEach { member ->
                            TopologyCompactAction(
                                text = member.title.ifBlank { fallbackTitle },
                                selected = member.policyId == selected.policyId,
                                onClick = { selectedId = member.policyId }
                            )
                        }
                    }
                }
                // Compact actions across the top of the enlarged view.
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TopologyCompactAction(
                        text = stringResource(R.string.app_policy_edit_title),
                        onClick = {
                            onDismiss()
                            onOpenPolicy(selected.policyId)
                        }
                    )
                    TopologyCompactAction(
                        text = stringResource(
                            if (selected.enabled) {
                                R.string.app_policy_route_map_disable
                            } else {
                                R.string.app_policy_route_map_enable
                            }
                        ),
                        onClick = { onToggleEnabled(selected.policyId, !selected.enabled) }
                    )
                    Text(
                        text = stringResource(R.string.dashboard_topology_outbound),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    tags.forEach { tag ->
                        TopologyCompactAction(
                            text = tag,
                            selected = tag == selected.tag,
                            onClick = {
                                // A merged group shares one route, so changing the outbound applies
                                // to every member instead of splitting the group again.
                                if (item.members.size > 1) {
                                    item.members
                                        .filter { it.tag != tag }
                                        .forEach { onSetOutbound(it.policyId, tag) }
                                } else if (tag != selected.tag) {
                                    onSetOutbound(selected.policyId, tag)
                                }
                            }
                        )
                    }
                }
                TopologyPolicyBox(
                    node = selected,
                    appIcons = appIcons,
                    activePolicyApps = activePolicyApps,
                    running = running,
                    rateBps = rateByPolicy[selected.policyId] ?: 0L,
                    totalBytes = totalByPolicy[selected.policyId] ?: 0L,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                )
                if (item.members.size > 1) {
                    item.members.forEach { member ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = member.title.ifBlank { fallbackTitle },
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            TopologyCompactAction(
                                text = stringResource(R.string.dashboard_topology_take_out),
                                onClick = { onTakeOut(member.policyId) }
                            )
                        }
                    }
                }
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
    activePolicyApps: Map<String, Set<String>>,
    running: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    /** Bytes per second this policy's own outbound is carrying right now. */
    rateBps: Long = 0L,
    /** Bytes this policy's own outbound has carried since the tunnel came up. */
    totalBytes: Long = 0L,
    /** How many policies this box represents; above one it shows a merged-group count. */
    groupCount: Int = 1,
    /** All policies of a merged group, so every member's app icons are drawn in the box. */
    groupMembers: List<AppPolicyRouteNode> = emptyList(),
    /** A dragged item is hovering this box to merge into it. */
    highlight: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(TOPOLOGY_NODE_SHAPE)
            .background(
                if (highlight) {
                    scheme.primary.copy(alpha = 0.18f).compositeOver(scheme.surfaceContainerHigh)
                } else {
                    scheme.surfaceContainerHigh
                }
            )
            .border(
                width = if (highlight) 2.dp else 0.6.dp,
                color = if (highlight) scheme.primary else scheme.outlineVariant,
                shape = TOPOLOGY_NODE_SHAPE
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.Center
    ) {
        if (node.policyId == ALL_APPS_NODE_ID) {
            // The no-per-app node: every app rides the proxy, so one glyph stands in for the crowd.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_per_apps_24dp),
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.dashboard_topology_all_apps),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            // Icons on top and the label underneath: the app row is what identifies the policy at a
            // glance, so it takes the larger half of the node, the same way the policy page draws it.
            if (groupMembers.size > 1) {
                // A merged group shows every member's app icons in one flowing row, so the icons
                // stay visible without giving each member its own line.
                val packages = remember(groupMembers) {
                    groupMembers.flatMap { it.iconPackages }.distinct()
                }
                val active = remember(groupMembers, activePolicyApps, running) {
                    groupMembers
                        .flatMap { activePolicyIconPackages(it, activePolicyApps, running) }
                        .toSet()
                }
                val combined = remember(node, groupMembers, packages) {
                    node.copy(
                        iconPackages = packages,
                        appCount = groupMembers.sumOf {
                            it.appCount - it.iconPackages.size
                        } + packages.size
                    )
                }
                AppIconRow(
                    node = combined,
                    appIcons = appIcons,
                    colorScheme = scheme,
                    iconSize = 20.dp,
                    activePackages = active,
                    wrap = true
                )
            } else {
                AppIconRow(
                    node = node,
                    appIcons = appIcons,
                    colorScheme = scheme,
                    iconSize = 20.dp,
                    activePackages = activePolicyIconPackages(node, activePolicyApps, running)
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                        scheme.onSurface
                    } else {
                        scheme.onSurface.copy(alpha = 0.5f)
                    },
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (groupCount > 1) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "+${groupCount - 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            // Per-policy traffic: live speed and the session's running total, both cleared the
            // moment the tunnel stops. Shares the clone-tag lookup the edge animation uses.
            Text(
                text = formatRateValue(rateBps) + " " + formatRateUnit(rateBps) +
                    " · " + formatBytes(totalBytes),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (rateBps > 0L) colorPing else scheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

@Composable
private fun TopologyTargetBox(
    tag: String,
    color: Color,
    modifier: Modifier = Modifier,
    dragModifier: Modifier = Modifier,
    selected: Boolean = false,
    /** A dragged policy node is over this outbound; it fills while the finger dwells. */
    dragHover: Boolean = false,
    dwellProgress: Float = 0f,
    /** The node behind this outbound and its last delay, when the page managed to resolve them. */
    status: RouteTargetStatus? = null,
    onClick: (() -> Unit)? = null,
    onSwitchProxy: (() -> Unit)? = null
) {
    val nodeName = status?.nodeName?.takeIf { it.isNotBlank() && it != tag }
    val delayMillis = status?.delayMillis ?: 0L
    Column(
        modifier = modifier
            .clip(TOPOLOGY_NODE_SHAPE)
            .background(
                when {
                    dragHover -> color.copy(alpha = 0.20f).compositeOver(MaterialTheme.colorScheme.surface)
                    selected -> color.copy(alpha = 0.14f).compositeOver(MaterialTheme.colorScheme.surface)
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .border(
                width = when {
                    dragHover -> 2.dp
                    selected -> 1.2.dp
                    else -> 0.6.dp
                },
                color = when {
                    dragHover || selected -> color
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
                shape = TOPOLOGY_NODE_SHAPE
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(dragModifier)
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (onSwitchProxy != null) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clickable(
                            onClickLabel = stringResource(R.string.dashboard_topology_outbound),
                            onClick = onSwitchProxy
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_qu_switch_24dp),
                        contentDescription = stringResource(R.string.dashboard_topology_outbound),
                        tint = color,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
        // RouteTargetStatus is resolved by AppPolicyViewModel from the lowest positive real-ping
        // delay, not from the shared favorite/purity/delay/speed ranking; show only that measured
        // member and its delay instead of labeling it as a recommendation.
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
        if (dragHover) {
            Spacer(Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(dwellProgress.coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(color)
                )
            }
        }
    }
}

/**
 * Id of the aggregate node standing for "every app rides the proxy": the sketch draws it when no
 * per-app policy is enabled, so the default state — everything through the current node — is still a
 * visible edge instead of an empty map.
 */
private const val ALL_APPS_NODE_ID = "all_apps"

/** One node for the no-per-app case: all apps, resolved to the proxy. */
private fun allAppsNode(): AppPolicyRouteNode = AppPolicyRouteNode(
    policyId = ALL_APPS_NODE_ID,
    title = "",
    untitled = false,
    appCount = 0,
    iconPackages = emptyList(),
    nestedCount = 0,
    enabled = true,
    tag = AppConfig.TAG_PROXY,
)

/** A measured outbound rate and, for a group, its sole member observed in this sample. */
internal data class DefaultProxySample(val rateBps: Long, val observedMember: String? = null)

internal fun defaultProxySample(group: Boolean, byTag: Map<String, Long>): DefaultProxySample? {
    val proxy = AppConfig.TAG_PROXY
    if (!group) return byTag[proxy]?.let { DefaultProxySample(it) }

    // Group members use proxy-proxy-<ordinal>-<remarks>. Chain hops have no remarks suffix;
    // other policy groups and app-policy clones have different prefixes.
    val prefix = "$proxy-$proxy-"
    var seen = false
    var rate = 0L
    var activeCount = 0
    var member: String? = null
    byTag.forEach { (tag, bps) ->
        if (!tag.startsWith(prefix)) return@forEach
        val separator = tag.indexOf('-', prefix.length)
        if (separator < 0 || (tag.substring(prefix.length, separator).toIntOrNull() ?: 0) <= 0) {
            return@forEach
        }
        seen = true
        rate += bps
        if (bps > 0L) {
            activeCount++
            member = tag.substring(separator + 1).takeIf { it.isNotBlank() }
        }
    }
    return if (seen) DefaultProxySample(rate, member.takeIf { activeCount == 1 }) else null
}

@Composable
private fun DefaultProxyTopology(
    view: DashboardViewState,
    callbacks: DashboardCallbacks,
    groupDrag: TopologyGroupDragState? = null,
    dropHover: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val isGroup = view.profileType == EConfigType.POLICYGROUP
    val activePolicy = view.groups.firstOrNull { it.id == view.selectedGuid }?.name
        ?.takeIf { it.isNotBlank() }
        ?: view.profileName.ifBlank { stringResource(R.string.dashboard_no_profile) }
    // These are the same probe and aggregate proxy counters as the status/traffic cards.
    val testedIp = view.ipAddress?.takeIf { view.isRunning && it.isNotBlank() }
    val testedCountry = view.country.takeIf { view.isRunning }
    val flagCode = remember(testedCountry) { countryCodeOf(testedCountry) }
    val rate = if (view.isRunning) view.tick.upBps + view.tick.downBps else 0L
    val activity by animateFloatAsState(
        targetValue = if (rate <= 0L) 0f else {
            (ln(1f + rate / 16_384f) / ln(65f)).coerceIn(0f, 1f)
        },
        animationSpec = tween(420),
        label = "defaultProxyActivity"
    )
    val color = scheme.primary
    val shape = RoundedCornerShape(18.dp)
    val tile = Modifier
        .clip(shape)
        .background(scheme.surface)
        .border(0.6.dp, scheme.outlineVariant, shape)
    Text(stringResource(R.string.topology_configured), style = MaterialTheme.typography.labelMedium,
        color = scheme.onSurfaceVariant)
    // Same picker sheet as the status card's 当前策略 cell: groups and their member nodes.
    val selectGroup = callbacks.onOpenGroupSheet

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .onGloballyPositioned { groupDrag?.dropBounds = it.boundsInRoot() }
    ) {
        val gap = minOf(maxWidth * 0.05f, 24.dp)
        val contentWidth = maxWidth - gap * 2f
        val clusterWidth = contentWidth * 0.36f
        val groupWidth = contentWidth * 0.30f
        val exitWidth = contentWidth - clusterWidth - groupWidth
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Box(Modifier.fillMaxWidth().heightIn(min = 88.dp)) {
            Canvas(Modifier.matchParentSize()) {
                fun x(logical: Float) = if (rtl) size.width - logical else logical
                val y = size.height / 2f
                val start = clusterWidth.toPx()
                val spacing = gap.toPx()
                val groupEnd = start + spacing + groupWidth.toPx()
                val lineColor = color.copy(alpha = 0.28f + activity * 0.42f)
                val bend = 9.dp.toPx()
                val path = Path().apply {
                    moveTo(x(start), y - bend)
                    cubicTo(x(start + spacing * 0.52f), y - bend,
                        x(start + spacing * 0.34f), y, x(start + spacing), y)
                }
                drawPath(path, lineColor, style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round))
                drawLine(lineColor, Offset(x(groupEnd), y), Offset(x(groupEnd + spacing), y),
                    strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
                // Inset the dots slightly into each gap so the tile backgrounds do not cover them.
                val inset = minOf(2.dp.toPx(), spacing / 4f)
                drawCircle(lineColor, inset, Offset(x(start + spacing - inset), y))
                drawCircle(lineColor, inset, Offset(x(groupEnd + spacing - inset), y))
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.width(clusterWidth).heightIn(min = 88.dp)
                        .clip(shape)
                        .background(Brush.verticalGradient(listOf(
                            scheme.primaryContainer.copy(alpha = 0.42f), scheme.surface
                        )))
                        .border(0.8.dp, color.copy(alpha = 0.32f), shape)
                        .padding(horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
                ) {
                    DefaultProxyAppCluster(view.defaultProxyApps, clusterWidth - 10.dp)
                    if (view.isRunning) {
                        Text(
                            text = formatRateValue(rate) + " " + formatRateUnit(rate),
                            color = color,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(gap))
                Column(
                    modifier = Modifier.width(groupWidth).heightIn(min = 68.dp).then(tile)
                        .then(if (dropHover) Modifier.border(2.dp, color, shape) else Modifier)
                        .clickable(enabled = callbacks.interactive, onClick = selectGroup)
                        .padding(horizontal = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                ) {
                    Icon(painterResource(R.drawable.ic_promotion_24dp), null, tint = color,
                        modifier = Modifier.size(17.dp))
                    Text(
                        stringResource(R.string.dashboard_topology_default_proxy),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isGroup && view.profileName.isNotBlank()) {
                        Text(view.profileName, color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(gap))
                Column(
                    modifier = Modifier.width(exitWidth).heightIn(min = 72.dp).then(tile)
                        .clickable(
                            enabled = callbacks.interactive,
                            onClickLabel = stringResource(R.string.dashboard_topology_default_proxy),
                            onClick = selectGroup
                        )
                        .padding(horizontal = 6.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (flagCode != null) {
                            FlagIcon(
                                code = flagCode,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = activePolicy,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clickable(
                                    enabled = callbacks.interactive && view.isRunning && !view.testing,
                                    onClickLabel = stringResource(R.string.dashboard_test_current),
                                    onClick = callbacks.onTestCurrent
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_speed_24dp),
                                contentDescription = stringResource(R.string.dashboard_test_current),
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    if (view.isRunning) DelayLabel(view.delayMillis, view.testing)
                }
            }
        }
    }
    val exit = when {
        !view.isRunning -> stringResource(R.string.dashboard_status_stopped)
        testedIp != null -> testedIp
        else -> stringResource(R.string.dashboard_ip_unknown)
    }
    Text(stringResource(R.string.topology_measured_exit, exit),
        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
}

//region formatting

/** "1.2" style number without the unit, for the big value in a speed block. */
internal fun formatRateValue(bps: Long): String {
    if (bps < 1024L) return bps.toString()
    val divisor = if (bps >= 1024L * 1024L) 1024L * 1024L else 1024L
    // Round only the remainder so even a Long counter can be scaled without overflow.
    val tenths = bps / divisor * 10 + (bps % divisor * 10 + divisor / 2) / divisor
    return "${tenths / 10}.${tenths % 10}"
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
    fun padded(value: Long) = value.toString().padStart(2, '0')
    return "${padded(hours)}:${padded(minutes)}:${padded(seconds)}"
}

//endregion
