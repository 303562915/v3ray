package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.FlSurfaceLevel
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.LocalTextScale
import com.v2ray.ang.ui.mobile.compose.colorOf
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Bottom navigation destinations, modelled on FlClash's and Bettbox's mobile bars.
 *
 * The declaration order is the bar order, and it follows Bettbox's own bar: dashboard, proxies,
 * profiles, tools. The two data tabs therefore take Bettbox's names and glyphs too — an explore
 * compass for proxies, a shared folder for profiles, a house for the dashboard.
 */
enum class MainTab(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Home(R.drawable.ic_home_24dp, R.string.menu_home),
    Nodes(R.drawable.ic_explore_24dp, R.string.tab_proxies),
    Subscriptions(R.drawable.ic_folder_shared_24dp, R.string.tab_profiles),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
}

// Geometry of the dock FlClash draws on every mobile view: 62 dp bar, 4 dp inner padding, 21 dp
// side margin, 86 dp maximum slot, an 8 dp band above the bar for its drop shadow, a 28 dp glyph
// over a 10 sp label, and a lens that overhangs its slot by the inner padding.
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
private const val NAV_MIN_LENS_WIDTH = 84f
private const val NAV_FULL_WIDTH_COUNT = 5

/** A docked bar is the stock Material navigation bar: it leans on the bottom edge, 56 dp tall. */
private val NAV_DOCKED_HEIGHT = 56.dp

/** A docked bar still rounds its top corners, so it reads as a bar rather than a slab. */
private val NAV_DOCKED_SHAPE: Shape =
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)

/**
 * How far a label that does not fit its slot may shrink before it is cut off. The dock keeps every
 * label visible — an icon alone makes people guess which tab they are on — so a long translation
 * (Russian, Portuguese) is drawn smaller instead of being replaced by an ellipsis.
 */
private const val NAV_MIN_LABEL_SCALE = 0.9f

// The glass is a setting now: [LiquidGlass] owns the gaussian and lens radii, so the numbers the
// dock draws with and the numbers the settings page names cannot drift apart.

/** 玻璃亮边：1dp 的白色描边（unicanta 的底栏就这么画，比 FlClash 的 0.67dp 更明显）。 */
private val GLASS_HAIRLINE = 1.dp

/** 顶部半高的白色渐变，即 unicanta 的 `barHighlight`；标准/极致两档、深浅两套。 */
private const val GLASS_SHEEN_LIGHT = 0.10f
private const val GLASS_SHEEN_LIGHT_ULTRA = 0.16f
private const val GLASS_SHEEN_DARK = 0.06f
private const val GLASS_SHEEN_DARK_ULTRA = 0.10f

/** 亮边的 alpha，同样两档两套（unicanta 的 `barEdgeColor`）。 */
private const val GLASS_RIM_LIGHT = 0.55f
private const val GLASS_RIM_LIGHT_ULTRA = 0.75f
private const val GLASS_RIM_DARK = 0.18f
private const val GLASS_RIM_DARK_ULTRA = 0.28f

// Lens motion: 8 dp of growth on every side while it is lifted, and a stretch along the travel
// that reaches 20 % at three slots per second.
private const val NAV_LENS_GROWTH = 8f
private const val NAV_JELLY_STRETCH = 0.2f
private const val NAV_JELLY_SPEED = 3f
private const val NAV_JELLY_ASPECT = 1.4f
private const val NAV_OVERDRAG = 0.35f

// FlClash's springs, converted from their durations and bounces.
private val NAV_TRAVEL_SPRING = spring<Float>(dampingRatio = 0.85f, stiffness = 247f)
private val NAV_LIFT_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 632f)
private val NAV_PRESS_SPRING = spring<Float>(dampingRatio = 0.593f, stiffness = 311f)

/** A pill: the bar and its lens both round to half their shortest side. */
private val NAV_STADIUM: Shape = RoundedCornerShape(percent = 50)

/**
 * Backdrop effects are RenderEffect based, which Android only offers from API 31 on. Below that the
 * bar keeps a solid surface instead of drawing a sharp copy of the page under the glass.
 */
internal fun isGlassBackdropSupported(): Boolean =
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/** Where the destinations sit inside the bar, in pixels. */
private data class DockLayout(val pitch: Float, val lens: Float, val inset: Float)

/**
 * Spaces the destinations as the iOS tab bar does: the resting lens overhangs its slot by the
 * inner padding and never narrows below [minLens] pixels.
 */
private fun dockLayout(span: Float, count: Int, pad: Float, minLens: Float): DockLayout {
    if (count <= 1) {
        return DockLayout(pitch = span - pad * 2, lens = span, inset = pad)
    }
    val pitch = (span - pad * 2) / count
    if (pitch + pad * 2 >= minLens) {
        return DockLayout(pitch = pitch, lens = pitch + pad * 2, inset = pad)
    }
    val lens = minOf(minLens, span)
    val closed = (span - lens) / (count - 1)
    return DockLayout(pitch = closed, lens = lens, inset = (lens - closed) / 2)
}

/** The slot under [x], as a fraction: 0 at the first destination's centre. */
private fun dockPositionAt(x: Float, layout: DockLayout, lastIndex: Int): Float {
    val position = (x - layout.inset) / layout.pitch - 0.5f
    return when {
        position < 0f -> rubberBand(position, NAV_OVERDRAG)
        position > lastIndex -> lastIndex + rubberBand(position - lastIndex, NAV_OVERDRAG)
        else -> position
    }
}

private fun dockIndexAt(position: Float, lastIndex: Int): Int =
    position.roundToInt().coerceIn(0, lastIndex)

/** Pulls harder the further the finger goes, never past [limit]. */
private fun rubberBand(overshoot: Float, limit: Float): Float {
    val pull = 1f - 1f / (abs(overshoot) * 0.55f / limit + 1f)
    return limit * pull * sign(overshoot)
}

private fun saturate(value: Float): Float = 1f - 2f / (exp(2f * value) + 1f)

/** How far the lens stretches at its current speed, in fractions of its width. */
private fun lensStretch(lens: Animatable<Float, AnimationVector1D>, pitch: Float): Float {
    if (pitch <= 0f) {
        return 0f
    }
    return NAV_JELLY_STRETCH * saturate(abs(lens.velocity) / pitch / NAV_JELLY_SPEED)
}

/**
 * The floating capsule bar over the page: a translucent dock detached from every edge, whose
 * selection is a lens that springs between destinations, swells under a press, follows a dragged
 * finger across the bar, and swells the whole bar while it is held.
 *
 * Geometry, springs and the jelly read are the ones FlClash draws with; the port follows the
 * Kotlin implementation in the workspace's unicanta project (its `FloatingPillBar`), which is the
 * same dock translated to Compose. The surface itself keeps this app's backdrop glass, so the bar
 * refracts the page under it instead of only painting a translucent colour.
 *
 * Presses are read as raw pointers rather than per-item clickables, as FlClash does: a tap has
 * nothing to win from a gesture arena, and the lens can start travelling on touch-down instead of
 * on release. Each destination still exposes a tab role to accessibility services.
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
    // A docked bar is the stock Material surface: it belongs to the page instead of hovering over
    // it, so it takes no glass, no shadow and no side margin.
    val docked = dockStyle == DockStyle.DOCKED
    // The dock stands one surface level above the page, its lens one above that, as FlClash's
    // NavigationDock and unicanta's dock both do; the levels are the ones FlPalette resolves.
    val floating = FlSurfaceLevel.floatingOf(colors)
    val surfaceColor = if (docked) colors.surfaceContainer else floating.colorOf(colors)
    val lensColor = floating.raised.colorOf(colors)
    val glassActive =
        liquidGlass.isGlass && glassEnabled && backdrop != null &&
            isGlassBackdropSupported()
    // A tinted, blurred bar reads as glass in either dock style; the docked one just takes its
    // shape and tint from the page instead of floating above it.
    val barShape: Shape = if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM
    val containerColor = surfaceColor.copy(
        alpha = if (isDarkTheme) liquidGlass.tintAlphaDark else liquidGlass.tintAlphaLight
    )
    val shadowColor = if (isDarkTheme) Color.Black else Color(0x33000000)
    val ultra = liquidGlass == LiquidGlass.ULTRA
    // 亮边（unicanta 的 barEdgeColor）：模糊在，它就是那圈光；没有模糊时它是"这块是玻璃"
    // 唯一的线索，所以颜色按档走、不跟底色一起变。
    val hairlineColor = Color.White.copy(
        alpha = when {
            isDarkTheme -> if (ultra) GLASS_RIM_DARK_ULTRA else GLASS_RIM_DARK
            else -> if (ultra) GLASS_RIM_LIGHT_ULTRA else GLASS_RIM_LIGHT
        }
    )
    // 顶部半高高光（unicanta 的 barHighlight）：光从上方压下来那一层。
    val sheenColor = Color.White.copy(
        alpha = when {
            isDarkTheme -> if (ultra) GLASS_SHEEN_DARK_ULTRA else GLASS_SHEEN_DARK
            else -> if (ultra) GLASS_SHEEN_LIGHT_ULTRA else GLASS_SHEEN_LIGHT
        }
    )
    // 选中镜头的四层，照 unicanta 的 DockContents 逐层来：
    // ① 投影 ② 玻璃本体 ③ 上 40% 高光 ④ 1dp 描边。
    val lensGlass = when (liquidGlass) {
        LiquidGlass.NONE -> colors.secondaryContainer
        else -> lensColor.copy(
            alpha = if (isDarkTheme) {
                if (ultra) 0.58f else 0.78f
            } else {
                if (ultra) 0.74f else 0.92f
            }
        )
    }
    val lensHighlight = when (liquidGlass) {
        LiquidGlass.NONE -> Color.Transparent
        else -> Color.White.copy(
            alpha = if (isDarkTheme) {
                if (ultra) 0.26f else 0.16f
            } else {
                if (ultra) 1f else 0.95f
            }
        )
    }
    val lensEdge = when (liquidGlass) {
        LiquidGlass.NONE -> Color.Transparent
        else -> if (isDarkTheme) {
            Color.White.copy(alpha = 0.28f)
        } else {
            Color(0xFF9AA0AE).copy(alpha = 0.85f)
        }
    }
    val lensShadow = Color.Black.copy(alpha = if (isDarkTheme) 0.30f else 0.14f)

    val density = LocalDensity.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomMargin = maxOf(NAV_EDGE_MARGIN, bottomInset)
    // The bar grows with the label's line so a larger system font is not clipped, as the dock in
    // the reference project does; the app's own text scale counts too, because the label is sized
    // here rather than through the typography table.
    val labelTextScale = LocalTextScale.current
    val scaledLabelLine = with(density) { (NAV_LABEL_SIZE * labelTextScale).toDp() }
    val labelDelta = (scaledLabelLine - 10.dp).coerceAtLeast(0.dp)
    val barHeight = (if (docked) NAV_DOCKED_HEIGHT else NAV_HEIGHT) + labelDelta

    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val lens = remember { Animatable(selectedIndex.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentTabs by rememberUpdatedState(tabs)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onTabSelected)
    val currentOnReselect by rememberUpdatedState(onTabReselected)
    // Uptime of the last release that landed on the current destination; 0 means nothing pending.
    val lastReselectAt = remember { longArrayOf(0L) }

    // A selection made elsewhere (the top bar's settings shortcut) still slides the lens.
    LaunchedEffect(selectedIndex) {
        if (pressedIndex == null) {
            lens.animateTo(selectedIndex.toFloat(), NAV_TRAVEL_SPRING)
        }
    }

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
                    start = if (docked) 0.dp else NAV_EDGE_MARGIN,
                    end = if (docked) 0.dp else NAV_EDGE_MARGIN,
                    top = if (docked) 0.dp else NAV_SHADOW_ROOM,
                    bottom = if (docked) 0.dp else bottomMargin
                )
                // A docked bar also covers the system navigation area, so its own content is
                // pushed above that inset further down.
                .height(if (docked) barHeight + bottomInset else barHeight)
                .then(if (cap.isSpecified) Modifier.widthIn(max = cap) else Modifier)
                .fillMaxWidth()
                // A press swells the bar the way FlClash's ElasticPress does: it only paints,
                // layout and hit testing still see the resting size. A docked bar does not swell —
                // it is part of the page, not a thing hovering over it.
                .graphicsLayer {
                    val side = maxOf(size.width, size.height)
                    val growth = if (side > 0f) minOf(0.25f, 16f / side) else 0f
                    val scale = if (docked) 1f else 1f + swell.value * growth
                    scaleX = scale
                    scaleY = scale
                }
                .then(
                    if (docked) {
                        Modifier
                    } else {
                        // A soft, wide drop in the manner of iOS rather than a Material elevation.
                        Modifier.shadow(
                            elevation = 10.dp,
                            shape = NAV_STADIUM,
                            clip = false,
                            ambientColor = shadowColor.copy(alpha = if (isDarkTheme) 0.30f else 0.10f),
                            spotColor = shadowColor.copy(alpha = if (isDarkTheme) 0.40f else 0.16f)
                        )
                    }
                )
                .clip(if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM)
        ) {
            if (glassActive && backdrop != null) {
                // The bar surface: vibrancy keeps the tint alive, blur frosts the page underneath
                // and the lens bends it at the rim like a thick piece of glass.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { barShape },
                            effects = {
                                vibrancy()
                                blur(liquidGlass.blur.toPx())
                                lens(
                                    liquidGlass.blur.toPx(),
                                    liquidGlass.lens.toPx(),
                                    chromaticAberration = liquidGlass.chromaticAberration
                                )
                            },
                            highlight = null,
                            shadow = null,
                            onDrawSurface = { drawRect(containerColor) }
                        )
                )
            } else {
                // No backdrop: either the bar is docked, or the user turned the glass off, or this
                // Android build has no RenderEffect to blur with.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(containerColor)
                )
            }

            if (liquidGlass.isGlass) {
                // 顶部半高白色渐变（unicanta 的 barHighlight）。以前这里是斜向三段渐变，在浅色
                // 主题下把那半截胶囊刷成了白色，背后的模糊反而看不出来。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBehind {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    listOf(sheenColor, Color.Transparent)
                                ),
                                size = Size(size.width, size.height * 0.5f)
                            )
                        }
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(
                            width = GLASS_HAIRLINE,
                            color = hairlineColor,
                            shape = barShape
                        )
                )
            }

            // The destinations sit above the system navigation inset when the bar covers it.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .padding(bottom = if (docked) bottomInset else 0.dp)
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val pad = NAV_PADDING.value * density.density
                val span = constraints.maxWidth.toFloat() - pad * 2
                val minLens = NAV_MIN_LENS_WIDTH * density.density
                val layout = remember(span, tabs.size, pad, minLens) {
                    dockLayout(span, tabs.size, pad, minLens)
                }
                val lastIndex = tabs.size - 1

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(layout, tabs.size, interactive) {
                            if (!interactive) {
                                // A press cut short by the dock leaving leaves its swell and lift
                                // behind; clear them so the dock comes back at rest.
                                pressedIndex = null
                                swell.snapTo(0f)
                                lift.snapTo(0f)
                                // A dock that is sliding away answers nothing: the press belongs to
                                // the page underneath it.
                                return@pointerInput
                            }
                            val inner = NAV_PADDING.value * density.density
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var index = dockIndexAt(
                                    dockPositionAt(down.position.x - inner, layout, lastIndex),
                                    lastIndex
                                )
                                pressedIndex = index
                                scope.launch { swell.animateTo(1f, NAV_PRESS_SPRING) }
                                scope.launch { lens.animateTo(index.toFloat(), NAV_TRAVEL_SPRING) }
                                scope.launch { lift.animateTo(1f, NAV_LIFT_SPRING) }

                                var dragging = false
                                var committed = true
                                var releasedAt = 0L
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null) {
                                        committed = false
                                        break
                                    }
                                    if (!change.pressed) {
                                        releasedAt = change.uptimeMillis
                                        break
                                    }
                                    if (!change.positionChanged()) {
                                        continue
                                    }
                                    if (!dragging &&
                                        abs(change.position.x - down.position.x) >= viewConfiguration.touchSlop
                                    ) {
                                        dragging = true
                                    }
                                    if (dragging) {
                                        // The lens rides the finger, so the slot it covers is the
                                        // one a release would pick.
                                        val position = dockPositionAt(
                                            change.position.x - inner,
                                            layout,
                                            lastIndex
                                        )
                                        scope.launch { lens.snapTo(position) }
                                        val moved = dockIndexAt(position, lastIndex)
                                        if (moved != index) {
                                            index = moved
                                            pressedIndex = moved
                                            // The reference dock ticks like a segmented control on
                                            // every slot the finger crosses.
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.SegmentTick
                                            )
                                        }
                                        change.consume()
                                    }
                                }

                                // UIKit keeps the lens lifted until it has arrived.
                                val released = pressedIndex
                                pressedIndex = null
                                scope.launch { swell.animateTo(0f, NAV_PRESS_SPRING) }
                                scope.launch {
                                    if (released != null) {
                                        lens.animateTo(released.toFloat(), NAV_TRAVEL_SPRING)
                                    }
                                    lift.animateTo(0f, NAV_LIFT_SPRING)
                                }
                                if (committed && released != null && released in currentTabs.indices) {
                                    val tab = currentTabs[released]
                                    if (released != currentSelected) {
                                        // A page change cancels the pending pair: A → B → A is not
                                        // a double tap.
                                        lastReselectAt[0] = 0L
                                        currentOnSelect(tab)
                                    } else {
                                        val previous = lastReselectAt[0]
                                        if (previous != 0L &&
                                            releasedAt - previous <= viewConfiguration.doubleTapTimeoutMillis
                                        ) {
                                            lastReselectAt[0] = 0L
                                            currentOnReselect(tab)
                                        } else {
                                            lastReselectAt[0] = releasedAt
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    DockContents(
                        tabs = tabs,
                        selectedIndex = selectedIndex,
                        tintedIndex = pressedIndex ?: selectedIndex,
                        layout = layout,
                        lens = lens,
                        lift = lift,
                        lensGlass = lensGlass,
                        lensHighlight = lensHighlight,
                        lensEdge = lensEdge,
                        lensShadow = lensShadow,
                        glass = liquidGlass.isGlass,
                        docked = docked,
                        interactive = interactive,
                        onSelect = { index ->
                            // The accessibility tap has no double tap behind it: landing on the
                            // current destination scrolls the page back to its top.
                            currentTabs.getOrNull(index)?.let { tab ->
                                if (index == currentSelected) {
                                    currentOnReselect(tab)
                                } else {
                                    currentOnSelect(tab)
                                }
                            }
                        }
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun DockContents(
    tabs: List<MainTab>,
    selectedIndex: Int,
    tintedIndex: Int,
    layout: DockLayout,
    lens: Animatable<Float, AnimationVector1D>,
    lift: Animatable<Float, AnimationVector1D>,
    lensGlass: Color,
    lensHighlight: Color,
    lensEdge: Color,
    lensShadow: Color,
    glass: Boolean,
    docked: Boolean,
    interactive: Boolean,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val growth = (NAV_LENS_GROWTH * 2f).dp.value * density.density
    val horizontalInset = with(density) { layout.inset.toDp() }

    // A label wider than its slot shrinks, down to the smallest size the dock allows, instead of
    // being cut off: four slots leave each one fairly narrow in the longer translations.
    val labels = tabs.map { stringResource(it.labelRes) }
    val measurer = rememberTextMeasurer()
    // The dock draws its labels itself, so the app's text scale has to be applied here too.
    val labelTextScale = LocalTextScale.current
    val labelStyle = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = NAV_LABEL_SIZE * labelTextScale,
        lineHeight = NAV_LABEL_LINE * labelTextScale
    )
    val widest = remember(labels, labelStyle, measurer) {
        labels.maxOf { label ->
            measurer.measure(AnnotatedString(label), labelStyle, maxLines = 1).size.width.toFloat()
        }
    }
    val labelInset = NAV_LABEL_INSET.value * density.density
    val room = layout.pitch - labelInset * 2f
    val labelScale = when {
        widest <= room || widest <= 0f -> 1f
        else -> maxOf(room / widest, NAV_MIN_LABEL_SCALE)
    }
    val labelTextStyle = labelStyle.copy(fontSize = NAV_LABEL_SIZE * labelScale)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(NAV_PADDING)
    ) {
        // 选中镜头，四层照 unicanta 的 DockContents：
        // ① 投影（下移 2dp）② 玻璃本体 ③ 上 40% 高光 ④ 1dp 描边。悬浮是胶囊、停靠是圆角方块。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val stretch = lensStretch(lens, layout.pitch)
                    val grow = growth * lift.value
                    val width = (layout.lens + grow) * (1f + stretch)
                    val height = (size.height + grow) * (1f - stretch * NAV_JELLY_ASPECT)
                    val left = layout.inset + (lens.value + 0.5f) * layout.pitch - width / 2f
                    val top = (size.height - height) / 2f
                    val radius = if (docked) {
                        minOf(width, height) / 3f
                    } else {
                        minOf(width, height) / 2f
                    }
                    val corner = CornerRadius(radius)
                    val shadowDrop = 2.dp.toPx()
                    if (glass && lensShadow.alpha > 0f) {
                        drawRoundRect(
                            color = lensShadow,
                            topLeft = Offset(left, top + shadowDrop),
                            size = Size(width, height),
                            cornerRadius = corner
                        )
                    }
                    drawRoundRect(
                        color = lensGlass,
                        topLeft = Offset(left, top),
                        size = Size(width, height),
                        cornerRadius = corner
                    )
                    if (lensHighlight != Color.Transparent) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(lensHighlight, Color.Transparent)
                            ),
                            topLeft = Offset(left, top),
                            size = Size(width, height * 0.40f),
                            cornerRadius = corner
                        )
                    }
                    if (lensEdge != Color.Transparent) {
                        drawRoundRect(
                            color = lensEdge,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = corner,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = horizontalInset),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                BarEntry(
                    tab = tab,
                    label = labels[index],
                    textStyle = labelTextStyle,
                    selected = index == selectedIndex,
                    tinted = index == tintedIndex,
                    interactive = interactive,
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun BarEntry(
    tab: MainTab,
    label: String,
    textStyle: TextStyle,
    selected: Boolean,
    tinted: Boolean,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Only the destination under the lens is tinted; the rest stay muted, as FlClash paints them.
    val color = if (tinted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.Tab
            this.selected = selected
            // A dock on its way out of the window answers no accessibility action either: the tap
            // that put it away belongs to the page, not to a destination nobody can see. Hiding it
            // from the reader matters as much as dropping the click — a bar slid off screen is not
            // something TalkBack should still walk through.
            if (interactive) {
                onClick(label = label) {
                    onClick()
                    true
                }
            } else {
                invisibleToUser()
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(NAV_ICON_SIZE)
        )
        Spacer(modifier = Modifier.height(NAV_LABEL_GAP))
        Text(
            text = label,
            // The same inset the scale in [DockContents] subtracts from the slot: a shrunk label is
            // never measured against more room than it is drawn in.
            modifier = Modifier.padding(horizontal = NAV_LABEL_INSET),
            color = color,
            style = textStyle,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
