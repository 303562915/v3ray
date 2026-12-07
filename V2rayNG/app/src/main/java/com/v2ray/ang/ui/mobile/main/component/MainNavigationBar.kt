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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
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

/**
 * Bottom navigation destinations, modelled on FlClash's and Bettbox's mobile bars.
 *
 * The declaration order is the bar order, and it follows Bettbox's own bar: dashboard, proxies,
 * profiles, tools. The two data tabs therefore take Bettbox's names and glyphs too — an explore
 * compass for proxies, a shared folder for profiles. The first tab is a dashboard screen rather
 * than a home screen (connection state, routing map, per-app policies), so it takes a layout glyph.
 */
enum class MainTab(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Home(R.drawable.ic_dashboard_24dp, R.string.menu_home),
    Nodes(R.drawable.ic_explore_24dp, R.string.tab_proxies),
    Subscriptions(R.drawable.ic_folder_shared_24dp, R.string.tab_profiles),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
}

// Geometry of the dock, taken from the reference implementation it copies (FlClash's
// `NavigationDock`, whose layout lives in its `prism_ui` package): a 62 dp bar, 4 dp of inner
// padding, a 21 dp side margin, an 8 dp band above the bar for its drop shadow, a 28 dp glyph over
// a 10 sp / 12 sp label, and a selection lens that is *wider* than a cell and overlaps its
// neighbours. Cell widths are set out from the measured labels rather than by equal weights, which
// is why the bar needs the layout maths below instead of a plain `Row` of `weight(1f)` slots.
private val NAV_HEIGHT = 62.dp
private val NAV_PADDING = 4.dp
private val NAV_EDGE_MARGIN = 21.dp
private val NAV_SHADOW_ROOM = 8.dp
private val NAV_ICON_SIZE = 28.dp
private val NAV_LABEL_SIZE = 10.sp
private val NAV_LABEL_LINE = 12.sp
private val NAV_LABEL_GAP = 1.dp
private val NAV_LABEL_INSET = 2.dp

/** The 1 dp the reference lifts a destination's glyph and label off its cell's centre line. */
private val NAV_CONTENT_LIFT = 1.dp
private const val NAV_MAX_ITEM_EXTENT = 86f
private const val NAV_FULL_WIDTH_COUNT = 5
private const val NAV_MIN_LABEL_SCALE = 0.9f

// The reference's `_minCell`, `_titleRoom`, `_crowdedOverlap` and `_minFourLens`: a cell never gets
// narrower than 54 dp, each label wants 12 dp of room beside it, crowded cells overlap their lenses
// by 8.25 dp, and four short titles never rest below a 94 dp lens.
private val NAV_MIN_CELL = 54.dp
private val NAV_TITLE_ROOM = 12.dp
private const val NAV_CROWDED_OVERLAP = 8.25f
private const val NAV_MIN_FOUR_LENS = 94f

/** How much a lifted lens grows on each axis, in dp: the reference's `_lensGrowth * 2`. */
private const val NAV_LENS_GROWTH = 8f



/**
 * How the reference dock sets out its destinations: cells tile the bar inside [insetPx], each cell
 * keeps its own width, and the selection lens centred on a cell is usually *wider* than that cell so
 * neighbouring lenses overlap. Ported from `prism_ui`'s `_DockLayout`; all values are pixels.
 */
private class DockMetrics(
    val insetPx: Float,
    val cellsPx: FloatArray,
    val lensesPx: FloatArray,
) {
    /** The centre of every cell, measured from the bar's inner start edge. */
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

    /** Where a continuous [position] in destination units falls, in pixels from the inner edge. */
    fun centerAt(position: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        if (last < 1) return centersPx[0] + position * pitchAt(0f)
        val index = floor(position).toInt().coerceIn(0, last - 1)
        return centersPx[index] + (position - index) * pitchAt(position)
    }

    /** The lens width at a continuous [position], interpolated between two destinations. */
    fun lensAt(position: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        val clamped = position.coerceIn(0f, last.toFloat())
        val index = floor(clamped).toInt()
        if (index >= last) return lensesPx[last]
        val fraction = clamped - index
        return lensesPx[index] + (lensesPx[index + 1] - lensesPx[index]) * fraction
    }

    /** The destination [dx] pixels from the inner edge lies over, in destination units. */
    fun positionOf(dx: Float): Float {
        if (cellsPx.isEmpty()) return 0f
        var index = 0
        while (index < last - 1 && dx > centersPx[index + 1]) index++
        return index + (dx - centersPx[index]) / pitchAt(index.toFloat())
    }

    /** The destination whose cell holds [dx], the reference's `indexAt`. */
    fun indexAt(dx: Float): Int {
        var end = insetPx
        for (index in 0 until last) {
            end += cellsPx[index]
            if (dx < end) return index
        }
        return max(last, 0)
    }
}

/**
 * The reference's rubber band: [overshoot] past an end is damped so it approaches [limit] and never
 * passes it. Used both for the lens leaving the bar and for the bar leaning into a pull.
 */
private fun rubberBand(overshoot: Float, limit: Float): Float {
    if (limit <= 0f) return 0f
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * sign(overshoot)
}

/** The reference's `_saturate`: a soft clamp from 0 for positive inputs, from 0 for negative ones. */
private fun saturate(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

/**
 * The reference dock's cell and lens spread for [titleWidthsPx] across [spanPx] (the bar minus its
 * 4 dp padding on each side), ported from `prism_ui`'s `_dockLayout`: three destinations or fewer
 * split the span evenly; more of them are set out from their titles once there is room, and take the
 * crowded overlap until there is.
 */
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

    val widest = titleWidthsPx.max()
    val rooms = FloatArray(count) { index -> max(minCell, titleWidthsPx[index] + titleRoom) }
    val shortTitles = widest + titleRoom <= minCell
    // The reference's `_fourSpread` / `_fiveSpread`.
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
    if (spanPx < wanted + slack) {
        return titledMetrics(spanPx, rooms, NAV_CROWDED_OVERLAP, cellFloor)
    }
    var lens = max((spanPx + rest * (count - 1)) / count, widest + reach)
    if ((lens * count - spanPx) / (count - 1) > most) {
        return titledMetrics(spanPx, rooms, loose, cellFloor)
    }
    if (count == 4 && shortTitles) {
        lens = max(lens, with(density) { NAV_MIN_FOUR_LENS.dp.toPx() })
    }
    return evenMetrics(spanPx, count, lens)
}

/** Lenses of one width, overlapping by however much their count needs to tile [spanPx]. */
private fun evenMetrics(spanPx: Float, count: Int, lens: Float): DockMetrics {
    if (count <= 1) {
        return DockMetrics(
            insetPx = 0f,
            cellsPx = floatArrayOf(spanPx),
            lensesPx = floatArrayOf(spanPx)
        )
    }
    val overlap = (lens * count - spanPx) / (count - 1)
    return DockMetrics(
        insetPx = overlap / 2f,
        cellsPx = FloatArray(count) { max(lens - overlap, 0f) },
        lensesPx = FloatArray(count) { lens }
    )
}

/** Cells in proportion to their titles' rooms when they fit, each lens overflowing by [overlap]. */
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
    return DockMetrics(
        insetPx = overlap / 2f,
        cellsPx = cells,
        lensesPx = FloatArray(cells.size) { index -> cells[index] + overlap }
    )
}

/**
 * Takes the same amount off every cell to fit [room], as the reference does, but never so much that
 * a cell could not hold its glyph ([cellFloorPx] = the icon plus the label insets).
 */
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

/**
 * The same colour at another HCT tone, which is what the reference asks of its scheme when it marks
 * the selection (secondary at tone 90 in the light scheme, tone 4 in the dark one) and lifts its
 * dark glass tint seven tones.
 *
 * HCT's tone is CIE L*, and its hue and chroma are close enough to CIE Lab's a/b at these tones that
 * re-toning in Lab keeps the reference's hue and chroma where a plain blend toward white would wash
 * them out. That is the difference between the reference's pale-blue platter and a near-white one.
 */
private fun Color.atTone(tone: Float): Color {
    val (_, a, b) = toLab()
    return fromLab(tone.coerceIn(0f, 100f), a, b)
}

/** The colour's own tone, so a tone shift can start from it. */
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
    val z = (0.0193339f * r + 0.1191920f * g + 0.9503041f * bl) / 1.08883f

    fun f(t: Float): Float =
        if (t > 0.008856f) cbrt(t) else (903.2963f * t + 16f) / 116f

    val fx = f(x)
    val fy = f(y)
    val fz = f(z)
    return Triple(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
}

private fun fromLab(l: Float, a: Float, b: Float): Color {
    val fy = (l + 16f) / 116f
    val fx = fy + a / 500f
    val fz = fy - b / 200f

    fun inverse(f: Float): Float =
        if (f * f * f > 0.008856f) f * f * f else (116f * f - 16f) / 903.2963f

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

/** How far a full press grows the bar: 16 dp of its width, never more than a quarter of it. */
private const val NAV_PRESS_GROWTH = 16f

/** The reference magnifies the row under a lifted lens by 16 %. */
private const val NAV_TAB_PRESS_SCALE = 1.16f

// The reference's springs, through `SpringDescription`: the lens chases the finger stiffly, flies
// to a destination on a tap, the bar swells on a softer spring, and the jelly is slow and loose.
private const val NAV_FOLLOW_STIFFNESS = 1024f
private const val NAV_FOLLOW_RATIO = 0.9f
private const val NAV_TRAVEL_STIFFNESS = 260f
private const val NAV_TRAVEL_RATIO = 0.72f
private const val NAV_SWELL_STIFFNESS = 311f
private const val NAV_SWELL_RATIO = 0.593f
private const val NAV_LIFT_STIFFNESS = 420f
private const val NAV_TRACK_STIFFNESS = 2000f

/** The lens rides a tap lift until it has risen and arrived, then drops on the lift spring. */
private const val NAV_LIFT_SNAP = 0.975f
private const val NAV_LIFT_RELEASE = 0.04f

/** Touch light: a 6 % light that fades in over 100 ms and out over 500 ms, reaching 28 dp. */
private const val NAV_GLOW_PEAK = 0.06f
private const val NAV_GLOW_REACH_DP = 28f
private const val NAV_GLOW_IN_STIFFNESS = 4000f
private const val NAV_GLOW_OUT_STIFFNESS = 160f

/** Past either end the lens may leave the bar by up to 0.35 of a destination. */
private const val NAV_OVERDRAG = 0.35f

/** The bar itself stretches by at most 7/32 of its short side when a drag pulls past an end. */
private const val NAV_PULL_LIMIT = 7f / 32f

// The jelly: a fast lens stretches sideways and squashes vertically; a hard stop squashes it.
private const val NAV_JELLY_STRETCH = 0.2f
private const val NAV_JELLY_SQUASH = 0.15f
private const val NAV_JELLY_ASPECT = 1.4f
private const val NAV_JELLY_SPEED = 3f
private const val NAV_JELLY_BRAKE = 25f

/**
 * Window for the second tap on the destination that is already current. The reference bar has no
 * such gesture; this keeps the contract this app's bar has always had — tap the current tab again
 * and its page scrolls back to the top.
 */
private const val NAV_DOUBLE_TAP_MS = 300L

/** A pill: the bar and its selection both round to half their shortest side. */
private val NAV_STADIUM: Shape = Capsule()

/** 停靠形态贴底，方角。 */
private val NAV_DOCKED_SHAPE: Shape = RoundedCornerShape(0.dp)

/**
 * Backdrop effects are RenderEffect based, which Android only offers from API 31 on. Below that the
 * bar keeps a solid surface instead of drawing a sharp copy of the page under the glass.
 */
internal fun isGlassBackdropSupported(): Boolean =
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/**
 * Scales the destinations while the bar is held, the way the reference bar swells its tabs.
 * A lambda rather than a float so the read happens inside each destination's graphics layer.
 */
internal val LocalLiquidTabScale = staticCompositionLocalOf { { 1f } }

/**
 * The floating glass bar over the page, built to the reference app's look (FlClash's
 * `NavigationDock`, whose dock and glass live in its `prism_ui` package): one capsule of milky,
 * saturated glass; the current destination marked by a platter in the secondary hue *under* it; and,
 * while a destination is held, a clear lens that refracts the row and magnifies it by 16 %.
 *
 * The lens is the piece that makes the effect read as liquid glass rather than a tinted box: it
 * samples two backdrops at once — the page behind the bar and a hidden, tinted copy of the
 * destination row recorded through a private layer — so the glyph under the finger is the *same*
 * glyph, bent, not a redrawn approximation. The row is therefore composed twice below.
 *
 * Two configurations cannot sample a backdrop and keep the app's plain geometry instead: the docked
 * bar (full width, square corners, leaning on the screen edge) and the glass-off setting. Both are
 * drawn by [PlainDockLayout] as a solid surface with a plain slot behind the current tab.
 */
@Composable
fun MainNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    backdrop: LayerBackdrop?,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    /** A second tap on the destination that is already current: pages scroll back to the top. */
    onTabReselected: (MainTab) -> Unit = {},
    /**
     * Whether a press can land on the dock. The host slides it out of the window on scroll, which
     * alone is enough on paper — nothing outside the window is hit tested — but the slide takes a
     * couple of hundred milliseconds, and a tap meant for the page must not be eaten while the dock
     * is on its way out or back. False takes the dock out of both touch and accessibility.
     */
    interactive: Boolean = true,
    /** The capsule that floats over the page, or the bar that leans on its bottom edge. */
    dockStyle: DockStyle = DockStyle.FLOATING,
    /** How much glass the floating bar draws, and with which radii. */
    liquidGlass: LiquidGlass = LiquidGlass.STANDARD,
) {
    val isDarkTheme = LocalDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current

    // A docked bar belongs to the page instead of hovering over it: it takes no margin and no
    // shadow, and it never samples the backdrop.
    val docked = dockStyle == DockStyle.DOCKED
    val floating = !docked
    // 玻璃关掉时不要那套「镜头」：选中就是参考实现那块浅色圆底，图标保持中性色，和系统里普通选中一样。
    val plainSelection = !liquidGlass.isGlass
    // 背后那层能不能采样：跟参考实现一样只看「玻璃开着 + 宿主给了句柄 + 悬浮」，不看 API ——
    // 低版本上库自己会跳过 RenderEffect，画面退化成「没糊的副本 + 底色」，那正是参考的样子。
    // 停靠形态不采样：全宽 + 方角的 backdrop 是最少验证的一条路径。
    val glassOn = !plainSelection && glassEnabled && backdrop != null && floating

    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barBottomMargin = if (floating) maxOf(NAV_EDGE_MARGIN, bottomInset) else 0.dp
    // 停靠时条内让出系统导航栏的高度，图标与文字不会被那一条压住。
    val insetInBar = if (floating) 0.dp else bottomInset

    // The bar grows with the label's line so a larger system font is not clipped; the app's own
    // text scale counts too, because the label is sized here rather than through the typography table.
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

    // The tint over the frost is the reference's own: a near-white pane at 57.6 % in the light
    // scheme (prism_ui `LiquidGlassStyle.pill`, 0x93F4F4F4) and a surface colour lifted seven tone
    // steps at 48 % in the dark one. It is deliberately a *thick* pane — the milkiness is what makes
    // the dock read as one piece of glass instead of a window cut into the page.
    val surface = FlSurfaceLevel.floatingOf(colors).colorOf(colors)
    val darkGlassTint = colors.surfaceContainer.let { card ->
        card.atTone(card.toneOf() + 7f)
    }
    val containerColor = when {
        plainSelection -> surface
        !floating -> surface.copy(alpha = 0.94f)
        isDarkTheme -> darkGlassTint.copy(alpha = liquidGlass.tintAlphaDark)
        else -> Color(0xFFF4F4F4).copy(alpha = liquidGlass.tintAlphaLight)
    }
    val barShape: Shape = if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM
    // Compose's M3 scheme has no `shadow` role (Flutter's has); the reference resolves to black.
    val shadowColor = Color.Black

    // Kept current so the pointer handlers below always call the latest lambdas without being torn
    // down and rebuilt when the host recomposes.
    val selectState = rememberUpdatedState(onTabSelected)
    val reselectState = rememberUpdatedState(onTabReselected)
    val tabsState = rememberUpdatedState(tabs)
    val currentState = rememberUpdatedState(selectedIndex)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Below five destinations the dock stops growing and centres itself, as FlClash's does;
        // a docked bar always spans the screen.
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
            val select: (Int) -> Unit = { index ->
                tabsState.value.getOrNull(index)?.let(selectState.value)
            }
            val reselect: (Int) -> Unit = { index ->
                tabsState.value.getOrNull(index)?.let(reselectState.value)
            }
            // One double-tap clock for the whole bar, so the glass pill and the plain slots agree on
            // what "a second tap on the current tab" means. `tap` is the entry point for a press that
            // was a tap; `select` is the one for a drag that landed on a slot, which must never arm
            // the clock.
            val lastTapAt = remember { longArrayOf(0L) }
            val tap: (Int) -> Unit = { index ->
                // Only a tap on the destination already showing can be a reselect; a tap anywhere
                // else is an ordinary selection and clears the clock.
                if (index != currentState.value) {
                    lastTapAt[0] = 0L
                    select(index)
                } else {
                    val now = android.os.SystemClock.uptimeMillis()
                    val previous = lastTapAt[0]
                    if (previous != 0L && now - previous <= NAV_DOUBLE_TAP_MS) {
                        lastTapAt[0] = 0L
                        reselect(index)
                    } else {
                        lastTapAt[0] = now
                    }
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
                    shadowColor = shadowColor,
                    isDarkTheme = isDarkTheme,
                    interactive = interactive,
                    onTap = tap,
                    onSelect = select,
                )
            } else {
                PlainDockLayout(
                    tabs = tabs,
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

/**
 * The reference bar: one capsule of glass with a selection pill that samples the page *and* the
 * destinations layered inside it.
 *
 * The pill is drawn last so it sits above the glyphs, and it samples
 * [rememberCombinedBackdrop] of the host's page layer and a private layer holding a tinted,
 * invisible copy of the same row. That second layer is what the lens refracts — it is the whole
 * reason the row is composed twice below.
 *
 * All presses are read by one raw pointer handler on the content box rather than by per-destination
 * clickables. The pill overlaps the current slot, and two handlers over the same pixels would each
 * see the same tap: the double-tap window would then count one tap twice. One handler also lets the
 * pill start travelling on touch-down and follow a finger dragged across the whole bar, which is
 * what the reference bar does.
 */
@Composable
private fun GlassDockLayout(
    tabs: List<MainTab>,
    labels: List<String>,
    labelStyle: TextStyle,
    selectedIndex: Int,
    backdrop: Backdrop,
    glass: LiquidGlass,
    containerColor: Color,
    shadowColor: Color,
    isDarkTheme: Boolean,
    interactive: Boolean,
    /** A press that was a tap: the bar decides there whether it selects or reselects. */
    onTap: (Int) -> Unit,
    /** A drag that landed on a destination; it never arms the double-tap clock. */
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val tabsCount = tabs.size
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    // The reference's selection platter: the secondary hue at tone 90 (light) or tone 4 (dark).
    val platterColor = remember(scheme.secondary, isDarkTheme) {
        scheme.secondary.atTone(if (isDarkTheme) 4f else 90f).copy(alpha = 0.85f)
    }

    // A private layer holding the tinted destination row. The pill's lens samples it, so what shows
    // inside the pill is the *same* glyphs the row draws, refracted rather than redrawn.
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val barWidthPx = constraints.maxWidth.toFloat()
        val innerPadPx = with(density) { NAV_PADDING.toPx() }
        val contentWidthPx = (barWidthPx - innerPadPx * 2f).coerceAtLeast(1f)

        // The row is set out from the labels, the way the reference dock does it: measure each label
        // once, hand the widths to the reference's own cell/lens maths, then shrink every label by
        // the single scale factor the tightest cell needs.
        val labelWidths = remember(labels, labelStyle) {
            labels.map { label ->
                measurer.measure(
                    AnnotatedString(label),
                    style = labelStyle,
                    maxLines = 1
                ).size.width.toFloat()
            }
        }
        val metrics = remember(contentWidthPx, labelWidths) {
            dockMetrics(contentWidthPx, labelWidths, density)
        }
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
        // The pill is laid out at the widest lens and scaled to the lens under the finger, so its
        // travel never recomposes the bar.
        val maxLensPx = remember(metrics) {
            metrics.lensesPx.maxOrNull()?.coerceAtLeast(1f) ?: 1f
        }
        val maxLensDp = with(density) { maxLensPx.toDp() }
        val innerHeightPx = (constraints.maxHeight - innerPadPx * 2f).coerceAtLeast(1f)

        // The panel slides a few dp when a drag is pulled past either end, and comes back on release.
        // Read through state so a width change (rotation, split screen) reaches the drag lambdas
        // without rebuilding the animation and losing the lens mid-flight.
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

        // One spring per axis of the reference's motion, and one frame loop driving them. The loop
        // parks on `wake` once every spring has settled, so a still bar costs nothing.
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
                    // Clamped at 1/60 so the semi-implicit integration stays stable on a slow
                    // frame; a clamped frame only slows the motion, it cannot blow it up.
                    val dt = if (lastFrame == 0L) {
                        1f / 60f
                    } else {
                        ((now - lastFrame) / 1_000_000_000f).coerceIn(1f / 240f, 1f / 60f)
                    }
                    lastFrame = now
                    // The jelly follows the lens's speed and its braking, not the finger.
                    val velocity = motion.lens.velocity
                    val braking = max(0f, -motion.lens.acceleration * sign(velocity))
                    motion.jelly.to(
                        NAV_JELLY_STRETCH * saturate(abs(velocity) / NAV_JELLY_SPEED) -
                            NAV_JELLY_SQUASH * saturate(braking / NAV_JELLY_BRAKE),
                        100f,
                        0.4f
                    )
                    motion.step(dt)
                    // The reference keeps the lens lifted until it has risen *and* arrived, then
                    // drops it; a tap is what makes the platter flash into glass.
                    if (dropping && pressedIndex < 0 && motion.lift.value >= NAV_LIFT_SNAP &&
                        abs(motion.lens.target - motion.lens.value) <= NAV_LIFT_RELEASE
                    ) {
                        dropping = false
                        motion.lift.to(0f, NAV_LIFT_STIFFNESS, 1f)
                    }
                }
            }
        }

        // The finger's x maps to the lens's position in destination units, continuously, through the
        // same cell centres the lenses rest on. Past either end the position is rubber-banded, as
        // the reference lets the lens lean out of the bar.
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
            metricsState.value.indexAt(metricsState.value.centerAt(position))
                .fastCoerceIn(0, lastIndex)
        }

        // One raw pointer handler for the whole bar: a press lifts the lens on its destination, a
        // drag past the touch slop hands the lens to the finger on the follow spring, and a release
        // carries it to the destination under the finger (or one past it on a flick).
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
                            val pitch = metricsState.value.pitchAt(motion.lens.target)
                                .coerceAtLeast(1f)
                            val direction = if (ltrState.value) 1f else -1f
                            val lead = velocityX / pitch * direction * 0.1f
                            (motion.lens.target + lead).roundToInt()
                                .coerceIn(pressed - 1, pressed + 1)
                                .coerceIn(0, lastIndex)
                        } else {
                            pressed
                        }
                        pressedIndex = -1
                        dragging = false
                        dropping = true
                        motion.lens.to(
                            (if (up) target else selectedState.value).toFloat(),
                            NAV_TRAVEL_STIFFNESS,
                            NAV_TRAVEL_RATIO
                        )
                        motion.swell.to(0f, NAV_SWELL_STIFFNESS, NAV_SWELL_RATIO)
                        motion.stretch.to(0f, NAV_TRACK_STIFFNESS, 1f)
                        motion.glow.to(0f, NAV_GLOW_OUT_STIFFNESS, 1f)
                        motion.glowSpread.to(1f, NAV_GLOW_OUT_STIFFNESS, 1f)
                        motion.wake()
                        if (up) {
                            if (wasDragging) selectState.value(target)
                            else tapState.value(target)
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
                        val overshoot = change.position.x -
                            change.position.x.coerceIn(0f, width)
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

        // A selection made elsewhere glides the lens there, with no lift. The first pass is
        // skipped: the lens already rests on the current destination.
        var selectionSeen by remember { mutableStateOf(false) }
        LaunchedEffect(selectedIndex) {
            if (selectionSeen) {
                if (pressedIndex < 0) {
                    motion.lens.to(
                        selectedIndex.toFloat(),
                        NAV_TRAVEL_STIFFNESS,
                        NAV_TRAVEL_RATIO
                    )
                    motion.wake()
                }
            } else {
                selectionSeen = true
            }
        }

        // The dock's own surface covers the whole bar — the capsule is as tall as the dock — and the
        // destinations are the only thing inset by [NAV_PADDING]. One pointer handler on this box
        // reads every press, whether it starts on a glyph or on the glass between them.
        //
        // The press swells and stretches the *whole* bar, destinations included, as the reference's
        // press transform does: growth is 16 dp of its width (capped at a quarter), and a pull past
        // either end leans the bar into that direction.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val width = size.width.coerceAtLeast(1f)
                    // growthOf(longestSide): `2 * 1/8`, capped so a small bar cannot grow more than
                    // 16 dp on each side.
                    val grow = min(
                        with(density) { NAV_PRESS_GROWTH.dp.toPx() } / width,
                        0.25f
                    )
                    val pull = motion.stretch.value
                    val scale = 1f + grow * motion.swell.value
                    scaleX = scale * (1f + abs(pull) / width * 0.5f)
                    scaleY = scale
                    translationX = pull
                }
                .then(if (interactive) gestureModifier else Modifier)
        ) {
            // The pane of glass. The reference does not frost it outright: its shader mixes 72 % of
            // the backdrop seen through a 15.6 dp haze with 28 % of the sharp page behind it, so the
            // dock stays a *window* with something readable under it. Two backdrop passes — the
            // sharp one, then the frosted one at the haze share — stand in for that two-slot sample,
            // and the tint and rim go on a third that draws no backdrop at all.
            Box(modifier = Modifier.fillMaxSize()) {
                // The reference's ultra tier keeps the sharp page under the frost; the standard
                // tier does not, and skips this pass entirely.
                if (glass.hazeShare < 1f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawBackdrop(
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
                // The frosted share: all of it in the standard tier, the reference's 72 % in ultra.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBackdrop(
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
                // The reference casts two shadows: a wide, soft one and a tight one under the bar.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { NAV_STADIUM },
                            effects = {},
                            onDrawBackdrop = {},
                            shadow = {
                                Shadow(
                                    radius = 3.dp,
                                    offset = DpOffset(0.dp, 1.dp),
                                    color = shadowColor,
                                    alpha = if (isDarkTheme) 0.12f else 0.04f
                                )
                            }
                        )
                )
                // The tint, the bright rim and the wide shadow — faint in the light scheme, three
                // times as strong in the dark one. No backdrop is sampled again.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { NAV_STADIUM },
                            effects = {},
                            onDrawBackdrop = {},
                            shadow = {
                                Shadow(
                                    radius = 24.dp,
                                    offset = DpOffset(0.dp, 8.dp),
                                    color = shadowColor,
                                    alpha = if (isDarkTheme) 0.24f else 0.08f
                                )
                            },
                            // The reference's pane has no inner shade: its depth is the rim and
                            // the drop shadow, so no InnerShadow here.
                            onDrawSurface = { drawRect(containerColor) },
                            onDrawFront = {
                                // The reference's rim (`_paintGlassBar`): white at 35 % at the
                                // top-left, 5 % through the middle, 17.5 % at the bottom-right,
                                // stroked 1.3 dp inside the capsule.
                                val stroke = 1.3.dp.toPx()
                                val inner = Size(
                                    (size.width - stroke).coerceAtLeast(1f),
                                    (size.height - stroke).coerceAtLeast(1f)
                                )
                                val densityScope = this
                                val path = Path()
                                path.addOutline(
                                    NAV_STADIUM.createOutline(inner, layoutDirection, densityScope)
                                )
                                translate(stroke / 2f, stroke / 2f) {
                                    drawPath(
                                        path = path,
                                        brush = Brush.linearGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.35f),
                                                Color.White.copy(alpha = 0.0525f),
                                                Color.White.copy(alpha = 0.175f)
                                            ),
                                            start = Offset.Zero,
                                            end = Offset(inner.width, inner.height)
                                        ),
                                        style = Stroke(width = stroke)
                                    )
                                }
                            }
                        )
                )
                // The touch light is a radial gradient over the node's whole rect. Clipped to the
                // capsule it stays a light *on* the glass; unclipped it bleeds past the rounded
                // corners and reads as a halo floating outside the dock. It sits over the tint and
                // under the destinations, as the reference's glow does.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(NAV_STADIUM)
                        .drawBehind {
                            val glow = motion.glow.value
                            if (glow > 0f) {
                                // `_glowPeak * glow * glow`: the light ramps in with the square of
                                // the glow spring, at 6 % of white.
                                val strength = NAV_GLOW_PEAK * glow * glow
                                val reach = with(density) { NAV_GLOW_REACH_DP.dp.toPx() } *
                                    (1f + 3f * motion.glowSpread.value)
                                drawRect(
                                    Brush.radialGradient(
                                        0f to Color.White.copy(alpha = strength),
                                        1f to Color.Transparent,
                                        center = Offset(
                                            glowX.floatValue.coerceIn(0f, size.width),
                                            glowY.floatValue.coerceIn(0f, size.height)
                                        ),
                                        radius = reach
                                    )
                                )
                            }
                        }
                )
            }

            // Everything inside the capsule is clipped to it: the lens grows past the padded row
            // while it is held, and the reference clips that growth at the bar instead of letting
            // it hang outside the glass.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(NAV_STADIUM)
            ) {
                // One padded box for the two rows and the lens, so they agree on where a cell starts
                // and how wide it is.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(NAV_PADDING)
                ) {
                    // The selection at rest: the reference's platter in the secondary hue at tone 90
                    // in the light scheme (tone 4 in the dark one), drawn *under* the destinations
                    // rather than washed over them, at 85 %. It fades out as a press turns it into
                    // the clear lens below.
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val value = motion.lens.value
                                val lens = metricsState.value.lensAt(value)
                                val center = metricsState.value.centerAt(value)
                                val jelly = motion.jelly.value
                                translationX = if (ltrState.value) {
                                    center - maxLensPx / 2f
                                } else {
                                    contentState.value - center - maxLensPx / 2f
                                }
                                scaleX = (lens / maxLensPx).coerceAtLeast(0.001f) *
                                    (1f + jelly)
                                scaleY = (1f - jelly * NAV_JELLY_ASPECT).coerceAtLeast(0.2f)
                                alpha = (1f - motion.lift.value).coerceIn(0f, 1f)
                            }
                            .width(maxLensDp)
                            .fillMaxHeight()
                            .clip(NAV_STADIUM)
                            .background(platterColor)
                    )

                    // The visible row of destinations, set out on the measured cells.
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = with(density) { metrics.insetPx.toDp() }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            DockTab(
                                tab = tab,
                                label = labels[index],
                                labelStyle = renderedLabelStyle,
                                selected = index == selectedIndex,
                                // The bar's single pointer handler owns every press, so no
                                // destination takes a click of its own; accessibility keeps its
                                // action below.
                                clickable = false,
                                accessible = interactive,
                                tint = null,
                                onTap = { tapState.value(index) },
                                modifier = Modifier
                                    .width(with(density) { metrics.cellsPx[index].toDp() })
                                    .fillMaxHeight(),
                            )
                        }
                    }

                    // The invisible, tinted copy of the row that the pill refracts. `alpha(0)` keeps
                    // it out of the frame; the private layer still records it, which is the entire
                    // point. It is magnified 16 % while the lens is lifted, so the glyph under the
                    // finger reads as raised rather than merely re-tinted.
                    CompositionLocalProvider(
                        LocalLiquidTabScale provides {
                            1f + (NAV_TAB_PRESS_SCALE - 1f) * motion.lift.value
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .clearAndSetSemantics {}
                                .alpha(0f)
                                .layerBackdrop(tabsBackdrop)
                                .padding(horizontal = with(density) { metrics.insetPx.toDp() })
                                .drawBackdrop(
                                    backdrop = backdrop,
                                    shape = { NAV_STADIUM },
                                    effects = {
                                        val progress = motion.lift.value
                                        colorControls(
                                            saturation = if (isDarkTheme) 1.925f else 2.1f
                                        )
                                        blur(glass.blur.toPx())
                                        lens(
                                            glass.lens.toPx() * progress,
                                            glass.lens.toPx() * progress
                                        )
                                    },
                                    highlight = {
                                        Highlight.Default.copy(
                                            alpha = motion.lift.value
                                        )
                                    },
                                    onDrawSurface = { drawRect(containerColor) }
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            tabs.forEachIndexed { index, tab ->
                                DockTab(
                                    tab = tab,
                                    label = labels[index],
                                    labelStyle = renderedLabelStyle,
                                    selected = index == selectedIndex,
                                    clickable = false,
                                    accessible = false,
                                    tint = scheme.primary,
                                    onTap = {},
                                    modifier = Modifier
                                        .width(with(density) { metrics.cellsPx[index].toDp() })
                                        .fillMaxHeight(),
                                )
                            }
                        }
                    }

                    // The lifted lens, drawn last: it samples the page and the tinted row together.
                    // At rest it is invisible — the platter above is the selection — and it appears
                    // as the press clears that platter away.
                    Box(
                        modifier = Modifier
                            .drawBackdrop(
                                backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                                shape = { NAV_STADIUM },
                                effects = {
                                    // The reference's lens is far subtler than the bar's: a 4.3 dp
                                    // refraction with a 5.5 dp bevel and a 6.5 dispersion, not a
                                    // bubble. Keep it small so the glyph reads through, bent only
                                    // at the rim.
                                    val progress = motion.lift.value
                                    lens(
                                        6.dp.toPx() * progress,
                                        6.dp.toPx() * progress,
                                        // The standard tier's `_standard` style drops the
                                        // reference's dispersion; ultra keeps it.
                                        chromaticAberration = glass.chromaticAberration
                                    )
                                },
                                highlight = {
                                    // `rimWidth: 1.1`, `rim: 0.6` on the reference's lens.
                                    Highlight(
                                        width = 1.1.dp,
                                        blurRadius = 0.55.dp,
                                        alpha = motion.lift.value * 0.6f
                                    )
                                },
                                shadow = {
                                    // `_lensShadows`: 5 dp of blur, 8 dp down, 5.5 % in the light
                                    // scheme and three times that in the dark one.
                                    Shadow(
                                        radius = 5.dp,
                                        offset = DpOffset(0.dp, 8.dp),
                                        alpha = motion.lift.value *
                                            (if (isDarkTheme) 0.165f else 0.055f),
                                        color = shadowColor
                                    )
                                },
                                innerShadow = null,
                                layerBlock = {
                                    val progress = motion.lift.value
                                    val value = motion.lens.value
                                    val lens = metricsState.value.lensAt(value)
                                    val center = metricsState.value.centerAt(value)
                                    val jelly = motion.jelly.value
                                    translationX = if (ltrState.value) {
                                        center - maxLensPx / 2f
                                    } else {
                                        contentState.value - center - maxLensPx / 2f
                                    }
                                    val growth =
                                        with(density) { (NAV_LENS_GROWTH * 2f).dp.toPx() } * progress
                                    scaleX = (lens + growth) / maxLensPx * (1f + jelly)
                                    scaleY = ((innerHeightPx + growth) / innerHeightPx) *
                                        (1f - jelly * NAV_JELLY_ASPECT).coerceAtLeast(0.2f)
                                    alpha = progress
                                }
                            )
                            .width(maxLensDp)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }
}

/**
 * The glass-off and docked bar: a solid surface with a plain rounded slot behind the current
 * destination. Nothing is sampled here — the docked bar spans the screen with square corners, and a
 * glass pill over that is the least exercised path in the backdrop library.
 */
@Composable
private fun PlainDockLayout(
    tabs: List<MainTab>,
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
    /** A completed tap on a destination; the bar decides there whether it selects or reselects. */
    onTap: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val slotShape: Shape = if (floating) NAV_STADIUM else RoundedCornerShape(percent = 34)
    val tapState = rememberUpdatedState(onTap)
    // The same platter the glass bar rests its selection on: tone 90 of the secondary hue in the
    // light scheme, tone 4 in the dark one, so switching the glass off does not change where the
    // selection sits or how strongly it reads.
    val selectedSlot = remember(scheme.secondary, isDarkTheme) {
        scheme.secondary.atTone(if (isDarkTheme) 4f else 90f)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (floating) {
                        shadowElevation = 10.dp.toPx()
                        shape = barShape
                        clip = false
                        ambientShadowColor =
                            shadowColor.copy(alpha = if (isDarkTheme) 0.30f else 0.10f)
                        spotShadowColor =
                            shadowColor.copy(alpha = if (isDarkTheme) 0.40f else 0.16f)
                    }
                }
                .clip(barShape)
                .background(containerColor)
                .then(
                    if (floating) {
                        Modifier
                            .drawBehind {
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)
                                    ),
                                    size = Size(size.width, size.height * 0.5f)
                                )
                            }
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.12f),
                                shape = barShape
                            )
                    } else {
                        Modifier
                    }
                )
                .padding(bottom = insetInBar)
                .padding(NAV_PADDING),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val current = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(1.dp)
                        .then(
                            if (current) {
                                Modifier.clip(slotShape).background(selectedSlot)
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    DockTab(
                        tab = tab,
                        label = labels[index],
                        labelStyle = labelStyle,
                        selected = current,
                        clickable = interactive,
                        accessible = interactive,
                        tint = null,
                        onTap = { tapState.value(index) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

/**
 * One destination: the glyph over its label, in the reference dock's neutral tone and scaled while
 * the bar is held.
 *
 * The visual is shared by both layouts; the press itself is not. The glass bar reads raw pointers on
 * its pill ([clickable] false there), the plain bar uses an ordinary click per slot. Both reach the
 * same callback through [onTap], which is also what an accessibility service invokes.
 */
@Composable
private fun DockTab(
    tab: MainTab,
    label: String,
    labelStyle: TextStyle,
    selected: Boolean,
    /** Whether this destination takes its own touch input. False when the pill owns the presses. */
    clickable: Boolean,
    /** Whether a press may reach this destination at all; false hides it from accessibility too. */
    accessible: Boolean,
    /** A fixed glyph colour for the invisible row the pill refracts; null follows the theme. */
    tint: Color?,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scaleProvider = LocalLiquidTabScale.current
    val scheme = MaterialTheme.colorScheme
    // Every destination carries the accent, selected or not: the selection is the platter behind
    // it, so the row keeps one colour and does not change tone as it is dragged across.
    val glyphColor = tint ?: scheme.primary
    Column(
        modifier = modifier
            .clip(NAV_STADIUM)
            .then(
                if (clickable) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Tab,
                        onClick = onTap
                    )
                } else {
                    Modifier
                }
            )
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                // `clickable` already publishes an onClick action; adding a second one here would
                // leave the node with two. Only the pill-owned slot, which is deliberately not
                // clickable, needs the action stated explicitly.
                if (accessible && !clickable) {
                    onClick(label = label) {
                        onTap()
                        true
                    }
                } else if (!accessible) {
                    // A dock on its way out of the window answers no accessibility action either:
                    // the tap that put it away belongs to the page, not to a hidden destination.
                    invisibleToUser()
                }
            }
            .graphicsLayer {
                val scale = scaleProvider()
                scaleX = scale
                scaleY = scale
            }
            // The reference lifts the glyph pair 1 dp above its cell's centre line.
            .padding(bottom = NAV_CONTENT_LIFT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NAV_LABEL_GAP, Alignment.CenterVertically)
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = null,
            tint = glyphColor,
            modifier = Modifier.size(NAV_ICON_SIZE)
        )
        DockLabel(
            text = label,
            style = labelStyle,
            color = glyphColor,
        )
    }
}

/**
 * A destination label. The scale that keeps the longest translation inside its cell is applied once
 * to the whole row by the layout, so the label itself only draws — no per-label measuring here.
 */
@Composable
private fun DockLabel(
    text: String,
    style: TextStyle,
    color: Color,
) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = NAV_LABEL_INSET),
        color = color,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}
