package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** How long one shimmer sweep takes; FlClash uses a comparable pace for its skeletons. */
private const val SHIMMER_MS = 1_100

/**
 * A loading placeholder: a rounded block with a highlight sweeping across it, drawn where a figure
 * is not known yet. The home page uses it instead of a dash so a value that is merely still loading
 * never reads as "nothing here".
 *
 * An infinite transition is created only where a skeleton is actually shown, so a page that has
 * all its figures runs no extra animation.
 */
@Composable
internal fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    sweepState: State<Float>? = null,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlight = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
    val activeSweep = sweepState ?: rememberInfiniteTransition(
        label = "skeleton"
    ).animateFloat(
        initialValue = -1f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SHIMMER_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "skeletonSweep"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind {
                if (size.width <= 0f || size.height <= 0f) return@drawBehind
                val sweep = activeSweep.value
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(base, highlight, base),
                        start = Offset(size.width * (sweep - 0.6f), 0f),
                        end = Offset(size.width * (sweep + 0.6f), size.height)
                    )
                )
            }
    )
}
