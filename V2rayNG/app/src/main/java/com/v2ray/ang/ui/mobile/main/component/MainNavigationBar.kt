package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.ui.unit.IntOffset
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
private const val NAV_MIN_LENS_WIDTH = 40f
private const val NAV_FULL_WIDTH_COUNT = 5
private const val NAV_MIN_LABEL_SCALE = 0.9f

/** 停靠形态与悬浮同高（参考实现里两者都是 62dp），系统栏那一段由 [insetInBar] 加出来。 */
private val NAV_DOCKED_SHAPE: Shape = RectangleShape

// 玻璃亮边：1dp 的白色描边（参考实现 unicanta 的底栏就这么画）。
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

// Lens motion: 8 dp of growth on every side while it is lifted, a stretch along the travel that
// reaches 20 % at three slots per second, and the squash that follows a braking lens.
private const val NAV_LENS_GROWTH = 8f
private const val NAV_JELLY_STRETCH = 0.2f
private const val NAV_JELLY_SPEED = 3f
private const val NAV_JELLY_SQUASH = 0.15f
private const val NAV_JELLY_BRAKE = 25f
private const val NAV_JELLY_ASPECT = 1.4f
private const val NAV_OVERDRAG = 0.35f
private const val NAV_FLING_PROJECTION = 0.1f

/** 抬起时镜头里的内容放大多少（FlClash 的 `_lensMagnify = 0.16`）。 */
private const val NAV_LENS_MAGNIFY = 0.16f

/** 拖出两端时整条沿方向拉长的比例（prism_ui 的 `_pullStretch = 0.5`）。 */
private const val NAV_PULL_STRETCH = 0.5f

// 触摸光晕：半径 28dp，扩散时最多再放大 3 倍，峰值 0.06（平方后当强度），不挡字。
private const val NAV_GLOW_REACH = 28f
private const val NAV_GLOW_GROWTH = 3f
private const val NAV_GLOW_PEAK = 0.06f

// FlClash's springs, converted from their durations and bounces.
private val NAV_TRAVEL_SPRING = spring<Float>(dampingRatio = 0.52f, stiffness = 320f)
private val NAV_LIFT_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 632f)
private val NAV_PRESS_SPRING = spring<Float>(dampingRatio = 0.593f, stiffness = 311f)
private val NAV_JELLY_SPRING = spring<Float>(dampingRatio = 0.4f, stiffness = 100f)

/** 整条能跟着指针走多远：prism_ui 的 `_pullLimit = 7 / 32`，乘条高约 13dp。 */
private const val NAV_PULL_LIMIT = 7f / 32f

/**
 * 拖出去的整条跟指针用的弹簧（prism_ui 的 `_trackSpring`，120 ms 无回弹）。
 * 直接拿指针值画的话，手指每一次微抖都会 1:1 变成整条底栏的平移。
 */
private val NAV_PULL_TRACK_SPRING = spring<Float>(dampingRatio = 1f, stiffness = 632f)

private val NAV_GLOW_IN = tween<Float>(durationMillis = 100)
private val NAV_GLOW_OUT = tween<Float>(durationMillis = 500)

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

/**
 * 果冻目标值：移动越快拉伸越大，减速越快压扁越狠（FlClash 的 `_wobble`）。
 * [velocity] 是镜头位置（格）每秒，[acceleration] 是它每秒的增量。
 */
private fun jellyTarget(velocity: Float, acceleration: Float): Float {
    val braking = maxOf(0f, -acceleration * sign(velocity))
    return NAV_JELLY_STRETCH * saturate(abs(velocity) / NAV_JELLY_SPEED) -
        NAV_JELLY_SQUASH * saturate(braking / NAV_JELLY_BRAKE)
}

/**
 * The floating capsule bar over the page: a translucent dock detached from every edge, whose
 * selection is a lens that springs between destinations, swells under a press, follows a dragged
 * finger across the bar, and swells the whole bar while it is held.
 *
 * Geometry, springs, the jelly read, the touch glow and the press-time content split are the ones
 * the reference dock draws with (FlClash's `prism_ui`), taken from the workspace's unicanta project
 * (`FloatingPillBar`), which is the same dock translated to Compose. The surface itself keeps this
 * app's backdrop glass, so the bar refracts the page under it instead of only painting a tint.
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
    // A docked bar belongs to the page instead of hovering over it: it takes no margin, no shadow
    // and no backdrop.
    val docked = dockStyle == DockStyle.DOCKED
    val floating = !docked
    // The dock stands one surface level above the page; the raised level is the lens's own.
    // 底栏的底色两种形态是同一份（参考实现就这么取）：主题 surface 的"浮起一级"——
    // 亮色是 surfaceBright、暗色是 surfaceContainerHigh，带着主题色相，不是中性灰。
    val floatingLevel = FlSurfaceLevel.floatingOf(colors)
    val surfaceColor = floatingLevel.colorOf(colors)
    // 玻璃关掉时不要那套"镜头"：不浮动、不拉伸、按下也不胀大，选中就是选中——一块浅浅的
    // 底 + 主色图标，和系统/网页里的普通选中一样。
    val plainSelection = !liquidGlass.isGlass
    val barShape: Shape = if (docked) NAV_DOCKED_SHAPE else NAV_STADIUM
    // 背后那层能不能用来采样：跟参考实现一样只看「玻璃开着 + 宿主给了句柄」，不看 API ——
    // 低版本上库自己会跳过 RenderEffect，画面退化成"没糊的副本 + 底色"，那正是参考的样子。
    val backdropAvailable =
        !plainSelection && glassEnabled && backdrop != null

    // Liquid-glass treatment: the dock drops to a translucent film and picks up a white sheen and
    // a hairline rim. 三档：关 = 实底；标准 = 半透明 + 模糊；极致 = 更透、模糊更厚、光边更亮。
    //
    // 有模糊可采样时底色必须压得低：0.5 这种 alpha 会把模糊层盖成一整块实色，看着跟关掉
    // 玻璃没区别——「液态玻璃不出来」最常见的就是这个原因。
    val glassTint = when (liquidGlass) {
        LiquidGlass.NONE -> 1f
        LiquidGlass.STANDARD -> if (isDarkTheme) 0.30f else 0.34f
        LiquidGlass.ULTRA -> if (isDarkTheme) 0.18f else 0.22f
    }
    // 停靠形态不采样背后那层（全宽 + 方角的 backdrop 是最少验证的一条路径），没有模糊就不能
    // 这么透，否则页面内容原样透上来，整条看着像一块没画完的区域，所以压到接近实底。
    val containerColor = surfaceColor.copy(
        alpha = when {
            plainSelection -> 1f
            !floating -> 0.94f
            else -> glassTint
        }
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

    val density = LocalDensity.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomMargin = maxOf(NAV_EDGE_MARGIN, bottomInset)
    val barBottomMargin = if (floating) bottomMargin else 0.dp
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
    val lens = remember { Animatable(selectedIndex.toFloat()) }
    val lift = remember { Animatable(0f) }
    val swell = remember { Animatable(0f) }
    val jelly = remember { Animatable(0f) }
    var pressedIndex by remember { mutableStateOf<Int?>(null) }
    // 手指是否正压着底栏并开始拖动。只给下面的采样循环读，故意不进组合状态：
    // 它每帧都在变，没必要为它重组整条底栏。
    val dragFlag = remember { booleanArrayOf(false) }
    // 拖动中把镜头挪到手指下。`awaitEachGesture` 的 block 是 restricted 的 suspend 作用域，
    // 调不了 `Animatable.snapTo`，只能交给外面这个 scope；每次只留最新一个任务，松手前取消，
    // 免得残留任务在落位动画开始之后又把镜头拽回手指最后压着的位置。
    val followJob = remember { arrayOfNulls<Job>(1) }
    // 手指拖出底栏矩形之后多出来的那几像素：整条按方向拉长并跟着走（prism_ui 的 `_PressTransform`）。
    // 目标值来自指针，绘制值走 [NAV_PULL_TRACK_SPRING]：直接画指针值的话，手指每一次微抖都会
    // 1:1 变成整条底栏的平移。
    var pullTarget by remember { mutableStateOf(0f) }
    val pullMotion = remember { Animatable(0f) }
    LaunchedEffect(pullTarget) {
        pullMotion.animateTo(pullTarget, NAV_PULL_TRACK_SPRING)
    }
    // 触摸光晕：按下时在手指出扩散一圈柔光。两层各一个 Animatable：一层亮度、一层扩散半径。
    val glow = remember { Animatable(0f) }
    val glowSpread = remember { Animatable(0f) }
    var glowAt by remember { mutableStateOf(Offset.Unspecified) }
    val glowValue = glow.value
    val glowSpreadValue = glowSpread.value
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentTabs by rememberUpdatedState(tabs)
    val currentSelected by rememberUpdatedState(selectedIndex)
    val currentOnSelect by rememberUpdatedState(onTabSelected)
    val currentOnReselect by rememberUpdatedState(onTabReselected)
    // Uptime of the last release that landed on the current destination; 0 means nothing pending.
    val lastReselectAt = remember { longArrayOf(0L) }

    // 普通选中直接落位，没有滑行也没有回弹；玻璃那两档仍是弹簧。
    suspend fun moveLens(target: Float) {
        if (plainSelection) lens.snapTo(target) else lens.animateTo(target, NAV_TRAVEL_SPRING)
    }

    // A selection made elsewhere (the top bar's settings shortcut) still slides the lens.
    LaunchedEffect(selectedIndex) {
        if (pressedIndex == null) {
            moveLens(selectedIndex.toFloat())
        }
    }

    // 果冻：镜头移动时按速度拉伸、减速压扁（即时 snap），停稳后用软弹簧回弹抖两下。
    // 两处不能每帧硬算：
    //  · 拖动中镜头由手指直接 snap 过去，位置的跳变不是"速度"，再拿它做差分就是把噪声
    //    放大成块的高宽抖动（那一段果冻保持 0，松手后的 TravelSpring 照常有果冻）；
    //  · 镜头不动时这个循环不该继续向 FrameClock 要帧——底栏一直挂在屏上，常转等于整机
    //    永远跑满帧。静止时就 delay 一下，等动画真的开始再来。
    LaunchedEffect(lens) {
        var prevVelocity = 0f
        var prevNanos = 0L
        var wasMoving = false
        while (true) {
            if (dragFlag[0]) {
                if (jelly.value != 0f) jelly.snapTo(0f)
                wasMoving = false
                prevVelocity = 0f
                prevNanos = 0L
                delay(16)
                continue
            }
            if (!lens.isRunning) {
                if (wasMoving) {
                    wasMoving = false
                    jelly.animateTo(0f, NAV_JELLY_SPRING)
                }
                prevVelocity = 0f
                prevNanos = 0L
                delay(16)
                continue
            }
            val nanos = withFrameNanos { it }
            val velocity = lens.velocity
            val dt = if (prevNanos == 0L) 0f else (nanos - prevNanos) / 1e9f
            // 限幅：动画被取消/重启的瞬间差分会出现噪声量级的大数，不夹住就会把果冻
            // 一帧顶到饱和（±20% 拉伸 / ±15% 压扁）。
            val acceleration = if (dt > 0f) {
                ((velocity - prevVelocity) / dt).coerceIn(-NAV_JELLY_BRAKE * 8f, NAV_JELLY_BRAKE * 8f)
            } else {
                0f
            }
            prevVelocity = velocity
            prevNanos = nanos
            val target = jellyTarget(velocity, acceleration)
            if (abs(target) > 0.0005f) {
                jelly.snapTo(target)
                wasMoving = true
            }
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
        // 在组合阶段读一次：`graphicsLayer` 的 block 里读 State 不会让图层更新。
        val pull = pullMotion.value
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
                // A press swells the bar the way FlClash's ElasticPress does, and dragging past
                // either end carries the whole bar along and stretches it: it only paints, layout
                // and hit testing still see the resting size.
                .graphicsLayer {
                    val side = maxOf(size.width, size.height)
                    val growth = if (side > 0f) minOf(0.25f, 16f / side) else 0f
                    val scale = 1f + swell.value * growth
                    val pullRatio = if (size.width > 0f) abs(pull) / size.width else 0f
                    scaleX = scale * (1f + pullRatio * NAV_PULL_STRETCH)
                    scaleY = scale
                    translationX = pull
                }
                // A soft, wide drop in the manner of iOS rather than a Material elevation: the bar
                // is meant to float over the content. A docked bar does not float.
                .then(
                    if (docked) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = if (plainSelection) 0.dp else 10.dp,
                            shape = NAV_STADIUM,
                            clip = false,
                            ambientColor = shadowColor.copy(alpha = if (isDarkTheme) 0.30f else 0.10f),
                            spotColor = shadowColor.copy(alpha = if (isDarkTheme) 0.40f else 0.16f)
                        )
                    }
                )
                .clip(barShape)
                // 液态玻璃的底：背后那层页面先模一遍（vibrancy 提饱和、blur 打高斯、lens 在
                // 边缘折射），再压一层半透明底色。没有 handle 或者玻璃关掉时退回纯底色。
                // 只有悬浮胶囊采样：停靠时它是一整条贴底的导航栏，全宽 + 方角的 backdrop 是最
                // 少验证的一条路径（参考实现在停靠这条路上就踩过闪退）。
                .then(
                    if (backdropAvailable && floating && backdrop != null) {
                        Modifier.drawBackdrop(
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
                    } else {
                        Modifier.background(containerColor)
                    }
                )
                // 顶部半高白色渐变（unicanta 的 barHighlight）。
                .drawBehind {
                    if (!plainSelection) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(sheenColor, Color.Transparent)
                            ),
                            size = Size(size.width, size.height * 0.5f)
                        )
                    }
                }
                .then(
                    if (plainSelection) {
                        Modifier
                    } else {
                        Modifier.border(
                            width = GLASS_HAIRLINE,
                            color = hairlineColor,
                            shape = barShape
                        )
                    }
                )
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().padding(bottom = insetInBar)
            ) {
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
                                pullTarget = 0f
                                dragFlag[0] = false
                                followJob[0]?.cancel()
                                followJob[0] = null
                                swell.snapTo(0f)
                                lift.snapTo(0f)
                                glow.snapTo(0f)
                                glowSpread.snapTo(0f)
                                // A dock that is sliding away answers nothing: the press belongs to
                                // the page underneath it.
                                return@pointerInput
                            }
                            val inner = NAV_PADDING.value * density.density
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val velocityTracker = VelocityTracker()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)
                                var index = dockIndexAt(
                                    dockPositionAt(down.position.x - inner, layout, lastIndex),
                                    lastIndex
                                )
                                pressedIndex = index
                                pullTarget = 0f
                                // 光晕落在手指处（坐标要减去条内的 4dp 内边距）。
                                glowAt = down.position - Offset(inner, inner)
                                scope.launch {
                                    glowSpread.snapTo(0f)
                                    glow.animateTo(1f, NAV_GLOW_IN)
                                }
                                if (!plainSelection) {
                                    scope.launch { swell.animateTo(1f, NAV_PRESS_SPRING) }
                                    scope.launch { lift.animateTo(1f, NAV_LIFT_SPRING) }
                                }
                                scope.launch { moveLens(index.toFloat()) }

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
                                        dragFlag[0] = true
                                    }
                                    if (dragging) {
                                        // The lens rides the finger, so the slot it covers is the
                                        // one a release would pick.
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        val rawX = change.position.x - inner
                                        val position = dockPositionAt(rawX, layout, lastIndex)
                                        // 镜头直接贴到手指的位置：一帧到位，不会因为被下一次 move
                                        // 取消而反复重启弹簧（1024 的刚度本来就是同一时间尺度）。
                                        followJob[0]?.cancel()
                                        followJob[0] = scope.launch { lens.snapTo(position) }
                                        glowAt = change.position - Offset(inner, inner)
                                        // 与 prism_ui 一致：只有指针**越过底栏矩形**才算拉出去
                                        // （`dx - dx.clamp(0, width)`），并以橡皮筋封顶在条高的
                                        // 7/32（约 13dp）。以前用首尾槽中心当边界又不封顶，拖到两侧
                                        // 再往外走时整条会被无限拉出去并随手指微抖来回跳。
                                        val barWidth = (size.width - inner * 2).coerceAtLeast(1f)
                                        val overshoot = rawX - rawX.coerceIn(0f, barWidth)
                                        pullTarget = rubberBand(
                                            overshoot,
                                            (size.height * NAV_PULL_LIMIT).coerceAtLeast(1f)
                                        )
                                        val moved = dockIndexAt(position, lastIndex)
                                        // 换格要等手指真的进到新槽位里面 0.15 格：边界上来回抖时
                                        // 索引、着色和触感会跟着一起抖，那也是在"抽风"。
                                        if (moved != index && abs(position - moved) < 0.35f) {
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

                                // 松手（或指针被系统收走）之后果冻才重新接管。
                                dragFlag[0] = false
                                // 先断掉还在排队的跟手任务，再让下面的落位动画接管。
                                followJob[0]?.cancel()
                                followJob[0] = null
                                // UIKit keeps the lens lifted until it has arrived.
                                pullTarget = 0f
                                // 松手：光淡掉，同时往外散一圈。
                                scope.launch { glow.animateTo(0f, NAV_GLOW_OUT) }
                                scope.launch { glowSpread.animateTo(1f, NAV_GLOW_OUT) }
                                val pressed = pressedIndex
                                pressedIndex = null
                                // 快速滑动松手：lens 带着惯性落到相邻项（最多一格），而不是停在
                                // 手指最后压住的那一格。
                                // 指针被系统收走时（`committed = false`，例如滑到屏幕边缘触发了
                                // 返回手势）不算松手：镜头回到当前选中项，也不提交选择。
                                val released: Int? = when {
                                    !committed -> null
                                    dragging && pressed != null -> {
                                        val lead = velocityTracker.calculateVelocity().x /
                                            layout.pitch * NAV_FLING_PROJECTION
                                        (pressed + lead).roundToInt()
                                            .coerceIn(pressed - 1, pressed + 1)
                                            .coerceIn(0, lastIndex)
                                    }
                                    else -> pressed
                                }
                                if (!plainSelection) scope.launch { swell.animateTo(0f, NAV_PRESS_SPRING) }
                                scope.launch {
                                    // 取消时回当前选中项。
                                    moveLens((released ?: currentSelected).toFloat())
                                    // 快速点击也得先抬到顶点再落下，不能半途缩回。
                                    if (!plainSelection) {
                                        if (lift.value < 0.975f) {
                                            lift.animateTo(1f, NAV_LIFT_SPRING)
                                        }
                                        lift.animateTo(0f, NAV_LIFT_SPRING)
                                    }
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
                        jelly = jelly,
                        pressed = pressedIndex != null,
                        liquidGlass = liquidGlass,
                        backdrop = if (backdropAvailable) backdrop else null,
                        glow = glowValue,
                        glowSpread = glowSpreadValue,
                        glowAt = glowAt,
                        floating = floating,
                        plainSelection = plainSelection,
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

@Composable
private fun DockContents(
    tabs: List<MainTab>,
    selectedIndex: Int,
    tintedIndex: Int,
    layout: DockLayout,
    lens: Animatable<Float, AnimationVector1D>,
    lift: Animatable<Float, AnimationVector1D>,
    jelly: Animatable<Float, AnimationVector1D>,
    liquidGlass: LiquidGlass,
    /** 背后那一层的句柄：选中块抬起时自己也是一片玻璃，要有它才能在边缘做折射。 */
    backdrop: LayerBackdrop?,
    /** 按住时 jelly 只许小幅：追手指的弹簧被打断时 `lens.velocity` 会跳，宽度跟着来回变就是抽风。 */
    pressed: Boolean,
    /** 触摸光晕的亮度（0..1，平方后当强度）、扩散（0..1）和落点。 */
    glow: Float,
    glowSpread: Float,
    glowAt: Offset,
    floating: Boolean,
    plainSelection: Boolean,
    interactive: Boolean,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val dark = LocalDarkTheme.current
    // 选中块那块底是「主题色相的浅调」，不是近白的 surface：直接用 surface 再刷一层白高光，
    // 在半透明底栏上就是一颗跟着手指走的白色长圆。
    val platter = if (dark) {
        lerp(scheme.surface, scheme.secondary, 0.32f)
    } else {
        lerp(Color.White, scheme.secondary, 0.16f)
    }
    val lensGlass = when (liquidGlass) {
        LiquidGlass.NONE -> scheme.secondaryContainer
        LiquidGlass.STANDARD -> platter.copy(alpha = if (dark) 0.70f else 0.58f)
        LiquidGlass.ULTRA -> platter.copy(alpha = if (dark) 0.42f else 0.34f)
    }
    val lensHighlight = when (liquidGlass) {
        LiquidGlass.NONE -> Color.Transparent
        LiquidGlass.STANDARD -> Color.White.copy(alpha = if (dark) 0.10f else 0.32f)
        LiquidGlass.ULTRA -> Color.White.copy(alpha = if (dark) 0.14f else 0.40f)
    }
    // 玻璃关掉时不描边；开着时也只留一道很浅的光边，重了就会读成一个"框"。
    val lensEdge = when {
        plainSelection -> Color.Transparent
        dark -> Color.White.copy(alpha = 0.22f)
        else -> Color.White.copy(alpha = 0.75f)
    }
    // FlClash 的镜头投影只在抬起时有；常驻状态压到很轻。
    val lensShadow = Color.Black.copy(alpha = if (dark) 0.22f else 0.10f)
    // 普通选中那块底：在可组合作用域里取一次，`drawBehind` 里不能再调 MaterialTheme。
    val plainSelectedFill = scheme.secondaryContainer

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
    val textStyle = labelStyle.copy(fontSize = NAV_LABEL_SIZE * labelScale)
    val horizontalInset = with(density) { layout.inset.toDp() }
    val growth = (NAV_LENS_GROWTH * 2f).dp.value * density.density

    // 抬起值（按下/长按那一档）。它串起三件事：platter 淡出、镜头那片玻璃出现、镜头里的
    // 内容放大 [NAV_LENS_MAGNIFY]。
    val liftValue = lift.value
    val lensPosition = lens.value
    val jellyValue = if (pressed) jelly.value.coerceIn(-0.08f, 0.08f) else jelly.value
    val liftFade = 1f - liftValue.coerceIn(0f, 1f)
    // 静止时就是那块淡色 platter；抬起来之后它淡掉，交给下面那一片玻璃。
    val lensFill = lensGlass.copy(alpha = lensGlass.alpha * liftFade)
    val glassLensLayer = !plainSelection && backdrop != null
    val lensRadiusPercent = if (floating) 50 else 34
    // 抬起时内容要拆成两遍画：镜头外那份原尺寸、镜头里那份放大并单独折射。
    val lensed = glassLensLayer && liftValue > 0.001f

    BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(NAV_PADDING)) {
        val areaWidth = constraints.maxWidth.toFloat()
        val areaHeight = constraints.maxHeight.toFloat()
        val stretch = jellyValue
        val grow = growth * liftValue
        val lensWidth = ((layout.lens + grow) * (1f + stretch)).coerceAtMost(areaWidth)
        val lensHeight = ((areaHeight + grow) * (1f - stretch * NAV_JELLY_ASPECT))
            .coerceAtMost(areaHeight)
        // 位置不再夹在绘制区内：`lensRect` 只按 `centerAt(position)` 算，到两端（以及抬起
        // 膨胀 8dp）时允许露出条外，由下面那层 `clipToBounds` 裁掉。以前这里 coerceIn 住，
        // 镜头在两端会先钉住不动而整条还在被拉——两截速度不一样，看起来就是"抖"。
        val lensLeft = layout.inset + (lensPosition + 0.5f) * layout.pitch - lensWidth / 2f
        val lensTop = ((areaHeight - lensHeight) / 2f).coerceAtLeast(0f)
        val lensCorner = if (floating) {
            minOf(lensWidth, lensHeight) / 2f
        } else {
            minOf(lensWidth, lensHeight) / 3f
        }
        val lensRect = Rect(lensLeft, lensTop, lensLeft + lensWidth, lensTop + lensHeight)
        // 镜头那条轮廓：玻璃层用它当形状，内容用它分"里面/外面"两份。
        val lensPath = Path().apply {
            addRoundRect(RoundRect(lensRect, CornerRadius(lensCorner)))
        }

        // The lens: a stadium that rests over the selected slot, overhanging it by the bar's inner
        // padding, and grows and stretches while pressed.
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 选中块永远不许画到条外面：按下胀大那 8dp、以及任何尺寸/位置算歪的情况，
                // 都在这里被切住，屏幕上不会出现"底栏上面多一块"。
                .clipToBounds()
                .drawBehind {
                    if (plainSelection) {
                        // 普通选中：一块贴住槽位的圆角底，尺寸只跟槽位走。
                        val slotWidth = layout.pitch.coerceAtMost(size.width)
                        val slotLeft = (layout.inset + lens.value * layout.pitch)
                            .coerceIn(0f, (size.width - slotWidth).coerceAtLeast(0f))
                        val blockHeight = size.height - 2.dp.toPx()
                        drawRoundRect(
                            color = plainSelectedFill,
                            topLeft = Offset(slotLeft + 2.dp.toPx(), 1.dp.toPx()),
                            size = Size(slotWidth - 4.dp.toPx(), blockHeight),
                            cornerRadius = CornerRadius(minOf(blockHeight, slotWidth) / 3f)
                        )
                        return@drawBehind
                    }
                    val currentStretch = if (pressed) {
                        jelly.value.coerceIn(-0.08f, 0.08f)
                    } else {
                        jelly.value
                    }
                    val currentGrow = growth * lift.value
                    val width = ((layout.lens + currentGrow) * (1f + currentStretch))
                        .coerceAtMost(size.width)
                    val height = ((size.height + currentGrow) * (1f - currentStretch * NAV_JELLY_ASPECT))
                        .coerceAtMost(size.height)
                    val left = (layout.inset + (lens.value + 0.5f) * layout.pitch - width / 2f)
                        .coerceIn(0f, (size.width - width).coerceAtLeast(0f))
                    val top = ((size.height - height) / 2f).coerceAtLeast(0f)
                    // 停靠时底纹是圆角方块而不是胶囊：贴满的一条底栏上再放一颗胶囊看着像两个控件。
                    val radius = if (floating) minOf(width, height) / 2f else minOf(width, height) / 3f
                    val corner = CornerRadius(radius)
                    // 投影让选中胶囊从底栏上浮起来，玻璃才有立体感。
                    val shadowOffset = 2.dp.toPx()
                    drawRoundRect(
                        color = lensShadow,
                        topLeft = Offset(left, top + shadowOffset),
                        size = Size(width, height),
                        cornerRadius = corner
                    )
                    // 玻璃本体：静止是淡色 platter，抬起时淡出。
                    drawRoundRect(
                        color = lensFill,
                        topLeft = Offset(left, top),
                        size = Size(width, height),
                        cornerRadius = corner
                    )
                    // 高光与描边：抬起那一段由玻璃层自己画（它在上面，画在这里会被盖掉）。
                    if (!lensed && lensHighlight != Color.Transparent) {
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(lensHighlight, Color.Transparent)
                            ),
                            topLeft = Offset(left, top),
                            size = Size(width, height * 0.40f),
                            cornerRadius = corner
                        )
                    }
                    if (!lensed && lensEdge != Color.Transparent) {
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

        // 选中块的那一片玻璃：跟整条底栏一样采样背后的页面，边缘按镜头半径弯折。只在抬起时
        // 出现——静止时它是那块 platter，抬起来才换成一片真的玻璃。
        //
        // 这个 Modifier 必须 remember：每帧重建一个新元素会让采样层反复失效、重新录一遍页面，
        // 按住左右滑的时候那就是肉眼可见的抖。抬起值走 State，画的时候才读。
        val liftState = rememberUpdatedState(liftValue)
        val lensGlassShape = remember(lensRadiusPercent) {
            RoundedCornerShape(percent = lensRadiusPercent)
        }
        val lensGlassModifier = remember(
            backdrop,
            lensGlassShape,
            floating,
            lensGlass,
            lensHighlight,
            lensEdge
        ) {
            if (backdrop == null) {
                null
            } else {
                Modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { lensGlassShape },
                        effects = {
                            vibrancy()
                            // 弯折半径跟着块高走：边缘那一圈像放大镜，把底下的页面推一下。
                            lens(size.height / 3f, size.height / 3f)
                        },
                        highlight = null,
                        shadow = null,
                        onDrawSurface = {
                            // 玻璃自己几乎不留色：抬起时那点 platter 已经淡掉了。
                            drawRect(lensGlass.copy(alpha = 0.14f * liftState.value))
                        }
                    )
                    .drawWithContent {
                        drawContent()
                        // 光边和最上面那道高光压在玻璃之上，不然会被它的底色盖掉。
                        val radius = if (floating) {
                            size.minDimension / 2f
                        } else {
                            size.minDimension / 3f
                        }
                        if (lensHighlight != Color.Transparent) {
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    listOf(lensHighlight, Color.Transparent)
                                ),
                                size = Size(size.width, size.height * 0.40f),
                                cornerRadius = CornerRadius(radius)
                            )
                        }
                        if (lensEdge != Color.Transparent) {
                            drawRoundRect(
                                color = lensEdge,
                                cornerRadius = CornerRadius(radius),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
            }
        }
        if (lensed && lensGlassModifier != null) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(lensLeft.roundToInt(), lensTop.roundToInt()) }
                    .size(
                        with(density) { lensWidth.toDp() },
                        with(density) { lensHeight.toDp() }
                    )
                    .then(lensGlassModifier)
            )
        }

        // 图标与文字。抬起时拆成两份画，和 FlClash 的 `_LensContent` 一样：镜头外那份原尺寸，
        // 镜头里那份放大——内容本来就在同一行上，按镜头轮廓裁一刀就分开了。
        val entries: @Composable (Float) -> Unit = { boost ->
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = horizontalInset),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabs.forEachIndexed { index, tab ->
                    BarEntry(
                        tab = tab,
                        label = labels[index],
                        textStyle = textStyle,
                        selected = index == selectedIndex,
                        tinted = index == tintedIndex,
                        liftValue = boost,
                        interactive = interactive,
                        onClick = { onSelect(index) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        }
        if (lensed) {
            Box(
                modifier = Modifier.fillMaxSize().drawWithContent {
                    // `clipPath` 的 block receiver 是 DrawScope，而 `drawContent()` 只在
                    // ContentDrawScope 上：先把"画内容"这一步记下来再交给裁剪。
                    val content = this
                    val lensDraw: DrawScope.() -> Unit = { content.drawContent() }
                    clipPath(lensPath, ClipOp.Difference) { lensDraw() }
                }
            ) {
                entries(0f)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 这份是画出来的第二遍（镜头里那份），不该再报一遍语义。
                    .clearAndSetSemantics {}
                    .drawWithContent {
                        // 镜头里那一份：放大之后由这条轮廓裁住，边缘正好压在玻璃上。
                        val content = this
                        val lensDraw: DrawScope.() -> Unit = { content.drawContent() }
                        clipPath(lensPath) { lensDraw() }
                    }
            ) {
                entries(liftValue)
            }
        } else {
            entries(0f)
        }

        // 手指出那一圈柔光：压在内容之上，但峰值只有 0.06，不挡字。
        if (glowAt.isSpecified && glow > 0.001f) {
            Box(
                modifier = Modifier.fillMaxSize().drawBehind {
                    val strength = NAV_GLOW_PEAK * glow * glow
                    val reach = (NAV_GLOW_REACH * (1f + NAV_GLOW_GROWTH * glowSpread)).dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to Color.White.copy(alpha = strength),
                            1f to Color.Transparent,
                            center = glowAt,
                            radius = reach
                        ),
                        radius = reach,
                        center = glowAt
                    )
                }
            )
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
    /** 抬起值：FlClash 的 `_motion(1 + _lensMagnify * lift)` 就是拿它放大这一格的内容。 */
    liftValue: Float,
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
    // 照 `_lensMagnify = 0.16`：长按时这一格的图标+文字整体放大 16%，松手回到原尺寸。
    val contentScale = if (tinted) 1f + NAV_LENS_MAGNIFY * liftValue.coerceIn(0f, 1f) else 1f
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = contentScale
                scaleY = contentScale
            }
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                // A dock on its way out of the window answers no accessibility action either: the
                // tap that put it away belongs to the page, not to a destination nobody can see.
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
