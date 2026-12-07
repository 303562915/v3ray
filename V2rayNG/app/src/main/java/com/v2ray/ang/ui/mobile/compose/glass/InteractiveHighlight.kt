package com.v2ray.ang.ui.mobile.compose.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The soft light that follows the finger across a glass surface.
 *
 * Ported from [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
 * (`com.kyant.backdrop.catalog.utils.InteractiveHighlight`, tag 2.0.2), which paints it with an
 * AGSL runtime shader on API 33+ and a flat white wash below that.
 *
 * This port paints it with a radial gradient on every version instead. A radial gradient's falloff
 * and the reference shader's `smoothstep(radius, radius * 0.5, distance)` are both monotonic in the
 * distance to the finger, so the highlight reads the same; what is given up is the shader's exact
 * curve, and what is gained is that the effect no longer disappears on the API 24–32 range this app
 * still supports, with no `@RequiresApi` guard or `isRuntimeShaderSupported` branch here. The
 * surface it draws on is a few dozen dp tall, far inside what a gradient brush can carry.
 *
 * [position] maps the animated finger position into the drawn surface, so a bar that also slides
 * horizontally can keep the light under the finger.
 */
class InteractiveHighlight(
    val animationScope: CoroutineScope,
    /** The light's peak white alpha at full press; the iOS tab bar's is about 6 %. */
    private val peakAlpha: Float = 0.15f,
    /** Its radius as a fraction of the surface's shortest side; the reference reaches 28 dp. */
    private val reachFraction: Float = 0.9f,
    val position: (size: Size, offset: Offset) -> Offset = { _, offset -> offset }
) {

    private val pressProgressAnimationSpec = spring(0.5f, 300f, 0.001f)
    private val positionAnimationSpec = spring(0.5f, 300f, Offset.VisibilityThreshold)

    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val positionAnimation =
        Animatable(Offset.Zero, Offset.VectorConverter, Offset.VisibilityThreshold)

    private var startPosition = Offset.Zero

    val pressProgress: Float get() = pressProgressAnimation.value
    val offset: Offset get() = positionAnimation.value - startPosition

    val modifier: Modifier =
        Modifier.drawWithContent {
            val progress = pressProgressAnimation.value
            if (progress > 0f) {
                // A light the size of the surface, not 1.5x it: the old reach overshot the bar,
                // and any of it that landed on a caller without a matching clip showed up as a
                // halo outside the glass.
                val reach = size.minDimension * reachFraction
                val target = position(size, positionAnimation.value)
                drawRect(
                    brush = Brush.radialGradient(
                        0f to Color.White.copy(alpha = peakAlpha * progress),
                        1f to Color.Transparent,
                        center = Offset(
                            target.x.coerceIn(0f, size.width),
                            target.y.coerceIn(0f, size.height)
                        ),
                        radius = reach
                    )
                )
            }

            drawContent()
        }

    val gestureModifier: Modifier =
        Modifier.pointerInput(animationScope) {
            inspectDragGestures(
                onDragStart = { down ->
                    startPosition = down.position
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
                        launch { positionAnimation.snapTo(startPosition) }
                    }
                },
                onDragEnd = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                },
                onDragCancel = {
                    animationScope.launch {
                        launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
                        launch { positionAnimation.animateTo(startPosition, positionAnimationSpec) }
                    }
                }
            ) { change, _ ->
                animationScope.launch { positionAnimation.snapTo(change.position) }
            }
        }
}
