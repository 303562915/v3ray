package com.v2ray.ang.ui.mobile.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.abs

/**
 * The accent palette the theme page draws, one swatch per index of the stored
 * `PREF_THEME_SEED_COLOR`.
 *
 * Index 0 is the built-in FlClash palette (`#007AFF`) and means "no accent chosen". Indices 1–7
 * are the hues this app has always offered, kept byte for byte so an existing choice does not jump
 * when the setting is upgraded; 8–11 finish the iOS set the reference project (unicanta) offers.
 * Nothing here is recomputed at runtime.
 */
val themeSeedSwatches: List<Long> = listOf(
    0xFF007AFF, // built-in FlClash accent
    0xFFCB30E0, // purple
    0xFFFF2D55, // pink
    0xFFFF383C, // red
    0xFFFF8D28, // orange
    0xFFFFCC00, // yellow
    0xFF34C759, // green
    0xFF8E8E93, // gray
    0xFF009688, // teal
    0xFF3F51B5, // indigo
    0xFF00BCD4, // cyan
    0xFF673AB7, // deep purple
)

/** Default seed index; 0 means "use the built-in palette". */
const val THEME_SEED_DEFAULT = 0

/**
 * The swatches a page shows: the built-in twelve, then whatever accents the user added.
 *
 * A custom accent is appended, so its index is stable until something before it is removed — the
 * removal in [ThemeManager.removeCustomAccent] shifts the stored index along with the list so a
 * colour never silently becomes another one.
 */
fun themeAccentSwatches(custom: List<Long>): List<Long> = themeSeedSwatches + custom

/**
 * The hour at which the `auto` night mode turns dark, and the one at which it turns light again.
 *
 * A clock rule rather than the system's sunset switch: many ROMs ship no sunset switch, and the
 * ones that do follow the sun's position, which is not the same as "evening" for everybody.
 */
const val NIGHT_START_HOUR = 19
const val NIGHT_END_HOUR = 7

/** Whether an `auto` theme should be dark at [hour] (0–23). */
fun isNightAt(hour: Int): Boolean = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR

/**
 * [base] with its accent roles re-derived from [seed], the way the reference project does it: only
 * the accent roles move, so the paper the app is printed on stays FlClash's whatever accent is
 * chosen.
 *
 * The tones follow that project's relationship to its seed rather than Material's strict HCT
 * ladder: a light-mode primary lands in the 34–52% lightness band (bright enough to read as the
 * accent, dark enough for white ink on it), its container is the same hue washed out to near paper,
 * and the dark side mirrors it with a raised primary and a sunken container.
 */
fun accentColorScheme(
    seed: Color,
    dark: Boolean,
    style: ColorStyle = ColorStyle.VIVID
): ColorScheme {
    val base = if (dark) FlPalette.dark else FlPalette.light
    val hsl = seed.toHsl()
    // A near-grey seed has no hue to spread. Flooring the saturation on it would invent a colour
    // out of almost nothing — the grey swatch would come back blue — so a grey stays grey.
    val hue = hsl.hue
    val sat = when {
        style == ColorStyle.MONOCHROME || hsl.saturation < 0.08f -> 0f
        // Soft is the same hue, pulled towards the paper the app is printed on.
        style == ColorStyle.SOFT -> hsl.saturation.coerceAtLeast(0.45f) * 0.55f
        else -> hsl.saturation.coerceAtLeast(0.45f)
    }
    return if (!dark) {
        val primary = hsl(hue, sat, hsl.lightness.coerceIn(0.34f, 0.52f))
        base.copy(
            primary = primary,
            onPrimary = inkOn(primary),
            primaryContainer = hsl(hue, sat * 0.55f, 0.88f),
            onPrimaryContainer = hsl(hue, sat, 0.22f),
            inversePrimary = hsl(hue, sat, 0.72f),
            secondary = hsl(hue, sat * 0.42f, 0.36f),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = hsl(hue, sat * 0.55f, 0.82f),
            onSecondaryContainer = hsl(hue, sat * 0.80f, 0.20f),
            surfaceTint = primary
        )
    } else {
        val primary = hsl(hue, sat, hsl.lightness.coerceIn(0.60f, 0.78f))
        base.copy(
            primary = primary,
            onPrimary = inkOn(primary),
            primaryContainer = hsl(hue, sat * 0.75f, 0.30f),
            onPrimaryContainer = hsl(hue, sat * 0.60f, 0.90f),
            inversePrimary = hsl(hue, sat, 0.44f),
            secondary = hsl(hue, sat * 0.48f, 0.74f),
            onSecondary = hsl(hue, sat, 0.16f),
            secondaryContainer = hsl(hue, sat * 0.55f, 0.28f),
            onSecondaryContainer = hsl(hue, sat * 0.50f, 0.84f),
            surfaceTint = primary
        )
    }
}

/** Which ink reads on [fill]: near-black on the bright accents (amber, lime), white elsewhere. */
private fun inkOn(fill: Color): Color =
    if (fill.perceivedLuminance() > 0.45f) Color(0xFF16181D) else Color(0xFFFFFFFF)

/** Perceived brightness of a colour, 0–1: which ink a fill can carry. */
fun Color.perceivedLuminance(): Float = 0.299f * red + 0.587f * green + 0.114f * blue

/** `#RRGGBB`, the label of a swatch that carries no text of its own. */
fun Color.hexLabel(): String =
    "#" + (toArgb() and 0xFFFFFF).toString(16).padStart(6, '0').uppercase()

/** A colour as hue (0–360°), saturation and lightness (both 0–1). */
private data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

private fun Color.toHsl(): Hsl {
    val max = maxOf(red, green, blue)
    val min = minOf(red, green, blue)
    val lightness = (max + min) / 2f
    val delta = max - min
    if (delta <= 0f) return Hsl(0f, 0f, lightness)
    val saturation = if (lightness > 0.5f) delta / (2f - max - min) else delta / (max + min)
    val hue = when (max) {
        red -> (green - blue) / delta + if (green < blue) 6f else 0f
        green -> (blue - red) / delta + 2f
        else -> (red - green) / delta + 4f
    } * 60f
    return Hsl(hue, saturation, lightness)
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Color {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val chroma = (1f - abs(2f * l - 1f)) * s
    val second = chroma * (1f - abs((h / 60f) % 2f - 1f))
    val (r, g, b) = when {
        h < 60f -> Triple(chroma, second, 0f)
        h < 120f -> Triple(second, chroma, 0f)
        h < 180f -> Triple(0f, chroma, second)
        h < 240f -> Triple(0f, second, chroma)
        h < 300f -> Triple(second, 0f, chroma)
        else -> Triple(chroma, 0f, second)
    }
    val m = l - chroma / 2f
    return Color(r + m, g + m, b + m)
}
