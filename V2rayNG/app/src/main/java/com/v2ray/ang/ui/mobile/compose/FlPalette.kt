package com.v2ray.ang.ui.mobile.compose

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * FlClash's palette, the one the workspace's unicanta project draws with: a vivid scheme seeded
 * with iOS blue `#007AFF`, surfaces that step *up* with height instead of down, and fixed values
 * so the app looks the same on every phone instead of following the wallpaper.
 *
 * The numbers are precomputed from that seed (no colour math at startup). Dynamic colour, when the
 * user turns it on, replaces the whole scheme with the wallpaper's.
 */
object FlPalette {
    /** The accent FlClash ships as its default. */
    val seed = Color(0xFF007AFF)

    val light: ColorScheme = lightColorScheme(
        primary = Color(0xFF007AFF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD8E2FF),
        onPrimaryContainer = Color(0xFF0E448E),
        inversePrimary = Color(0xFFADC6FF),
        secondary = Color(0xFF405E96),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFACC6FF),
        onSecondaryContainer = Color(0xFF11346B),
        tertiary = Color(0xFF801AA4),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFA949CD),
        onTertiaryContainer = Color(0xFFFFFFFF),
        background = Color(0xFFEFEDF0),
        onBackground = Color(0xFF181C23),
        surface = Color(0xFFEFEDF0),
        onSurface = Color(0xFF181C23),
        onSurfaceVariant = Color(0xFF414755),
        surfaceTint = Color(0xFF007AFF),
        inverseSurface = Color(0xFF2D3039),
        inverseOnSurface = Color(0xFFEEF0FC),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        outline = Color(0xFF717786),
        outlineVariant = Color(0xFFC7C6CA),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFCF8F9),
        surfaceDim = Color(0xFFDBD9DC),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF5F3F6),
        surfaceContainer = Color(0xFFFCF8F9),
        surfaceContainerHigh = Color(0xFFEFEDF0),
        surfaceContainerHighest = Color(0xFFE4E2E4),
    )

    val dark: ColorScheme = darkColorScheme(
        primary = Color(0xFF2F83FF),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFF0E448E),
        onPrimaryContainer = Color(0xFFD8E2FF),
        inversePrimary = Color(0xFF005BC1),
        secondary = Color(0xFFADC6FF),
        onSecondary = Color(0xFF082F65),
        secondaryContainer = Color(0xFF1B3C73),
        onSecondaryContainer = Color(0xFFBED1FF),
        tertiary = Color(0xFFEEB1FF),
        onTertiary = Color(0xFF53006F),
        tertiaryContainer = Color(0xFFA949CD),
        onTertiaryContainer = Color(0xFFFFFFFF),
        background = Color(0xFF131315),
        onBackground = Color(0xFFF5F6FF),
        surface = Color(0xFF131315),
        onSurface = Color(0xFFF5F6FF),
        onSurfaceVariant = Color(0xFFC1C6D7),
        surfaceTint = Color(0xFF2F83FF),
        inverseSurface = Color(0xFFE0E2ED),
        inverseOnSurface = Color(0xFF2D3039),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF8B90A0),
        outlineVariant = Color(0xFF46464A),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF39393B),
        surfaceDim = Color(0xFF131315),
        surfaceContainerLowest = Color(0xFF0D0E10),
        surfaceContainerLow = Color(0xFF1B1B1E),
        surfaceContainer = Color(0xFF252628),
        surfaceContainerHigh = Color(0xFF323235),
        surfaceContainerHighest = Color(0xFF404042),
    )

    /** Green for anything that succeeded, toned the way FlClash tones its success palette. */
    val lightSuccess = Color(0xFF006E1C)
    val darkSuccess = Color(0xFF78DC77)

    /** Amber for anything that needs attention but did not fail. */
    val lightWarning = Color(0xFF8B5000)
    val darkWarning = Color(0xFFFFB870)
}

/**
 * FlClash's four surface levels. A page sits on [Page]; anything raised out of it is a step lighter
 * in both modes, so a card never sinks into the page it stands on.
 */
enum class FlSurfaceLevel {
    Page,
    Card,
    Block,
    Inset;

    /** The level a floating bar or a bar button stands on. */
    val raised: FlSurfaceLevel
        get() = when (this) {
            Page -> Card
            Card -> Block
            Block, Inset -> Inset
        }

    companion object {
        /** What a dock or a floating bar is filled with. */
        fun floatingOf(scheme: ColorScheme): FlSurfaceLevel =
            if (scheme.isDark) Block else Card
    }
}

/** Resolves a surface level against a scheme, the way FlClash's `SurfaceLevel` does. */
fun FlSurfaceLevel.colorOf(scheme: ColorScheme): Color {
    val dark = scheme.isDark
    return when (this) {
        FlSurfaceLevel.Page -> if (dark) scheme.surface else scheme.surfaceContainer
        FlSurfaceLevel.Card -> if (dark) scheme.surfaceContainer else scheme.surfaceBright
        FlSurfaceLevel.Block -> if (dark) scheme.surfaceContainerHigh else scheme.surfaceContainer
        FlSurfaceLevel.Inset -> scheme.surfaceContainerHighest
    }
}

/** Whether the scheme is the dark one. */
val ColorScheme.isDark: Boolean
    get() = (surface.red + surface.green + surface.blue) / 3f < 0.5f

/** The scheme the app is drawing with, for the places that need more than Material's roles. */
val LocalFlColorScheme = staticCompositionLocalOf { FlPalette.light }
