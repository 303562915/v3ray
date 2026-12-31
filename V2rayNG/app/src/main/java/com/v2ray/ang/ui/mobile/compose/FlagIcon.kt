package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt

/** The drawable for a two-letter ISO region code, or null when the flag set has no such region. */
internal fun flagDrawableOf(code: String?): Int? =
    code?.trim()?.lowercase()?.let { flagDrawables[it] }

/** A circular flag drawn from the country-code vector set; draws nothing for an unknown code. */
@Composable
fun FlagIcon(
    code: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val res = remember(code) { flagDrawableOf(code) } ?: return
    val context = LocalContext.current
    // Reuse Android's compiled vector paths instead of composing every path of each visible flag.
    val painter = remember(context, res, LocalDensity.current) {
        val flag = requireNotNull(context.getDrawable(res))
        object : Painter() {
            override val intrinsicSize = Size(flag.intrinsicWidth.toFloat(), flag.intrinsicHeight.toFloat())

            override fun DrawScope.onDraw() {
                flag.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                flag.draw(drawContext.canvas.nativeCanvas)
            }
        }
    }
    Image(painter = painter, contentDescription = contentDescription, modifier = modifier)
}
