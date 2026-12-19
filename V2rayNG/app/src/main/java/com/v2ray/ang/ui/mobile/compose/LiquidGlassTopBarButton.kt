package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.dp

/**
 * A top-bar action with a glass-like surface that does not use RenderEffect/backdrop capture.
 *
 * The backdrop path can crash in vendor RenderThread code on some devices. Keeping the top-bar
 * action on a Compose-drawn gradient means the app can still start and every action stays usable;
 * the bottom navigation bar keeps its existing backdrop implementation.
 */
@Composable
internal fun LiquidGlassTopBarButton(
    onClick: () -> Unit,
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(48.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.surfaceBright.copy(alpha = 0.96f),
                            scheme.surfaceContainerHigh.copy(alpha = 0.82f),
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = scheme.onSurface.copy(alpha = 0.14f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(22.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                scheme.surfaceBright.copy(alpha = 0.55f),
                                scheme.surfaceBright.copy(alpha = 0f),
                            )
                        ),
                        CircleShape,
                    )
            )
            Icon(
                painter = painter,
                contentDescription = contentDescription,
                tint = scheme.onSurface,
            )
        }
    }
}
