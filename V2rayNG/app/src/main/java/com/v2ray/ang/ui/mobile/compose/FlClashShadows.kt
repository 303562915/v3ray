package com.v2ray.ang.ui.mobile.compose

import android.graphics.BlurMaskFilter
import android.graphics.Paint as FrameworkPaint
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private data class ShadowSpec(
    val alpha: Int,
    val y: Float,
    val blur: Float,
    val spread: Float = 0f
)

// FlClash's DashboardShadows.e1 (lib/views/dashboard/style.dart). The values are CSS shadow
// parameters; Flutter and Android both turn a mask-filter radius into a sigma with the same
// 0.57735 * radius + 0.5 rule, so the same blur conversion keeps the two renderers aligned.
private val FlClashLightShadows = listOf(
    ShadowSpec(0x0D, 0.5f, 1f),
    ShadowSpec(0x0A, 2f, 6f),
    ShadowSpec(0x17, 12f, 32f, -6f)
)

private val FlClashDarkShadows = listOf(
    ShadowSpec(0x80, 1f, 2f),
    ShadowSpec(0x8C, 10f, 28f, -6f)
)

private val SettingsLightShadows = listOf(
    ShadowSpec(0x0C, 0.5f, 3f),
    ShadowSpec(0x08, 2f, 6f, -1f)
)

private val SettingsDarkShadows = listOf(
    ShadowSpec(0x36, 0.5f, 3f),
    ShadowSpec(0x28, 2f, 6f, -1f)
)

private fun flutterBlurRadius(cssBlur: Float): Float =
    if (cssBlur <= 1f) 0f else (cssBlur / 2f - 0.5f) / 0.57735f

/**
 * The soft multi-layer shadow FlClash puts under its cards. Compose's `shadow` modifier uses the
 * platform elevation shadow (a single tinted lift); this draws the reference's offset, blur and
 * spread layers directly so light and dark themes keep the same depth.
 */
@Composable
internal fun Modifier.flClashCardShadow(cornerRadius: Dp, subtle: Boolean = false): Modifier {
    val dark = LocalDarkTheme.current
    return drawBehind {
        val shadows = when {
            dark && subtle -> SettingsDarkShadows
            subtle -> SettingsLightShadows
            dark -> FlClashDarkShadows
            else -> FlClashLightShadows
        }
        val radius = cornerRadius.toPx().coerceAtLeast(0f)
        shadows.forEach { spec ->
            val spread = spec.spread.dp.toPx()
            val top = spec.y.dp.toPx() + spread
            val left = spread
            val right = size.width - spread
            val bottom = size.height + spec.y.dp.toPx() - spread
            if (right <= left || bottom <= top) return@forEach
            val path = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = left,
                        top = top,
                        right = right,
                        bottom = bottom,
                        topLeftCornerRadius = CornerRadius(radius, radius),
                        topRightCornerRadius = CornerRadius(radius, radius),
                        bottomRightCornerRadius = CornerRadius(radius, radius),
                        bottomLeftCornerRadius = CornerRadius(radius, radius)
                    )
                )
            }
            val blurPx = flutterBlurRadius(spec.blur).dp.toPx()
            val paint = FrameworkPaint().apply {
                isAntiAlias = true
                color = android.graphics.Color.argb(spec.alpha, 0, 0, 0)
                if (blurPx > 0f) {
                    maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
                }
            }
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawPath(path.asAndroidPath(), paint)
            }
        }
    }
}
