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
 * The numbers come from the reference dock this app copies (the workspace's unicanta project,
 * `FloatingPillBar`): a surface tint at ~34 % over a 20 dp frost, a vertical white sheen across the
 * top half and a 1 dp white hairline at the rim. [NONE] paints an opaque surface; [STANDARD] is that
 * pane; [ULTRA] is clearer still (18–22 % tint) with a thicker frost and the colour split on.
 *
 * [tintAlphaLight] / [tintAlphaDark] are how much of the surface colour stays over the blur. They
 * are deliberately low: a tint at two thirds opacity covers the blurred page almost completely,
 * which is what a "glass" bar looks like when it stops reading as glass.
 */
enum class LiquidGlass(
    val stored: String,
    /** Gaussian radius of the frosted layer; the reference's `hazeBlur` is 15.6 dp. */
    val blur: Dp,
    /** Refraction strength of the glass rim; the reference's `refraction` is 60 dp at the rim. */
    val lens: Dp,
    /** Surface tint kept over the blur, in the light and in the dark scheme. */
    val tintAlphaLight: Float,
    val tintAlphaDark: Float,
    /** Whether the rim splits the light into a slight chromatic edge. */
    val chromaticAberration: Boolean
) {
    NONE("none", 0.dp, 0.dp, 1f, 1f, false),
    // 底色只留三分之一左右：再高一点就把背后的模糊盖成一整块实色，「液态玻璃看不出来」
    // 最常见的就是这个原因。数值取参考实现（unicanta 的 FloatingPillBar）那一档。
    STANDARD("standard", 20.dp, 30.dp, 0.34f, 0.30f, false),
    // Ultra 比 Standard 更透、模糊更厚，色彩分离也开着。
    ULTRA("ultra", 34.dp, 44.dp, 0.22f, 0.18f, true);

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
