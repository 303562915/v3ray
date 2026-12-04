package com.v2ray.ang.ui.mobile.compose

import android.graphics.Color as AndroidColor
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * Accent seeds, in the order the theme page draws its swatches: the twelve the reference app
 * ships, same hues, same order.
 *
 * Index 0 is FlClash's own `#007AFF` — the seed the built-in [FlPalette] was generated from — so a
 * fresh install draws exactly the stock scheme until someone picks another swatch.
 */
val themeSeedSwatches: List<Long> = listOf(
    0xFF007AFF, // blue — the built-in palette
    0xFFF44336, // red
    0xFFFF9800, // orange
    0xFFFFC107, // amber
    0xFFCDDC39, // lime
    0xFF4CAF50, // green
    0xFF009688, // teal
    0xFF00BCD4, // cyan
    0xFF3F51B5, // indigo
    0xFF9C27B0, // purple
    0xFF673AB7, // deep purple
    0xFFE91E63, // pink
)

/** Default seed index; 0 means "use the built-in palette". */
const val THEME_SEED_DEFAULT = 0

/**
 * The seed behind each swatch index.
 *
 * Index 0 keeps the built-in palette and never reaches [themedColorScheme]; the entry is here only
 * so this list lines up with [themeSeedSwatches] and a stored index always means the same colour.
 */
val themeSeedPalette: List<Long> = themeSeedSwatches

/** Perceived brightness of a colour, 0–1: which ink a fill can carry. */
fun Color.perceivedLuminance(): Float = 0.299f * red + 0.587f * green + 0.114f * blue

/** `#RRGGBB`, the label of a swatch that carries no text of its own. */
fun Color.hexLabel(): String =
    "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

private fun tone(hue: Float, saturation: Float, value: Float): Color {
    val hsv = floatArrayOf(
        ((hue % 360f) + 360f) % 360f,
        saturation.coerceIn(0f, 1f),
        value.coerceIn(0f, 1f),
    )
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun hueOf(color: Color): Float {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(color.toArgb(), hsv)
    return hsv[0]
}

/**
 * Build a Material 3 scheme from one accent colour.
 *
 * The tonal mapping is a compact approximation of HCT: containers stay low-saturation, text on
 * containers keeps enough contrast, and neutral surfaces stay neutral so lists stay readable.
 */
fun themedColorScheme(
    seed: Color,
    dark: Boolean,
    pureBlack: Boolean,
): ColorScheme {
    val hue = hueOf(seed)
    val tertiaryHue = hue + 60f

    return if (dark) {
        val surface = if (pureBlack) Color(0xFF000000) else Color(0xFF1C1B1F)
        darkColorScheme(
            primary = tone(hue, 0.72f, 0.82f),
            onPrimary = tone(hue, 0.62f, 0.16f),
            primaryContainer = tone(hue, 0.62f, 0.34f),
            onPrimaryContainer = tone(hue, 0.50f, 0.93f),
            secondary = tone(hue, 0.42f, 0.74f),
            onSecondary = tone(hue, 0.38f, 0.18f),
            secondaryContainer = tone(hue, 0.38f, 0.30f),
            onSecondaryContainer = tone(hue, 0.32f, 0.91f),
            tertiary = tone(tertiaryHue, 0.44f, 0.74f),
            onTertiary = tone(tertiaryHue, 0.40f, 0.16f),
            tertiaryContainer = tone(tertiaryHue, 0.36f, 0.30f),
            onTertiaryContainer = tone(tertiaryHue, 0.30f, 0.90f),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            background = surface,
            onBackground = Color(0xFFE6E1E5),
            surface = surface,
            onSurface = Color(0xFFE6E1E5),
            surfaceVariant = Color(0xFF49454F),
            onSurfaceVariant = Color(0xFFCAC4D0),
            outline = Color(0xFF938F99),
            outlineVariant = Color(0xFF49454F),
            inverseSurface = Color(0xFFE6E1E5),
            inverseOnSurface = Color(0xFF1C1B1F),
            inversePrimary = tone(hue, 0.62f, 0.42f),
            scrim = Color(0xFF000000),
            surfaceTint = tone(hue, 0.72f, 0.82f),
            surfaceContainerLowest = if (pureBlack) Color(0xFF000000) else Color(0xFF0F0F12),
            surfaceContainerLow = if (pureBlack) Color(0xFF0A0A0C) else Color(0xFF1A191D),
            surfaceContainer = if (pureBlack) Color(0xFF101013) else Color(0xFF1E1D21),
            surfaceContainerHigh = if (pureBlack) Color(0xFF16161A) else Color(0xFF282729),
            surfaceContainerHighest = if (pureBlack) Color(0xFF1E1E22) else Color(0xFF333234),
        )
    } else {
        lightColorScheme(
            primary = tone(hue, 0.78f, 0.58f),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = tone(hue, 0.30f, 0.92f),
            onPrimaryContainer = tone(hue, 0.55f, 0.18f),
            secondary = tone(hue, 0.40f, 0.48f),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = tone(hue, 0.26f, 0.92f),
            onSecondaryContainer = tone(hue, 0.45f, 0.20f),
            tertiary = tone(tertiaryHue, 0.40f, 0.46f),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = tone(tertiaryHue, 0.24f, 0.92f),
            onTertiaryContainer = tone(tertiaryHue, 0.44f, 0.18f),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF1C1B1F),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF1C1B1F),
            surfaceVariant = Color(0xFFE7E0EC),
            onSurfaceVariant = Color(0xFF49454F),
            outline = Color(0xFF79747E),
            outlineVariant = Color(0xFFCAC4D0),
            inverseSurface = Color(0xFF313033),
            inverseOnSurface = Color(0xFFF4EFF4),
            inversePrimary = tone(hue, 0.55f, 0.78f),
            scrim = Color(0xFF000000),
            surfaceTint = tone(hue, 0.78f, 0.58f),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF7F7F9),
            surfaceContainer = Color(0xFFF1F1F3),
            surfaceContainerHigh = Color(0xFFEBEBEE),
            surfaceContainerHighest = Color(0xFFE5E5E9),
        )
    }
}
