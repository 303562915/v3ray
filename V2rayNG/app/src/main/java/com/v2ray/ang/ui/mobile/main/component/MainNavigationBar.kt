package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.FlSurfaceLevel
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.LocalTextScale
import com.v2ray.ang.ui.mobile.compose.colorOf
import com.v2ray.ang.ui.mobile.compose.glass.DampedDragAnimation
import com.v2ray.ang.ui.mobile.compose.glass.InteractiveHighlight
import kotlinx.coroutines.launch
import kotlin.math.abs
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

// Geometry of the dock: a 62 dp bar, 4 dp of inner padding, a 21 dp side margin, an 8 dp band above
// the bar for its drop shadow, a 26 dp glyph over a 10 sp label, and a selection pill exactly one
// slot wide. The bar and pill numbers are the reference liquid-glass bar's own
// (Kyant0/AndroidLiquidGlass, `LiquidBottomTabs`); the rest are this app's and stay as they were.
private val NAV_HEIGHT = 62.dp
private val NAV_PADDING = 4.dp
private val NAV_EDGE_MARGIN = 21.dp
private val NAV_SHADOW_ROOM = 8.dp
private val NAV_ICON_SIZE = 28.dp
private val NAV_LABEL_SIZE = 10.sp
private val NAV_LABEL_LINE = 14.5.sp
private val NAV_LABEL_GAP = 2.dp
private val NAV_LABEL_INSET = 2.dp
private const val NAV_MAX_ITEM_EXTENT = 86f
private const val NAV_FULL_WIDTH_COUNT = 5
private const val NAV_MIN_LABEL_SCALE = 0.9f

/** How far the whole panel slides when a drag is pulled past either end, in dp. */
private const val NAV_PANEL_SLIDE = 4f

/** Press growth of the bar, and how far the destinations swell while it is held. */
private const val NAV_PRESS_GROWTH = 16f
private const val NAV_PRESSED_SCALE = 78f / 56f
private const val NAV_TAB_PRESS_SCALE = 1.2f

/**
 * Travel, in dp, below which a press on the glass pill counts as a tap rather than a drag. Only the
 * double-tap clock needs the distinction: a drag that happens to end back on the current slot must
 * not arm the reselect timer.
 */
private const val NAV_TAP_SLOP_DP = 4f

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
 * The floating glass bar over the page: one capsule of liquid glass whose selection is *itself* a
 * piece of glass that springs between destinations, follows a dragged finger across the bar, and
 * lifts the glyph under it.
 *
 * This is the reference dock from [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
 * (`LiquidBottomTabs`, tag 2.0.2 — the same release this app already depends on as
 * `io.github.kyant0:backdrop`), so the effect costs no new dependency. Its defining move is that the
 * selection pill samples two backdrops at once: the page behind the bar, and a hidden, tinted copy of
 * the destination row recorded through a private layer. That is why the row is composed twice here —
 * the pill refracts the *same* glyphs rather than a redrawn approximation, which is what makes the
 * icon under the finger look lifted instead of merely highlighted.
 *
 * Two configurations cannot sample a backdrop and keep this app's older, cheaper geometry instead:
 * the docked bar (full width, square corners, leaning on the screen edge) and the glass-off setting.
 * Both are drawn by [PlainDockLayout] as a solid surface with a plain slot behind the current tab.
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
    // 玻璃关掉时不要那套「镜头」：选中就是一块浅浅的底 + 主色图标，和系统/网页里的普通选中一样。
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

    // 有模糊可采样时底色必须压得低：0.5 这种 alpha 会把模糊层盖成一整块实色，看着跟关掉玻璃
    // 没区别——「液态玻璃不出来」最常见的就是这个原因。
    val surface = FlSurfaceLevel.floatingOf(colors).colorOf(colors)
    val containerColor = when {
        plainSelection -> surface
        !floating -> surface.copy(alpha = 0.94f)
        else -> surface.copy(alpha = liquidGlass.tintAlpha(dark = isDarkTheme))
    }
    val barShape: Shape = if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM
    val shadowColor = if (isDarkTheme) Color.Black else Color(0x33000000)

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

/** A stored glass level's surface opacity, keyed the way the settings page describes it. */
private fun LiquidGlass.tintAlpha(dark: Boolean): Float = when (this) {
    LiquidGlass.NONE -> 1f
    LiquidGlass.STANDARD -> if (dark) 0.30f else 0.34f
    LiquidGlass.ULTRA -> if (dark) 0.18f else 0.22f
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
    val animationScope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme

    // A private layer holding the tinted destination row. The pill's lens samples it, so what shows
    // inside the pill is the *same* glyphs the row draws, refracted rather than redrawn.
    val tabsBackdrop = rememberLayerBackdrop()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val barWidthPx = constraints.maxWidth.toFloat()
        val innerPadPx = with(density) { NAV_PADDING.toPx() }
        val contentWidthPx = (barWidthPx - innerPadPx * 2f).coerceAtLeast(1f)
        val tabWidthPx = (contentWidthPx / tabsCount).coerceAtLeast(1f)

        // The panel slides a few dp when a drag is pulled past either end, and comes back on release.
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, barWidthPx) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / barWidthPx).fastCoerceIn(-1f, 1f)
                with(density) {
                    NAV_PANEL_SLIDE.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        // Read through state so a width change (rotation, split screen) reaches the drag lambdas
        // without rebuilding the animation and losing the pill mid-flight.
        val widthState = rememberUpdatedState(tabWidthPx)
        val contentState = rememberUpdatedState(contentWidthPx)
        val innerPadState = rememberUpdatedState(innerPadPx)
        val ltrState = rememberUpdatedState(ltr)
        val tapState = rememberUpdatedState(onTap)
        val selectState = rememberUpdatedState(onSelect)
        val downX = remember { floatArrayOf(0f) }
        val travel = remember { floatArrayOf(0f) }
        // The slot under the finger, kept outside the animation: the release may land before the
        // last snap coroutine has run, and rounding the animated value then would read one frame
        // stale.
        val lastSlot = remember { floatArrayOf(selectedIndex.toFloat()) }
        val lastTickSlot = remember { intArrayOf(selectedIndex) }
        val haptics = LocalHapticFeedback.current
        val tapSlopPx = with(density) { NAV_TAP_SLOP_DP.dp.toPx() }
        val lastIndex = tabsCount - 1

        // The finger's x maps to the slot under it, continuously: the pill's left edge sits at
        // [value] slots, so a finger over the middle of slot n means value = n. RTL mirrors it.
        val valueAt: (Float) -> Float = { x ->
            val local = x - innerPadState.value
            val raw = if (ltrState.value) {
                local / widthState.value - 0.5f
            } else {
                (contentState.value - local) / widthState.value - 0.5f
            }
            raw.fastCoerceIn(0f, lastIndex.toFloat())
        }

        val dragAnimation = remember(animationScope, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedIndex.toFloat(),
                valueRange = 0f..lastIndex.toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = NAV_PRESSED_SCALE,
                onDragStarted = { down ->
                    downX[0] = down.x
                    travel[0] = 0f
                    lastSlot[0] = valueAt(down.x)
                    // A press lands the pill under the finger at once, the way the reference bar
                    // does; waiting for the release is what made the old bar feel like it ignored
                    // the press until a tap was completed.
                    snapValue(lastSlot[0])
                },
                onDrag = { position ->
                    travel[0] = maxOf(travel[0], abs(position.x - downX[0]))
                    lastSlot[0] = valueAt(position.x)
                    // One to one: the pill is under the finger on the same frame it moves.
                    snapValue(lastSlot[0])
                    // The reference dock ticks like a segmented control on every slot the finger
                    // crosses; without it the pill slides silently and reads as a lagging element.
                    val slot = lastSlot[0].fastRoundToInt().fastCoerceIn(0, lastIndex)
                    if (slot != lastTickSlot[0]) {
                        lastTickSlot[0] = slot
                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                    }
                    val local = position.x - innerPadState.value
                    animationScope.launch {
                        offsetAnimation.snapTo(local - local.coerceIn(0f, contentState.value))
                    }
                },
                onDragStopped = {
                    val targetIndex = lastSlot[0].fastRoundToInt().fastCoerceIn(0, lastIndex)
                    animateToValue(targetIndex.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                    // The slot the finger finished over is the one either way; only a press that
                    // never travelled is offered to the bar's double-tap clock.
                    if (travel[0] < tapSlopPx) {
                        tapState.value(targetIndex)
                    } else {
                        selectState.value(targetIndex)
                    }
                }
            )
        }

        // A selection made elsewhere slides the pill there. The first pass is skipped: the pill
        // already sits on the current destination, and animating to it would press the bar for
        // nothing every time this layout is composed.
        var selectionSeen by remember { mutableStateOf(false) }
        LaunchedEffect(selectedIndex) {
            if (selectionSeen) {
                dragAnimation.animateToValue(selectedIndex.toFloat())
            } else {
                selectionSeen = true
            }
        }

        val positionState = rememberUpdatedState(panelOffset)
        val highlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { surface: Size, _: Offset ->
                    // The pill itself is what follows the finger now, so the light sits at the
                    // pill's centre; the bar's padding is inside the surface, hence the inset.
                    val inset = innerPadState.value
                    val base = if (ltrState.value) {
                        inset + (dragAnimation.value + 0.5f) * widthState.value
                    } else {
                        surface.width - inset - (dragAnimation.value + 0.5f) * widthState.value
                    }
                    Offset(base + positionState.value, surface.height / 2f)
                }
            )
        }

        // The dock's own surface covers the whole bar — the capsule is as tall as the dock — and the
        // destinations are the only thing inset by [NAV_PADDING]. One pointer handler on this box
        // reads every press, whether it starts on a glyph or on the glass between them.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (interactive) highlight.gestureModifier else Modifier)
                .then(if (interactive) dragAnimation.modifier else Modifier)
        ) {
            // The pane of glass the destinations sit on, at the full dock height.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { NAV_STADIUM },
                        effects = {
                            vibrancy()
                            blur(glass.blur.toPx())
                            lens(glass.lens.toPx(), glass.lens.toPx())
                        },
                        layerBlock = {
                            val progress = dragAnimation.pressProgress
                            val grow = with(density) { NAV_PRESS_GROWTH.dp.toPx() } /
                                size.width.coerceAtLeast(1f)
                            val scale = 1f + grow * progress
                            scaleX = scale
                            scaleY = scale
                        },
                        highlight = { Highlight.Default },
                        shadow = {
                            Shadow(
                                color = shadowColor,
                                alpha = if (isDarkTheme) 0.42f else 0.20f
                            )
                        },
                        innerShadow = { InnerShadow(alpha = if (isDarkTheme) 0.16f else 0.08f) },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                    // The touch light is a radial gradient over the node's whole rect. Clipped to
                    // the capsule it stays a light *on* the glass; unclipped it bleeds past the
                    // rounded corners and reads as a halo floating outside the dock.
                    .clip(NAV_STADIUM)
                    .then(highlight.modifier)
            )

            // One padded box for the two rows and the pill, so they agree on where a slot starts and
            // how wide it is.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(NAV_PADDING)
            ) {
                // The visible row of destinations.
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationX = panelOffset },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEachIndexed { index, tab ->
                        DockTab(
                            tab = tab,
                            label = labels[index],
                            labelStyle = labelStyle,
                            slotWidthPx = tabWidthPx,
                            selected = index == selectedIndex,
                            // The bar's single pointer handler owns every press, so no destination
                            // takes a click of its own; accessibility keeps its action below.
                            clickable = false,
                            accessible = interactive,
                            tint = null,
                            onTap = { tapState.value(index) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }

                // The invisible, tinted copy of the row that the pill refracts. `alpha(0)` keeps it
                // out of the frame; the private layer still records it, which is the entire point.
                CompositionLocalProvider(
                    LocalLiquidTabScale provides {
                        1f + (NAV_TAB_PRESS_SCALE - 1f) * dragAnimation.pressProgress
                    }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .clearAndSetSemantics {}
                            .alpha(0f)
                            .layerBackdrop(tabsBackdrop)
                            .graphicsLayer { translationX = panelOffset }
                            .drawBackdrop(
                                backdrop = backdrop,
                                shape = { NAV_STADIUM },
                                effects = {
                                    val progress = dragAnimation.pressProgress
                                    vibrancy()
                                    blur(glass.blur.toPx())
                                    lens(glass.lens.toPx() * progress, glass.lens.toPx() * progress)
                                },
                                highlight = {
                                    Highlight.Default.copy(alpha = dragAnimation.pressProgress)
                                },
                                onDrawSurface = { drawRect(containerColor) }
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            DockTab(
                                tab = tab,
                                label = labels[index],
                                labelStyle = labelStyle,
                                slotWidthPx = tabWidthPx,
                                selected = index == selectedIndex,
                                clickable = false,
                                accessible = false,
                                tint = scheme.primary,
                                onTap = {},
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }

                // The selection pill, drawn last: it samples the page and the tinted row together.
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = if (ltrState.value) {
                                dragAnimation.value * tabWidthPx + panelOffset
                            } else {
                                // Mirror against the content width, not the pill's own width: the
                                // pill is one slot wide and its origin is its left edge, so the
                                // offset that puts it over slot n in RTL is measured from the
                                // content's right end.
                                contentState.value -
                                    (dragAnimation.value + 1f) * tabWidthPx + panelOffset
                            }
                        }
                        .drawBackdrop(
                            backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                            shape = { NAV_STADIUM },
                            effects = {
                                val progress = dragAnimation.pressProgress
                                lens(
                                    10.dp.toPx() * progress,
                                    14.dp.toPx() * progress,
                                    chromaticAberration = true
                                )
                            },
                            highlight = {
                                Highlight.Default.copy(alpha = dragAnimation.pressProgress)
                            },
                            shadow = {
                                Shadow(alpha = dragAnimation.pressProgress, color = shadowColor)
                            },
                            innerShadow = {
                                InnerShadow(
                                    radius = 8.dp * dragAnimation.pressProgress,
                                    alpha = dragAnimation.pressProgress
                                )
                            },
                            layerBlock = {
                                scaleX = dragAnimation.scaleX
                                scaleY = dragAnimation.scaleY
                                val velocity = dragAnimation.velocity / 10f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                // At rest the pill is a faint tint; under the finger it clears out
                                // so the refraction shows the glyph instead of a grey plate.
                                val progress = dragAnimation.pressProgress
                                drawRect(
                                    if (isDarkTheme) Color.White.copy(alpha = 0.10f)
                                    else Color.Black.copy(alpha = 0.08f),
                                    alpha = 1f - progress
                                )
                            }
                        )
                        .fillMaxHeight()
                        .fillMaxWidth(1f / tabsCount)
                )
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
    val density = LocalDensity.current
    val slotShape: Shape = if (floating) NAV_STADIUM else RoundedCornerShape(percent = 34)
    val tapState = rememberUpdatedState(onTap)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val slotWidthPx = ((constraints.maxWidth.toFloat() - with(density) {
            (NAV_PADDING * 2).toPx()
        }) / tabs.size).coerceAtLeast(1f)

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
                                Modifier.clip(slotShape).background(scheme.secondaryContainer)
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
                        slotWidthPx = slotWidthPx,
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
 * One destination: the glyph over its label, tinted by the theme and scaled while the bar is held.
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
    /** The slot this destination is drawn in, in pixels: a label shrinks to it instead of clipping. */
    slotWidthPx: Float,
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
    val glyphColor = tint ?: if (selected) scheme.primary else scheme.onSurfaceVariant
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
            },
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
            slotWidthPx = slotWidthPx,
        )
    }
}

/**
 * A destination label, shrunk to its slot rather than cut off: four slots leave each one fairly
 * narrow in the longer translations.
 */
@Composable
private fun DockLabel(
    text: String,
    style: TextStyle,
    color: Color,
    slotWidthPx: Float,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val widest = remember(text, style, measurer) {
        measurer.measure(AnnotatedString(text), style, maxLines = 1).size.width.toFloat()
    }
    // The room a label is measured against: its slot, minus the inset it is drawn inside.
    val insetPx = with(density) { NAV_LABEL_INSET.toPx() }
    val room = (slotWidthPx - insetPx * 2f).coerceAtLeast(1f)
    val scale = when {
        widest <= room || widest <= 0f -> 1f
        else -> maxOf(room / widest, NAV_MIN_LABEL_SCALE)
    }
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = NAV_LABEL_INSET),
        color = color,
        style = style.copy(fontSize = style.fontSize * scale),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}
