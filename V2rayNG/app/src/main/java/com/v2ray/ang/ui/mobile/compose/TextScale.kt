package com.v2ray.ang.ui.mobile.compose

import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * The multiplier the theme page asks for, 1 when the setting is off.
 *
 * [Typography.scaledBy] covers everything drawn through `MaterialTheme.typography`, but a handful
 * of components size their own text (the dock label, the group tabs, the search field). Those read
 * this local, so one setting moves all of the app's text instead of most of it.
 */
val LocalTextScale = staticCompositionLocalOf { 1f }

/**
 * The receiver with every text style's size and line height multiplied by [scale].
 *
 * This is the second multiplier on top of the platform's own: the system already turns the user's
 * font-size choice into a `fontScale` the whole app inherits, and this one is the app-internal step
 * the theme page offers (see `TextScaleRange`). Both are applied, so the setting only ever nudges
 * the type scale around its default rather than replacing it.
 *
 * Only `sp` units are scaled. A slot whose size or line height is [TextUnit.Unspecified] is passed
 * through untouched — `TextUnit.times` throws on an unspecified unit, and a caller that never set a
 * size should keep inheriting one. `em` values are passed through too, because they resolve
 * against whatever size the surrounding text sets. Every other property of a style — its weight,
 * letter spacing and font family — is carried over as is.
 */
fun Typography.scaledBy(scale: Float): Typography {
    if (scale == 1f) return this
    return Typography(
        displayLarge = displayLarge.scaled(scale),
        displayMedium = displayMedium.scaled(scale),
        displaySmall = displaySmall.scaled(scale),
        headlineLarge = headlineLarge.scaled(scale),
        headlineMedium = headlineMedium.scaled(scale),
        headlineSmall = headlineSmall.scaled(scale),
        titleLarge = titleLarge.scaled(scale),
        titleMedium = titleMedium.scaled(scale),
        titleSmall = titleSmall.scaled(scale),
        bodyLarge = bodyLarge.scaled(scale),
        bodyMedium = bodyMedium.scaled(scale),
        bodySmall = bodySmall.scaled(scale),
        labelLarge = labelLarge.scaled(scale),
        labelMedium = labelMedium.scaled(scale),
        labelSmall = labelSmall.scaled(scale),
    )
}

/** `1.15` → "115%"; the multiplier the settings row shows. */
fun formatScalePercent(scale: Float): String = "${(scale * 100f).roundToInt()}%"

/** [scaleSp] applied to both the size and the line height, leaving the rest of the style alone. */
private fun TextStyle.scaled(scale: Float): TextStyle =
    copy(fontSize = fontSize.scaleSp(scale), lineHeight = lineHeight.scaleSp(scale))

/** The size multiplied by [scale], or the unit itself when it is not a concrete sp value. */
private fun TextUnit.scaleSp(scale: Float): TextUnit =
    if (isSp) (value * scale).sp else this
