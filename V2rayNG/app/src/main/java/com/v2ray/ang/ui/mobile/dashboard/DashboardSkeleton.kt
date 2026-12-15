package com.v2ray.ang.ui.mobile.dashboard

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * A loading placeholder: a plain rounded block, drawn where a figure is not known yet, so a value
 * that is merely still loading never reads as "nothing here".
 *
 * It is deliberately still. A sweeping highlight made a page that waits for a probe look busy —
 * several placeholders flashed at different phases and the card read as unstable rather than as
 * pending. A single flat tone says the same thing without attracting the eye, and it costs no
 * animation frame: nothing is drawn again while the value is missing.
 */
@Composable
internal fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(6.dp),
    /**
     * Unused. Kept because the cards pass the sweep phase they used to share; a static block has no
     * phase to read, and threading the removal through every call site would churn files this task
     * does not own.
     */
    @Suppress("UNUSED_PARAMETER") sweepState: State<Float>? = null,
) {
    val base = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(
        modifier = modifier
            .clip(shape)
            .drawBehind { drawRect(base) }
    )
}
