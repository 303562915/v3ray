package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.v2ray.ang.ui.mobile.main.component.isGlassBackdropSupported

/**
 * A top-bar action rendered with the Kyant backdrop effect.
 *
 * The caller must pass a backdrop recorded from a layer that does NOT contain this button. The
 * official catalog attaches its backdrop to the background image and draws buttons as siblings,
 * which is what keeps the RenderEffect path from sampling itself and crashing in vendor
 * RenderThread code. Without a backdrop (glass off, or API < 31) this falls back to the plain
 * Material surface.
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
    val isDarkTheme = LocalDarkTheme.current
    val activeBackdrop = backdrop?.takeIf {
        liquidGlass.isGlass && isGlassBackdropSupported()
    }
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
        alpha = if (isDarkTheme) {
            liquidGlass.tintAlphaDark * liquidGlass.paneAlpha
        } else {
            liquidGlass.tintAlphaLight * liquidGlass.paneAlpha
        }
    )

    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (activeBackdrop != null) {
                        Modifier.drawBackdrop(
                            backdrop = activeBackdrop,
                            shape = { CircleShape },
                            effects = {
                                colorControls(
                                    saturation = if (isDarkTheme) 1.925f else 2.1f
                                )
                                blur(
                                    liquidGlass.blur.toPx() *
                                        (1f + 0.15f * (1f - liquidGlass.paneAlpha))
                                )
                                lens(
                                    liquidGlass.lens.toPx(),
                                    liquidGlass.lens.toPx(),
                                    chromaticAberration = liquidGlass.chromaticAberration,
                                )
                            },
                            highlight = { Highlight.Default },
                            onDrawSurface = { drawRect(surfaceColor) },
                        )
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painter,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
