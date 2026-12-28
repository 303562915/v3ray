package com.v2ray.ang.ui.mobile.compose.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import com.kyant.backdrop.Backdrop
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * The floating bottom bar from Kyant0/AndroidLiquidGlass's catalog example
 * (`com.kyant.backdrop.catalog.components.LiquidBottomTabs` and `LiquidBottomTab`, tag 2.0.2),
 * Apache-2.0.
 *
 * Deliberate differences from that example: [backdrop] may be null, in which case the bar draws a
 * plain surface instead of sampling the page (glass off, API below 31, or the docked style); the
 * theme comes from the app instead of the system; and [interactive] lets the host take a bar that
 * is sliding out of the window out of touch.
 */
internal val LocalLiquidBottomTabScale = staticCompositionLocalOf { { 1f } }

@Composable
fun RowScope.LiquidBottomTab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val scale = LocalLiquidBottomTabScale.current
    Column(
        modifier
            .clip(Capsule())
            .clickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                role = Role.Tab,
                onClick = onClick
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val scale = scale()
                scaleX = scale
                scaleY = scale
            },
        verticalArrangement = Arrangement.spacedBy(1f.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

@Composable
fun LiquidBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (index: Int) -> Unit,
    backdrop: Backdrop?,
    tabsCount: Int,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = false,
    interactive: Boolean = true,
    containerColor: Color = if (darkTheme) Color(0xFF121212) else Color(0xFFFAFAFA),
    selectionColor: Color = Color(0xFF0088FF).copy(alpha = 0.3f),
    accentColor: Color = if (darkTheme) Color(0xFF0091FF) else Color(0xFF0088FF),
    content: @Composable RowScope.() -> Unit
) {
    val tabsBackdrop = rememberLayerBackdrop()
    val selectedIndexState = rememberUpdatedState(selectedTabIndex())
    val selectedIndexProvider = rememberUpdatedState(selectedTabIndex)
    val onTabSelectedState = rememberUpdatedState(onTabSelected)

    BoxWithConstraints(
        modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8f.dp.toPx()) / tabsCount
        }
        val dragOffsetLimit = with(density) { 16.dp.toPx() }
        val tabWidthState = rememberUpdatedState(tabWidth)

        val offsetAnimation = remember { Animatable(0f) }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        var isDraggingOffset by remember { mutableStateOf(false) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val offset = if (isDraggingOffset) dragOffset else offsetAnimation.value
                val fraction = (offset / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4f.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val isLtrState = rememberUpdatedState(isLtr)
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember { mutableIntStateOf(selectedIndexState.value) }
        fun settlePanelOffset() {
            val releaseOffset = dragOffset
            animationScope.launch {
                offsetAnimation.snapTo(releaseOffset)
                isDraggingOffset = false
                offsetAnimation.animateTo(
                    0f,
                    spring(1f, 300f, 0.5f)
                )
            }
        }
        val dampedDragAnimation = remember(animationScope, density) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedIndexState.value.toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 70f / 54f,
                onDragStarted = {},
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    settlePanelOffset()
                },
                onDrag = { _, dragAmount ->
                    val width = tabWidthState.value
                    if (width > 0f) {
                        if (!isDraggingOffset) {
                            dragOffset = offsetAnimation.value
                            isDraggingOffset = true
                        }
                        snapValue(
                            (targetValue + dragAmount.x / width * if (isLtrState.value) 1f else -1f)
                                .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                        )
                        dragOffset = (dragOffset + dragAmount.x)
                            .coerceIn(-dragOffsetLimit, dragOffsetLimit)
                    }
                }
            )
        }
        LaunchedEffect(Unit) {
            snapshotFlow { selectedIndexProvider.value() }
                .collectLatest { index ->
                    currentIndex = index
                }
        }
        LaunchedEffect(dampedDragAnimation) {
            snapshotFlow { currentIndex }
                .drop(1)
                .collectLatest { index ->
                    dampedDragAnimation.animateToValue(index.toFloat())
                    onTabSelectedState.value(index)
                }
        }

        val glassTint = if (darkTheme) {
            lerp(containerColor, Color.White, 0.08f).copy(alpha = 0.48f)
        } else {
            Color.White.copy(alpha = 0.576f)
        }
        Row(
            Modifier
                .graphicsLayer {
                    translationX = panelOffset
                }
                .then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = backdrop,
                            shape = { Capsule() },
                            effects = {
                                vibrancy()
                                blur(15.6f.dp.toPx())
                            },
                            highlight = null,
                            shadow = null,
                            onDrawSurface = { drawRect(glassTint) }
                        )
                    } else {
                        Modifier.background(containerColor, Capsule())
                    }
                )
                .height(62f.dp)
                .fillMaxWidth()
                .padding(4f.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )

        if (backdrop != null) {
            CompositionLocalProvider(
                LocalLiquidBottomTabScale provides { 1f }
            ) {
                Row(
                    Modifier
                        .clearAndSetSemantics {}
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer {
                            translationX = panelOffset
                        }
                        .height(54f.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 4f.dp)
                        .graphicsLayer(colorFilter = ColorFilter.tint(accentColor)),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content
                )
            }
        }

        Box(
            Modifier
                .padding(horizontal = 4f.dp)
                .graphicsLayer {
                    translationX =
                        if (isLtr) dampedDragAnimation.value * tabWidth + panelOffset
                        else size.width - (dampedDragAnimation.value + 1f) * tabWidth + panelOffset
                }
                .then(
                    if (backdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                            shape = { Capsule() },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                lens(
                                    4.3f.dp.toPx() * progress,
                                    5.5f.dp.toPx() * progress,
                                    chromaticAberration = false
                                )
                            },
                            highlight = {
                                val progress = dampedDragAnimation.pressProgress
                                Highlight.Default.copy(alpha = progress * 0.55f)
                            },
                            shadow = {
                                val progress = dampedDragAnimation.pressProgress
                                Shadow(alpha = progress * 0.25f)
                            },
                            innerShadow = {
                                val progress = dampedDragAnimation.pressProgress
                                InnerShadow(
                                    radius = 4f.dp * progress,
                                    alpha = progress * 0.2f
                                )
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                val velocity = dampedDragAnimation.velocity / 10f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                drawRect(selectionColor, alpha = 1f - progress)
                                drawRect(Color.Black.copy(alpha = 0.02f * progress))
                            }
                        )
                    } else {
                        Modifier.background(selectionColor, Capsule())
                    }
                )
                .height(54f.dp)
                .fillMaxWidth(1f / tabsCount)
        )

        // One touch target over the whole bar: the finger drives the selection pill directly, so a
        // drag that starts anywhere on the bar follows the finger one to one.
        Box(
            Modifier
                .matchParentSize()
                .pointerInput(interactive, tabsCount, isLtr) {
                    if (!interactive) return@pointerInput
                    val pad = 4.dp.toPx()
                    val innerWidth = (size.width - pad * 2f).coerceAtLeast(1f)
                    val slot = innerWidth / tabsCount
                    fun valueAt(x: Float): Float {
                        val local = if (isLtr) x - pad else size.width - pad - x
                        return (local / slot - 0.5f).coerceIn(0f, (tabsCount - 1).toFloat())
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        dragOffset = offsetAnimation.value
                        isDraggingOffset = true
                        dampedDragAnimation.press()
                        var released = false
                        try {
                            dampedDragAnimation.snapValue(
                                valueAt(down.position.x).roundToInt()
                                    .coerceIn(0, tabsCount - 1).toFloat()
                            )
                            var lastX = down.position.x
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    val target = valueAt(change.position.x).roundToInt()
                                        .coerceIn(0, tabsCount - 1)
                                    val selectionChanged = target != currentIndex
                                    currentIndex = target
                                    if (!selectionChanged) {
                                        dampedDragAnimation.animateToValue(target.toFloat())
                                        onTabSelectedState.value(target)
                                    }
                                    settlePanelOffset()
                                    released = true
                                    break
                                }
                                val dx = change.position.x - lastX
                                lastX = change.position.x
                                change.consume()
                                dampedDragAnimation.snapValue(valueAt(change.position.x))
                                dragOffset = (dragOffset + dx)
                                    .coerceIn(-16.dp.toPx(), 16.dp.toPx())
                            }
                        } finally {
                            if (!released) {
                                dampedDragAnimation.animateToValue(currentIndex.toFloat())
                                settlePanelOffset()
                            }
                        }
                    }
                }
        )
    }
}
