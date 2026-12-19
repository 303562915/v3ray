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
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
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
    val activeBackdrop = backdrop?.takeIf {
        liquidGlass.isGlass && isGlassBackdropSupported()
    }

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
                                // Same values as the catalog's LiquidButton: a light 2 dp
                                // frost and a 12 x 24 dp lens, without the bottom bar's heavy
                                // 16 dp blur / 36 dp lens that made the small button murky.
                                vibrancy()
                                blur(2f.dp.toPx())
                                lens(
                                    12f.dp.toPx(),
                                    24f.dp.toPx(),
                                    chromaticAberration = liquidGlass.chromaticAberration
                                )
                            },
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
