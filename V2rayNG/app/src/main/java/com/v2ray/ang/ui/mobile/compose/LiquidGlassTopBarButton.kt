package com.v2ray.ang.ui.mobile.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.v2ray.ang.ui.mobile.main.component.isGlassBackdropSupported

/** FlClash's bar icon button (TonalButtonSize.bar): a 44 dp pane with a 24 dp glyph. */
private val TOP_BAR_BUTTON_SIZE = 44.dp
private val TOP_BAR_GLYPH_SIZE = 24.dp

/** FlClash's ElasticPress spring: stiffness 311, damping ratio 0.593, swelling 25% while held. */
private const val TOP_BAR_PRESS_DAMPING = 0.593f
private const val TOP_BAR_PRESS_STIFFNESS = 311f
private const val TOP_BAR_PRESS_GROWTH = 1.25f

/** `LiquidGlassStyle.regular` light tint, 0x8AFDFDFD. */
private val TOP_BAR_LIGHT_TINT = Color(0x8AFDFDFD)

private val LocalTopBarPressSource = staticCompositionLocalOf<MutableInteractionSource?> { null }

/**
 * FlClash's `LiquidGlassStyle.regular` pane in Kyant's backdrop: 2.5 dp frost, a 12 x 24 dp lens,
 * vibrancy, the light tint (`#8AFDFDFD`, dark: surfaceContainer lifted seven tone steps at 62%).
 * `highlight = null` and `shadow = null` drop Kyant's bright rim and default black drop shadow;
 * FlClash's own rim is redrawn in `onDrawFront` as the top/bottom white shine, the 0.67 dp dark
 * hairline (darkest at the sides) and no drop shadow.
 */
@Composable
private fun Modifier.topBarGlass(
    backdrop: Backdrop?,
    liquidGlass: LiquidGlass,
    shape: Shape = CircleShape,
): Modifier {
    val darkTheme = LocalDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    val activeBackdrop = backdrop?.takeIf {
        liquidGlass.isGlass && isGlassBackdropSupported()
    }
    if (activeBackdrop == null) {
        return this.clip(shape).background(scheme.surfaceContainerHigh)
    }
    val tint = if (darkTheme) {
        lerp(scheme.surfaceContainer, Color.White, 0.08f).copy(alpha = 0.62f)
    } else {
        TOP_BAR_LIGHT_TINT
    }
    val sideDarken = 0.75f * 0.298f
    val flatDarken = if (darkTheme) 0f else 0.25f * 0.298f
    return this.drawBackdrop(
        backdrop = activeBackdrop,
        shape = { shape },
        effects = {
            vibrancy()
            blur(2.5f.dp.toPx())
            lens(12f.dp.toPx(), 24f.dp.toPx())
        },
        highlight = null,
        shadow = null,
        onDrawSurface = { drawRect(tint) },
        onDrawFront = {
            val outline = shape.createOutline(size, layoutDirection, this)
            // FlClash's rim shine: rim 0.28, 1.2 dp, lighting the top and bottom of the rim only
            // (facing = normal.y^2), screened on in white.
            drawOutline(
                outline = outline,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.28f),
                        Color.Transparent,
                        Color.White.copy(alpha = 0.28f)
                    )
                ),
                style = Stroke(width = 1.2f.dp.toPx()),
                blendMode = BlendMode.Plus
            )
            // FlClash's dark hairline: 0.67 dp, kLineCap 0.298 darkening, hairlineSide 0.75 at the
            // sides and hairline 0.25 (0 in dark) along the top and bottom.
            drawOutline(
                outline = outline,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = sideDarken),
                        Color.Black.copy(alpha = flatDarken),
                        Color.Black.copy(alpha = sideDarken)
                    )
                ),
                style = Stroke(width = 0.67f.dp.toPx())
            )
        }
    )
}

/**
 * A top-bar action rendered with FlClash's liquid glass button: a 44 dp pane carrying a 24 dp
 * glyph, regular glass style (frost, lens, vibrancy, tint), swelling on press.
 *
 * The caller must pass a backdrop recorded from a layer that does NOT contain this button. Without
 * a backdrop (glass off, or API < 31) this falls back to a filled surface pill.
 */
@Composable
internal fun LiquidGlassTopBarButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    backdrop: Backdrop?,
    liquidGlass: LiquidGlass,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) TOP_BAR_PRESS_GROWTH else 1f,
        animationSpec = spring(
            dampingRatio = TOP_BAR_PRESS_DAMPING,
            stiffness = TOP_BAR_PRESS_STIFFNESS
        ),
        label = "topBarButtonPress"
    )
    Box(
        modifier = modifier
            .size(TOP_BAR_BUTTON_SIZE)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .topBarGlass(backdrop = backdrop, liquidGlass = liquidGlass)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(TOP_BAR_GLYPH_SIZE)
        )
    }
}

/**
 * FlClash's `TonalButtonGroup`: several 44 dp bar actions sharing one glass pane. The whole pill
 * swells on press, while each glyph keeps its own 44 dp touch target.
 */
@Composable
internal fun LiquidGlassTopBarGroup(
    backdrop: Backdrop?,
    liquidGlass: LiquidGlass,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) TOP_BAR_PRESS_GROWTH else 1f,
        animationSpec = spring(
            dampingRatio = TOP_BAR_PRESS_DAMPING,
            stiffness = TOP_BAR_PRESS_STIFFNESS
        ),
        label = "topBarGroupPress"
    )
    CompositionLocalProvider(LocalTopBarPressSource provides interactionSource) {
        Row(
            modifier = modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .topBarGlass(backdrop = backdrop, liquidGlass = liquidGlass),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/** One 44 dp action inside [LiquidGlassTopBarGroup]; the group supplies the glass and the swell. */
@Composable
internal fun LiquidGlassTopBarGroupButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    enabled: Boolean = true,
) {
    val interactionSource = LocalTopBarPressSource.current ?: remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(TOP_BAR_BUTTON_SIZE)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(TOP_BAR_GLYPH_SIZE)
        )
    }
}
