package com.v2ray.ang.ui.mobile.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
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
    Image(painter = rememberVectorResource(res), contentDescription = contentDescription, modifier = modifier)
}

/** Draw static icons and flags from Android's compiled vector paths. Each icon owns its tint. */
@Composable
internal fun rememberVectorResource(@DrawableRes res: Int): Painter {
    val context = LocalContext.current
    return remember(context, res, LocalConfiguration.current) {
        val drawable = requireNotNull(context.getDrawable(res)).mutate()
        object : Painter() {
            override val intrinsicSize = Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())

            override fun applyColorFilter(colorFilter: ColorFilter?): Boolean {
                drawable.colorFilter = colorFilter?.asAndroidColorFilter()
                return true
            }

            override fun DrawScope.onDraw() {
                drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
                drawable.draw(drawContext.canvas.nativeCanvas)
            }
        }
    }
}
