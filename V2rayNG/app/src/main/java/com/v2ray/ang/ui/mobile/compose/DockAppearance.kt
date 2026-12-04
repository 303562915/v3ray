package com.v2ray.ang.ui.mobile.compose

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How the bottom bar sits on the page, learned from the reference app (FlClash) through the
 * workspace's unicanta project: [FLOATING] is the capsule that floats over the content with a
 * margin on every side, [DOCKED] is the full-width bar that leans on the bottom edge the way a
 * stock Material navigation bar does.
 */
enum class DockStyle(val stored: String) {
    FLOATING("floating"),
    DOCKED("docked");

    companion object {
        /** What an install that never touched the setting gets: the floating capsule. */
        val Default = FLOATING

        /** A stored value; unknown and missing values fall back to [Default]. */
        fun ofStored(value: String?): DockStyle = entries.firstOrNull { it.stored == value } ?: Default
    }
}

/**
 * How much glass the floating bar draws, and with which numbers.
 *
 * The three steps are the reference app's `LiquidGlassMode`: [NONE] paints an opaque surface,
 * [STANDARD] is the frosted capsule, and [ULTRA] thins the tint and thickens both the gaussian and
 * the lens so the bar reads as a thick piece of glass on a busy page. The values live here so the
 * bar and the settings page name the same thing.
 *
 * [tintAlphaLight] / [tintAlphaDark] are how much of the surface colour stays over the blur. They
 * are deliberately low: a tint at two thirds opacity covers the blurred page almost completely,
 * which is what a "glass" bar looks like when it stops reading as glass.
 */
enum class LiquidGlass(
    val stored: String,
    /** Gaussian radius of the frosted layer. */
    val blur: Dp,
    /** Refraction strength of the glass rim. */
    val lens: Dp,
    /** Surface tint kept over the blur, in the light and in the dark scheme. */
    val tintAlphaLight: Float,
    val tintAlphaDark: Float,
    /** Whether the rim splits the light into a slight chromatic edge. */
    val chromaticAberration: Boolean
) {
    NONE("none", 0.dp, 0.dp, 1f, 1f, false),
    STANDARD("standard", 24.dp, 28.dp, 0.42f, 0.50f, true),
    ULTRA("ultra", 36.dp, 44.dp, 0.30f, 0.38f, true);

    /** Whether a backdrop is worth recording at all. */
    val isGlass: Boolean
        get() = this != NONE

    companion object {
        /** What a fresh install gets: the glass this app is about. */
        val Default = STANDARD

        /** A stored value; unknown values fall back to [Default]. */
        fun ofStored(value: String?): LiquidGlass = entries.firstOrNull { it.stored == value } ?: Default

        /**
         * The pre-enum switch: on meant the standard glass, off meant none. Mapping it this way is
         * what keeps an install that had the switch looking the same after the upgrade.
         */
        fun fromLegacySwitch(enabled: Boolean): LiquidGlass = if (enabled) STANDARD else NONE
    }
}
