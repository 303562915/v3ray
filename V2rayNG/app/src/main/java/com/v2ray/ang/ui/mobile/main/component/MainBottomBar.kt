package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.RoundedRectangle
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveDark
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveLight
import com.v2ray.ang.ui.mobile.main.MainAction
import kotlinx.coroutines.launch

private val KNOB_SIZE = 56.dp

/** Diameter of the floating container: the knob plus an even rim, so the knob stays one-hand reachable. */
private val BAR_SIZE = KNOB_SIZE + 16.dp

/** Half the container, so the slab reads as a circle rather than a rounded square. */
private val BAR_RADIUS = BAR_SIZE / 2

/** Blur radius of the floating bar's glass. */
private val GLASS_BLUR = 12.dp

/** Lens refraction strength of the glass rim. */
private val GLASS_LENS = 18.dp

/** Hairline rim width, kept for the non-glass fallback. */
private val GLASS_HAIRLINE = 0.7.dp

/** Tint laid over the bar while the service is running, so the button carries the state color. */
private const val TRACK_ACTIVE_TINT = 0.14f

/**
 * Connect button of the node tab: a round floating knob that starts and stops the service.
 *
 * The connection state and the delay test live on the home dashboard, so this bar carries neither a
 * status message nor a tap-to-test target; it stays a single button next to the node list. While the
 * service runs the slab is tinted with the state color and its rim picks that color up. The knob is
 * centred, so it needs no layout-direction special casing.
 *
 * The slab is liquid glass drawn from [backdrop]; below API 31 there is no RenderEffect support and
 * it falls back to a solid surface.
 */
@Composable
fun MainBottomBar(
    isRunning: Boolean,
    isDarkTheme: Boolean,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
    glassEnabled: Boolean = true,
    /** False when the host already reserves the navigation-bar inset (for example above a tab bar). */
    navigationInsets: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val rotationAnim = remember { Animatable(0f) }

    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val glassActive = glassEnabled && backdrop != null && isGlassBackdropSupported()
    val containerColor = surfaceColor.copy(alpha = if (isDarkTheme) 0.62f else 0.55f)
    val rimColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.60f)
    }
    // While connected the bar itself carries the state color, like FlClash's connect button, so the
    // running state is readable without looking at the knob.
    val activeTint = colorFabActive.copy(alpha = TRACK_ACTIVE_TINT)
    val trackRimColor = if (isRunning) colorFabActive.copy(alpha = 0.45f) else rimColor
    val knobInset = (BAR_SIZE - KNOB_SIZE) / 2

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            rotationAnim.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .then(
                if (navigationInsets) {
                    Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                } else {
                    Modifier
                }
            )
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(BAR_SIZE)
        ) {
            if (glassActive && backdrop != null) {
                // Frosted, refracted glass: the slab reads as one piece of material even while the
                // node list scrolls underneath it.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedRectangle(BAR_RADIUS) },
                            effects = {
                                vibrancy()
                                blur(GLASS_BLUR.toPx())
                                lens(GLASS_BLUR.toPx(), GLASS_LENS.toPx())
                            },
                            highlight = { Highlight.Default },
                            shadow = { Shadow(radius = 16.dp, alpha = 0.35f) },
                            onDrawSurface = { drawRect(containerColor) }
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(surfaceColor)
                )
            }
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(activeTint)
                )
            }
            if (!glassActive) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(width = GLASS_HAIRLINE, color = trackRimColor, shape = CircleShape)
                )
            }
            FloatingActionButton(
                onClick = {
                    if (!isRunning) {
                        scope.launch {
                            rotationAnim.animateTo(
                                targetValue = 720f,
                                animationSpec = tween(durationMillis = 3000)
                            )
                        }
                    }
                    onAction(MainAction.ToggleService)
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(knobInset)
                    .size(KNOB_SIZE),
                shape = CircleShape,
                containerColor = if (isRunning) colorFabActive
                else if (isDarkTheme) colorFabInactiveDark
                else colorFabInactiveLight
            ) {
                Icon(
                    painter = if (isRunning) painterResource(R.drawable.ic_stop_24dp)
                    else painterResource(R.drawable.ic_play_24dp),
                    contentDescription = stringResource(
                        if (isRunning) R.string.acc_stop else R.string.acc_start
                    ),
                    tint = Color.White,
                    modifier = Modifier
                        .size(24.dp)
                        .graphicsLayer { rotationZ = rotationAnim.value }
                )
            }
        }
    }
}
