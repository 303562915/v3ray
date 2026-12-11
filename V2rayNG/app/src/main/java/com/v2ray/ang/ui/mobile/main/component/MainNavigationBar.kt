package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.FlSurfaceLevel
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.LocalTextScale
import com.v2ray.ang.ui.mobile.compose.colorOf
import com.v2ray.ang.ui.mobile.compose.glass.DockMotion
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/** 底栏目的地。声明顺序就是显示顺序。 */
enum class MainTab(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Home(R.drawable.ic_dashboard_24dp, R.string.menu_home),
    Nodes(R.drawable.ic_explore_24dp, R.string.tab_proxies),
    Subscriptions(R.drawable.ic_folder_shared_24dp, R.string.tab_profiles),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
}

private val NAV_HEIGHT = 62.dp
private val NAV_PADDING = 4.dp
private val NAV_EDGE_MARGIN = 21.dp
private val NAV_SHADOW_ROOM = 8.dp
private val NAV_ICON_SIZE = 28.dp
private val NAV_LABEL_SIZE = 10.sp
private val NAV_LABEL_LINE = 14.5.sp
private val NAV_LABEL_GAP = 2.dp
private val NAV_LABEL_INSET = 2.dp
private val NAV_CONTENT_LIFT = 1.dp
private const val NAV_MAX_ITEM_EXTENT = 86f
private const val NAV_FULL_WIDTH_COUNT = 5
private const val NAV_MIN_LABEL_SCALE = 0.9f
private val NAV_MIN_CELL = 54.dp
private val NAV_TITLE_ROOM = 12.dp
private const val NAV_CROWDED_OVERLAP = 8.25f
private const val NAV_MIN_FOUR_LENS = 94f
private const val NAV_MIN_LENS_WIDTH = 40f
private const val NAV_LENS_GROWTH = 8f
private const val NAV_PRESS_GROWTH = 16f
private const val NAV_TAB_PRESS_SCALE = 1.16f
private const val NAV_FOLLOW_STIFFNESS = 1024f
private const val NAV_FOLLOW_RATIO = 0.9f
private const val NAV_TRAVEL_STIFFNESS = 260f
private const val NAV_TRAVEL_RATIO = 0.72f
private const val NAV_SWELL_STIFFNESS = 311f
private const val NAV_SWELL_RATIO = 0.593f
private const val NAV_LIFT_STIFFNESS = 420f
private const val NAV_TRACK_STIFFNESS = 2000f
private const val NAV_LIFT_SNAP = 0.975f
private const val NAV_LIFT_RELEASE = 0.04f
private const val NAV_GLOW_PEAK = 0.06f
private const val NAV_GLOW_REACH_DP = 28f
private const val NAV_GLOW_IN_STIFFNESS = 4000f
private const val NAV_GLOW_OUT_STIFFNESS = 160f
private const val NAV_OVERDRAG = 0.35f
private const val NAV_PULL_LIMIT = 7f / 32f
private const val NAV_JELLY_STRETCH = 0.2f
private const val NAV_JELLY_SQUASH = 0.15f
private const val NAV_JELLY_ASPECT = 1.4f
private const val NAV_JELLY_SPEED = 3f
private const val NAV_JELLY_BRAKE = 25f
private const val NAV_DOUBLE_TAP_MS = 300L
private val NAV_STADIUM: Shape = Capsule()
private val NAV_DOCKED_SHAPE: Shape = RoundedCornerShape(0.dp)

internal fun isGlassBackdropSupported(): Boolean =
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

internal val LocalLiquidTabScale = staticCompositionLocalOf { { 1f } }

private class DockMetrics(
    val insetPx: Float,
    val cellsPx: FloatArray,
    val lensesPx: FloatArray,
) {
    val centersPx: FloatArray = FloatArray(cellsPx.size).also { centers ->
        var start = insetPx
        for (index in cellsPx.indices) {
            centers[index] = start + cellsPx[index] / 2f
            start += cellsPx[index]
        }
    }

    private val last: Int get() = cellsPx.size - 1

    fun pitchAt(position: Float): Float {
        if (last < 1) return cellsPx.firstOrNull() ?: 1f
        val index = floor(position).toInt().coerceIn(0, last - 1)
        return centersPx[index + 1] - centersPx[index]
    }

    fun centerAt(position: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        if (last < 1) return centersPx[0] + position * pitchAt(0f)
        val index = floor(position).toInt().coerceIn(0, last - 1)
        return centersPx[index] + (position - index) * pitchAt(position)
    }

    fun lensAt(position: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        val clamped = position.coerceIn(0f, last.toFloat())
        val index = floor(clamped).toInt()
        if (index >= last) return lensesPx[last]
        val fraction = clamped - index
        return lensesPx[index] + (lensesPx[index + 1] - lensesPx[index]) * fraction
    }

    fun positionOf(dx: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        var index = 0
        while (index < last - 1 && dx > centersPx[index + 1]) index++
        return index + (dx - centersPx[index]) / pitchAt(index.toFloat())
    }

    fun indexAt(dx: Float): Int {
        if (cellsPx.isEmpty()) return 0
        var end = insetPx
        for (index in 0 until last) {
            end += cellsPx[index]
            if (dx < end) return index
        }
        return max(last, 0)
    }
}

private fun rubberBand(overshoot: Float, limit: Float): Float {
    if (limit <= 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * sign(overshoot)
}

private fun saturate(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

private fun dockMetrics(spanPx: Float, titleWidthsPx: List<Float>, density: Density): DockMetrics {
    val count = titleWidthsPx.size
    if (count == 0) return DockMetrics(0f, FloatArray(0), FloatArray(0))
    val barPad = with(density) { NAV_PADDING.toPx() }
    val minCell = with(density) { NAV_MIN_CELL.toPx() }
    val titleRoom = with(density) { NAV_TITLE_ROOM.toPx() }
    val iconSize = with(density) { NAV_ICON_SIZE.toPx() }
    val labelInset = with(density) { NAV_LABEL_INSET.toPx() }
    if (count <= 3) {
        val lens = (spanPx + barPad * 2f * (count - 1)) / max(count, 1)
        return evenMetrics(spanPx, count, lens)
    }
    val widest = titleWidthsPx.maxOrNull() ?: 0f
    val rooms = FloatArray(count) { index -> max(minCell, titleWidthsPx[index] + titleRoom) }
    val shortTitles = widest + titleRoom <= minCell
    val rest: Float
    val reach: Float
    val most: Float
    val loose: Float
    val slack: Float
    if (count == 4) {
        rest = if (shortTitles) 40f / 3f else 28f / 3f
        reach = 40f
        most = 22f
        loose = 28f
        slack = 82f
    } else {
        rest = 8.25f
        reach = 34f
        most = 20f
        loose = 22f
        slack = 78f
    }
    val cellFloor = iconSize + labelInset * 2f
    val wanted = rooms.sum()
    if (spanPx < wanted + slack) return titledMetrics(spanPx, rooms, NAV_CROWDED_OVERLAP, cellFloor)
    var lens = max((spanPx + rest * (count - 1)) / count, widest + reach)
    if ((lens * count - spanPx) / (count - 1) > most) {
        return titledMetrics(spanPx, rooms, loose, cellFloor)
    }
    if (count == 4 && shortTitles) {
        lens = max(lens, with(density) { NAV_MIN_FOUR_LENS.dp.toPx() })
    }
    return evenMetrics(spanPx, count, lens)
}

private fun evenMetrics(spanPx: Float, count: Int, lens: Float): DockMetrics {
    if (count <= 1) {
        return DockMetrics(0f, floatArrayOf(spanPx), floatArrayOf(spanPx))
    }
    val overlap = (lens * count - spanPx) / (count - 1)
    return DockMetrics(
        insetPx = overlap / 2f,
        cellsPx = FloatArray(count) { max(lens - overlap, 0f) },
        lensesPx = FloatArray(count) { lens }
    )
}

private fun titledMetrics(
    spanPx: Float,
    rooms: FloatArray,
    overlap: Float,
    cellFloorPx: Float,
): DockMetrics {
    val room = max(spanPx - overlap, 0f)
    val total = rooms.sum()
    val cells = if (total <= room) {
        FloatArray(rooms.size) { index -> rooms[index] * room / total }
    } else {
        squeeze(rooms, room, cellFloorPx)
    }
    return DockMetrics(overlap / 2f, cells, FloatArray(cells.size) { index -> cells[index] + overlap })
}

private fun squeeze(rooms: FloatArray, room: Float, cellFloorPx: Float): FloatArray {
    val floor = min(room / rooms.size, cellFloorPx)
    val wide = rooms.sortedDescending()
    var cut = 0f
    var taken = 0f
    for (count in 1..wide.size) {
        taken += wide[count - 1]
        cut = (taken - (room - (wide.size - count) * floor)) / count
        if (count == wide.size || wide[count] - cut <= floor) break
    }
    return FloatArray(rooms.size) { index -> max(rooms[index] - cut, floor) }
}

private fun Color.atTone(tone: Float): Color {
    val (_, a, b) = toLab()
    return fromLab(tone.coerceIn(0f, 100f), a, b)
}

private fun Color.toneOf(): Float = toLab().first.coerceIn(0f, 100f)

private fun Color.toLab(): Triple<Float, Float, Float> {
    fun linear(channel: Float): Float =
        if (channel <= 0.04045f) channel / 12.92f
        else ((channel + 0.055f) / 1.055f).pow(2.4f)
    val r = linear(red)
    val g = linear(green)
    val bl = linear(blue)
    val x = (0.4124564f * r + 0.3575761f * g + 0.1804375f * bl) / 0.95047f
    val y = 0.2126729f * r + 0.7151522f * g + 0.0721750f * bl
    val z = (0.0193339f * r + 0.119192f * g + 0.9503041f * bl) / 1.08883f
    fun f(t: Float): Float = if (t > 0.008856f) cbrt(t) else (903.2963f * t + 16f) / 116f
    val fx = f(x)
    val fy = f(y)
    val fz = f(z)
    return Triple(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
}

private fun fromLab(l: Float, a: Float, b: Float): Color {
    val fy = (l + 16f) / 116f
    val fx = fy + a / 500f
    val fz = fy - b / 200f
    fun inverse(f: Float): Float = if (f * f * f > 0.008856f) f * f * f else (116f * f - 16f) / 903.2963f
    val x = inverse(fx) * 0.95047f
    val y = inverse(fy)
    val z = inverse(fz) * 1.08883f
    val r = 3.2404542f * x - 1.5371385f * y - 0.4985314f * z
    val g = -0.9692660f * x + 1.8760108f * y + 0.0415560f * z
    val bl = 0.0556434f * x - 0.2040259f * y + 1.0572252f * z
    fun srgb(channel: Float): Float {
        val v = channel.coerceIn(0f, 1f)
        return if (v <= 0.0031308f) 12.92f * v else 1.055f * v.pow(1f / 2.4f) - 0.055f
    }
    return Color(srgb(r), srgb(g), srgb(bl))
}

@Composable
fun MainNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    backdrop: LayerBackdrop?,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    onTabReselected: (MainTab) -> Unit = {},
    interactive: Boolean = true,
    dockStyle: DockStyle = DockStyle.FLOATING,
    liquidGlass: LiquidGlass = LiquidGlass.STANDARD,
) {
    val isDarkTheme = LocalDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val docked = dockStyle == DockStyle.DOCKED
    val floating = !docked
    val plainSelection = !liquidGlass.isGlass
    val glassOn = !plainSelection && glassEnabled && backdrop != null && floating
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barBottomMargin = if (floating) maxOf(NAV_EDGE_MARGIN, bottomInset) else 0.dp
    val insetInBar = if (floating) 0.dp else bottomInset
    val labelTextScale = LocalTextScale.current
    val scaledLabelLine = with(density) { (NAV_LABEL_SIZE * labelTextScale).toDp() }
    val labelDelta = (scaledLabelLine - 10.dp).coerceAtLeast(0.dp)
    val barHeight = NAV_HEIGHT + labelDelta
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val labels = tabs.map { stringResource(it.labelRes) }
    val labelStyle = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = NAV_LABEL_SIZE * labelTextScale,
        lineHeight = NAV_LABEL_LINE * labelTextScale
    )

    val surfaceLevel = FlSurfaceLevel.floatingOf(colors)
    val surface = surfaceLevel.colorOf(colors)
    val selectedLensSurface = surfaceLevel.raised.colorOf(colors)
    val selectedLensAlpha = when (liquidGlass) {
        LiquidGlass.NONE -> 1f
        LiquidGlass.STANDARD -> if (isDarkTheme) 0.78f else 0.92f
        LiquidGlass.ULTRA -> if (isDarkTheme) 0.58f else 0.74f
        LiquidGlass.MAX -> if (isDarkTheme) 0.48f else 0.64f
    }
    val selectedLensHighlightAlpha = if (isDarkTheme) 0.26f else 1f
    val selectedLensEdge = if (isDarkTheme) Color.White.copy(alpha = 0.28f)
        else Color(0xFF9AA0AE).copy(alpha = 0.85f)
    val darkGlassTint = colors.surfaceContainer.let { it.atTone(it.toneOf() + 7f) }
    val containerColor = when {
        plainSelection -> surface
        !floating -> surface.copy(alpha = 0.94f)
        isDarkTheme -> darkGlassTint.copy(alpha = liquidGlass.tintAlphaDark * liquidGlass.paneAlpha)
        else -> Color(0xFFF4F4F4).copy(alpha = liquidGlass.tintAlphaLight * liquidGlass.paneAlpha)
    }
    val barShape: Shape = if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM
    val shadowColor = Color.Black

    val selectState = rememberUpdatedState(onTabSelected)
    val reselectState = rememberUpdatedState(onTabReselected)
    val tabsState = rememberUpdatedState(tabs)
    val currentState = rememberUpdatedState(selectedIndex)

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val cap: Dp = if (docked || tabs.size >= NAV_FULL_WIDTH_COUNT) {
            Dp.Unspecified
        } else {
            (NAV_MAX_ITEM_EXTENT * tabs.size + NAV_PADDING.value * 4f).dp
        }
        Box(
            modifier = Modifier
                .padding(
                    start = if (floating) NAV_EDGE_MARGIN else 0.dp,
                    end = if (floating) NAV_EDGE_MARGIN else 0.dp,
                    top = if (floating) NAV_SHADOW_ROOM else 0.dp,
                    bottom = barBottomMargin
                )
                .height(barHeight + insetInBar)
                .then(if (cap.isSpecified) Modifier.widthIn(max = cap) else Modifier)
                .fillMaxWidth()
        ) {
            val glassBackdrop = backdrop
            val select: (Int) -> Unit = { index -> tabsState.value.getOrNull(index)?.let(selectState.value) }
            val reselect: (Int) -> Unit = { index -> tabsState.value.getOrNull(index)?.let(reselectState.value) }
            val lastTapAt = remember { longArrayOf(0L) }
            val tap: (Int) -> Unit = { index ->
                if (index != currentState.value) {
                    lastTapAt[0] = 0L
                    select(index)
                } else {
                    val now = android.os.SystemClock.uptimeMillis()
                    val previous = lastTapAt[0]
                    if (previous != 0L && now - previous <= NAV_DOUBLE_TAP_MS) {
                        lastTapAt[0] = 0L
                        reselect(index)
                    } else lastTapAt[0] = now
                }
            }
            if (glassOn && glassBackdrop != null) {
                GlassDockLayout(
                    tabs = tabs,
                    labels = labels,
                    labelStyle = labelStyle,
                    selectedIndex = selectedIndex,
                    backdrop = glassBackdrop,
                    glass = liquidGlass,
                    containerColor = containerColor,
                    selectedLensSurface = selectedLensSurface,
                    selectedLensAlpha = selectedLensAlpha,
                    selectedLensHighlightAlpha = selectedLensHighlightAlpha,
                    selectedLensEdge = selectedLensEdge,
                    shadowColor = shadowColor,
                    isDarkTheme = isDarkTheme,
                    interactive = interactive,
                    onTap = tap,
                    onSelect = select,
                )
            } else {
                PlainDockLayout(
                    tabs = tabs,
                    liquidGlass = liquidGlass,
                    labels = labels,
                    labelStyle = labelStyle,
                    selectedIndex = selectedIndex,
                    barShape = barShape,
                    containerColor = containerColor,
                    shadowColor = shadowColor,
                    isDarkTheme = isDarkTheme,
                    floating = floating,
                    insetInBar = insetInBar,
                    interactive = interactive,
                    onTap = tap,
                )
            }
        }
    }
}

@Composable
private fun GlassDockLayout(
    tabs: List<MainTab>,
    labels: List<String>,
    labelStyle: TextStyle,
    selectedIndex: Int,
    backdrop: Backdrop,
    glass: LiquidGlass,
    containerColor: Color,
    selectedLensSurface: Color,
    selectedLensAlpha: Float,
    selectedLensHighlightAlpha: Float,
    selectedLensEdge: Color,
    shadowColor: Color,
    isDarkTheme: Boolean,
    interactive: Boolean,
    onTap: (Int) -> Unit,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val tabsCount = tabs.size
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val platterColor = remember(selectedLensSurface, glass, isDarkTheme) {
        selectedLensSurface.copy(alpha = if (glass == LiquidGlass.NONE) 1f else selectedLensAlpha)
    }
    val platterHighlight = Color.White.copy(alpha = selectedLensHighlightAlpha)
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val barWidthPx = constraints.maxWidth.toFloat()
        val innerPadPx = with(density) { NAV_PADDING.toPx() }
        val contentWidthPx = (barWidthPx - innerPadPx * 2f).coerceAtLeast(1f)
        val labelWidths = remember(labels, labelStyle) {
            labels.map { measurer.measure(AnnotatedString(it), style = labelStyle, maxLines = 1).size.width.toFloat() }
        }
        val metrics = remember(contentWidthPx, labelWidths) { dockMetrics(contentWidthPx, labelWidths, density) }
        val labelInsetPx = with(density) { NAV_LABEL_INSET.toPx() }
        val renderedLabelStyle = remember(labelStyle, metrics, labelWidths) {
            var scale = 1f
            metrics.cellsPx.forEachIndexed { index, cell ->
                val room = cell - labelInsetPx * 2f
                val width = labelWidths[index]
                if (room > 0f && width > room) scale = min(scale, room / width)
            }
            labelStyle.copy(fontSize = labelStyle.fontSize * max(scale, NAV_MIN_LABEL_SCALE))
        }
        val maxLensPx = remember(metrics) { metrics.lensesPx.maxOrNull()?.coerceAtLeast(1f) ?: 1f }
        val maxLensDp = with(density) { maxLensPx.toDp() }
        val innerHeightPx = (constraints.maxHeight - innerPadPx * 2f).coerceAtLeast(1f)
        val metricsState = rememberUpdatedState(metrics)
        val contentState = rememberUpdatedState(contentWidthPx)
        val innerPadState = rememberUpdatedState(innerPadPx)
        val ltrState = rememberUpdatedState(ltr)
        val tapState = rememberUpdatedState(onTap)
        val selectState = rememberUpdatedState(onSelect)
        val selectedState = rememberUpdatedState(selectedIndex)
        val haptics = LocalHapticFeedback.current
        val lastIndex = tabsCount - 1
        val viewConfiguration = LocalViewConfiguration.current
        val wakeChannel = remember { Channel<Unit>(Channel.CONFLATED) }
        val motion = remember { DockMotion(selectedIndex.toFloat()) { wakeChannel.trySend(Unit) } }
        var pressedIndex by remember { mutableIntStateOf(-1) }
        var dragging by remember { mutableStateOf(false) }
        var dropping by remember { mutableStateOf(false) }
        var pressX by remember { mutableFloatStateOf(0f) }
        val glowX = remember { mutableFloatStateOf(0f) }
        val glowY = remember { mutableFloatStateOf(0f) }

        LaunchedEffect(motion) {
            var lastFrame = 0L
            while (isActive) {
                if (!motion.anyActive()) {
                    wakeChannel.receive()
                    lastFrame = 0L
                }
                withFrameNanos { now ->
                    val dt = if (lastFrame == 0L) 1f / 60f
                    else ((now - lastFrame) / 1_000_000_000f).coerceIn(1f / 240f, 1f / 60f)
                    lastFrame = now
                    val velocity = motion.lens.velocity
                    val braking = max(0f, -motion.lens.acceleration * sign(velocity))
                    motion.jelly.to(
                        NAV_JELLY_STRETCH * saturate(abs(velocity) / NAV_JELLY_SPEED) -
                            NAV_JELLY_SQUASH * saturate(braking / NAV_JELLY_BRAKE), 100f, 0.4f
                    )
                    motion.step(dt)
                    if (dropping && pressedIndex < 0 && motion.lift.value >= NAV_LIFT_SNAP &&
                        abs(motion.lens.target - motion.lens.value) <= NAV_LIFT_RELEASE) {
                        dropping = false
                        motion.lift.to(0f, NAV_LIFT_STIFFNESS, 1f)
                    }
                }
            }
        }

        val positionAt: (Float) -> Float = { x ->
            val local = x - innerPadState.value
            val dx = if (ltrState.value) local else contentState.value - local
            val raw = metricsState.value.positionOf(dx)
            val last = lastIndex.toFloat()
            when {
                raw < 0f -> rubberBand(raw, NAV_OVERDRAG)
                raw > last -> last + rubberBand(raw - last, NAV_OVERDRAG)
                else -> raw
            }
        }
        val indexAt: (Float) -> Int = { position ->
            metricsState.value.indexAt(metricsState.value.centerAt(position)).fastCoerceIn(0, lastIndex)
        }
        val gestureModifier = Modifier.pointerInput(interactive, motion, tabsCount) {
            if (!interactive) return@pointerInput
            val slop = viewConfiguration.touchSlop
            val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var pressed = indexAt(positionAt(down.position.x))
                pressedIndex = pressed
                pressX = down.position.x
                dragging = false
                dropping = false
                tracker.resetTracking()
                tracker.addPosition(down.uptimeMillis, down.position)
                glowX.floatValue = down.position.x
                glowY.floatValue = down.position.y
                motion.glowSpread.jumpTo(0f)
                motion.glow.to(1f, NAV_GLOW_IN_STIFFNESS, 1f)
                motion.swell.to(1f, NAV_SWELL_STIFFNESS, NAV_SWELL_RATIO)
                motion.lift.to(1f, NAV_LIFT_STIFFNESS, 1f)
                motion.lens.to(pressed.toFloat(), NAV_TRAVEL_STIFFNESS, NAV_TRAVEL_RATIO)
                motion.wake()
                var wasDragging = false
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val up = change.changedToUpIgnoreConsumed()
                    if (up || !change.pressed) {
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val velocityX = tracker.calculateVelocity().x
                        val target = if (up && wasDragging) {
                            val pitch = metricsState.value.pitchAt(motion.lens.target).coerceAtLeast(1f)
                            val direction = if (ltrState.value) 1f else -1f
                            val lead = velocityX / pitch * direction * 0.1f
                            (motion.lens.target + lead).roundToInt().coerceIn(pressed - 1, pressed + 1).coerceIn(0, lastIndex)
                        } else pressed
                        pressedIndex = -1
                        dragging = false
                        dropping = true
                        motion.lens.to((if (up) target else selectedState.value).toFloat(), NAV_TRAVEL_STIFFNESS, NAV_TRAVEL_RATIO)
                        motion.swell.to(0f, NAV_SWELL_STIFFNESS, NAV_SWELL_RATIO)
                        motion.stretch.to(0f, NAV_TRACK_STIFFNESS, 1f)
                        motion.glow.to(0f, NAV_GLOW_OUT_STIFFNESS, 1f)
                        motion.glowSpread.to(1f, NAV_GLOW_OUT_STIFFNESS, 1f)
                        motion.wake()
                        if (up) {
                            if (wasDragging) selectState.value(target) else tapState.value(target)
                        }
                        break
                    }
                    tracker.addPosition(change.uptimeMillis, change.position)
                    glowX.floatValue = change.position.x
                    glowY.floatValue = change.position.y
                    if (!dragging && abs(change.position.x - pressX) >= slop) {
                        dragging = true
                        wasDragging = true
                    }
                    if (dragging) {
                        val width = size.width.toFloat()
                        val overshoot = change.position.x - change.position.x.coerceIn(0f, width)
                        val limit = minOf(size.width, size.height) * NAV_PULL_LIMIT
                        motion.stretch.to(rubberBand(overshoot, limit), NAV_TRACK_STIFFNESS, 1f)
                        val position = positionAt(change.position.x)
                        motion.lens.to(position, NAV_FOLLOW_STIFFNESS, NAV_FOLLOW_RATIO)
                        val slot = indexAt(position)
                        if (slot != pressedIndex) {
                            pressedIndex = slot
                            pressed = slot
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                    }
                    motion.wake()
                }
            }
        }

        var selectionSeen by remember { mutableStateOf(false) }
        LaunchedEffect(selectedIndex) {
            if (selectionSeen) {
                if (pressedIndex < 0) {
                    motion.lens.to(selectedIndex.toFloat(), NAV_TRAVEL_STIFFNESS, NAV_TRAVEL_RATIO)
                    motion.wake()
                }
            } else selectionSeen = true
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val width = size.width.coerceAtLeast(1f)
                    val grow = min(with(density) { NAV_PRESS_GROWTH.dp.toPx() } / width, 0.25f)
                    val pull = motion.stretch.value
                    val scale = 1f + grow * motion.swell.value
                    scaleX = scale * (1f + abs(pull) / width * 0.5f)
                    scaleY = scale
                    translationX = pull
                }
                .then(if (interactive) gestureModifier else Modifier)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (glass.hazeShare < 1f) {
                    Box(
                        modifier = Modifier.fillMaxSize().drawBackdrop(
                            backdrop = backdrop,
                            shape = { NAV_STADIUM },
                            effects = {
                                colorControls(saturation = if (isDarkTheme) 1.925f else 2.1f)
                                lens(glass.lens.toPx(), glass.lens.toPx())
                            },
                            highlight = null,
                            shadow = null
                        )
                    )
                }
                Box(
                    modifier = Modifier.fillMaxSize().drawBackdrop(
                        backdrop = backdrop,
                        shape = { NAV_STADIUM },
                        effects = {
                            colorControls(saturation = if (isDarkTheme) 1.925f else 2.1f)
                            blur(glass.blur.toPx())
                            lens(glass.lens.toPx(), glass.lens.toPx())
                        },
                        layerBlock = { alpha = glass.hazeShare },
                        highlight = null,
                        shadow = null
                    )
                )
                Box(
                    modifier = Modifier.fillMaxSize().drawBackdrop(
                        backdrop = backdrop,
                        shape = { NAV_STADIUM },
                        effects = {},
                        onDrawBackdrop = {},
                        shadow = {
                            Shadow(radius = 3.dp, offset = DpOffset(0.dp, 1.dp), color = shadowColor,
                                alpha = if (isDarkTheme) 0.12f else 0.04f)
                        }
                    )
                )
                Box(
                    modifier = Modifier.fillMaxSize().drawBackdrop(
                        backdrop = backdrop,
                        shape = { NAV_STADIUM },
                        effects = {},
                        onDrawBackdrop = {},
                        shadow = {
                            Shadow(radius = 24.dp, offset = DpOffset(0.dp, 8.dp), color = shadowColor,
                                alpha = if (isDarkTheme) 0.24f else 0.08f)
                        },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                )
                Box(
                    modifier = Modifier.fillMaxSize().clip(NAV_STADIUM).drawBehind {
                        val glow = motion.glow.value
                        if (glow > 0f) {
                            val strength = NAV_GLOW_PEAK * glow * glow
                            val reach = with(density) { NAV_GLOW_REACH_DP.dp.toPx() } *
                                (1f + 3f * motion.glowSpread.value)
                            drawRect(Brush.radialGradient(
                                0f to Color.White.copy(alpha = strength),
                                1f to Color.Transparent,
                                center = Offset(glowX.floatValue.coerceIn(0f, size.width), glowY.floatValue.coerceIn(0f, size.height)),
                                radius = reach
                            ))
                        }
                    }
                )
            }
            Box(modifier = Modifier.fillMaxSize().clip(NAV_STADIUM)) {
                Box(modifier = Modifier.fillMaxSize().padding(NAV_PADDING)) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val value = motion.lens.value
                                val lensWidth = metricsState.value.lensAt(value)
                                val center = metricsState.value.centerAt(value)
                                val jelly = motion.jelly.value
                                translationX = if (ltrState.value) center - maxLensPx / 2f
                                    else contentState.value - center - maxLensPx / 2f
                                scaleX = (lensWidth / maxLensPx).coerceAtLeast(0.001f) * (1f + jelly)
                                scaleY = (1f - jelly * NAV_JELLY_ASPECT).coerceAtLeast(0.2f)
                                alpha = (1f - motion.lift.value).coerceIn(0f, 1f)
                            }
                            .width(maxLensDp)
                            .fillMaxHeight()
                            .clip(NAV_STADIUM)
                            .background(platterColor)
                            .drawBehind {
                                drawRect(Brush.verticalGradient(0f to platterHighlight, 1f to Color.Transparent),
                                    size = Size(size.width, size.height * 0.4f))
                                drawRect(color = selectedLensEdge,
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
                            }
                    )
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = with(density) { metrics.insetPx.toDp() }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            DockTab(
                                tab, labels[index], renderedLabelStyle, index == selectedIndex,
                                clickable = false, accessible = interactive, tint = null,
                                onTap = { tapState.value(index) },
                                modifier = Modifier.width(with(density) { metrics.cellsPx[index].toDp() }).fillMaxHeight()
                            )
                        }
                    }
                    CompositionLocalProvider(LocalLiquidTabScale provides {
                        1f + (NAV_TAB_PRESS_SCALE - 1f) * motion.lift.value
                    }) {
                        Row(
                            modifier = Modifier.fillMaxSize().clearAndSetSemantics {}.alpha(0f)
                                .layerBackdrop(tabsBackdrop)
                                .padding(horizontal = with(density) { metrics.insetPx.toDp() })
                                .drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { NAV_STADIUM },
                                    effects = {
                                        val progress = motion.lift.value
                                        colorControls(saturation = if (isDarkTheme) 1.925f else 2.1f)
                                        blur(glass.blur.toPx())
                                        lens(glass.lens.toPx() * progress, glass.lens.toPx() * progress)
                                    },
                                    highlight = { Highlight.Default.copy(alpha = motion.lift.value) },
                                    onDrawSurface = { drawRect(containerColor) }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { index, tab ->
                                DockTab(
                                    tab, labels[index], renderedLabelStyle, index == selectedIndex,
                                    clickable = false, accessible = false, tint = scheme.primary,
                                    onTap = {},
                                    modifier = Modifier.width(with(density) { metrics.cellsPx[index].toDp() }).fillMaxHeight()
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier.drawBackdrop(
                            backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                            shape = { NAV_STADIUM },
                            effects = {
                                val progress = motion.lift.value
                                lens(6.dp.toPx() * progress, 6.dp.toPx() * progress,
                                    chromaticAberration = glass.chromaticAberration)
                            },
                            highlight = {
                                Highlight(width = 1.1.dp, blurRadius = 0.55.dp, alpha = motion.lift.value * 0.6f)
                            },
                            shadow = {
                                Shadow(radius = 5.dp, offset = DpOffset(0.dp, 8.dp),
                                    alpha = motion.lift.value * (if (isDarkTheme) 0.165f else 0.055f),
                                    color = shadowColor)
                            },
                            innerShadow = null,
                            layerBlock = {
                                val value = motion.lens.value
                                val lensWidth = metricsState.value.lensAt(value)
                                val center = metricsState.value.centerAt(value)
                                val jelly = motion.jelly.value
                                val grow = with(density) { NAV_LENS_GROWTH.dp.toPx() } * motion.lift.value
                                val width = lensWidth + grow
                                val height = innerHeightPx + grow
                                val factor = if (width > 0f) 1f + jelly else 1f
                                scaleX = width / maxLensPx * factor
                                scaleY = (height / innerHeightPx) * (1f - jelly * NAV_JELLY_ASPECT).coerceAtLeast(0.2f)
                                translationX = if (ltrState.value) center - maxLensPx / 2f
                                    else contentState.value - center - maxLensPx / 2f
                            }
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun PlainDockLayout(
    tabs: List<MainTab>,
    liquidGlass: LiquidGlass,
    labels: List<String>,
    labelStyle: TextStyle,
    selectedIndex: Int,
    barShape: Shape,
    containerColor: Color,
    shadowColor: Color,
    isDarkTheme: Boolean,
    floating: Boolean,
    insetInBar: Dp,
    interactive: Boolean,
    onTap: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val slotShape: Shape = if (floating) NAV_STADIUM else RoundedCornerShape(percent = 34)
    val tapState = rememberUpdatedState(onTap)
    val selectedSlot = remember(scheme.secondary, isDarkTheme) {
        scheme.secondary.atTone(if (isDarkTheme) 4f else 90f)
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxSize().graphicsLayer {
                if (floating) {
                    shadowElevation = 10.dp.toPx()
                    shape = barShape
                    clip = false
                    ambientShadowColor = shadowColor.copy(alpha = if (isDarkTheme) 0.30f else 0.10f)
                    spotShadowColor = shadowColor.copy(alpha = if (isDarkTheme) 0.40f else 0.16f)
                }
            }.clip(barShape).background(containerColor).then(
                if (floating) Modifier.drawBehind {
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)),
                        size = Size(size.width, size.height * 0.5f))
                }.border(1.dp, Color.White.copy(alpha = 0.12f), barShape) else Modifier
            ).padding(bottom = insetInBar).padding(NAV_PADDING),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val current = index == selectedIndex
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight().padding(1.dp).then(
                        if (current) Modifier.clip(slotShape).background(selectedSlot).drawBehind {
                            if (liquidGlass.isGlass) {
                                drawRect(Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = if (isDarkTheme) 0.16f else 0.95f),
                                    1f to Color.Transparent), size = Size(size.width, size.height * 0.4f))
                                drawRect(
                                    color = if (isDarkTheme) Color.White.copy(alpha = 0.28f)
                                    else Color(0xFF9AA0AE).copy(alpha = 0.85f),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
                            }
                        } else Modifier
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    DockTab(tab, labels[index], labelStyle, current, clickable = interactive,
                        accessible = interactive, tint = null, onTap = { tapState.value(index) },
                        modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun DockTab(
    tab: MainTab,
    label: String,
    labelStyle: TextStyle,
    selected: Boolean,
    clickable: Boolean,
    accessible: Boolean,
    tint: Color?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scaleProvider = LocalLiquidTabScale.current
    val scheme = MaterialTheme.colorScheme
    val glyphColor = tint ?: if (selected) scheme.primary else scheme.onSurfaceVariant
    Column(
        modifier = modifier.clip(NAV_STADIUM).then(
            if (clickable) Modifier.clickable(interactionSource = null, indication = null,
                role = Role.Tab, onClick = onTap) else Modifier
        ).semantics(mergeDescendants = true) {
            role = Role.Tab
            this.selected = selected
            if (accessible && !clickable) onClick(label = label) { onTap(); true }
            else if (!accessible) invisibleToUser()
        }.graphicsLayer { val scale = scaleProvider(); scaleX = scale; scaleY = scale }
            .padding(bottom = NAV_CONTENT_LIFT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NAV_LABEL_GAP, Alignment.CenterVertically)
    ) {
        Icon(painter = painterResource(tab.iconRes), contentDescription = null, tint = glyphColor,
            modifier = Modifier.size(NAV_ICON_SIZE))
        Text(text = label, color = scheme.onSurfaceVariant, style = labelStyle,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = NAV_LABEL_INSET))
    }
}
