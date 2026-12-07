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
 * The numbers come from the reference dock this app copies (FlClash's `NavigationDock`, whose glass
 * is `prism_ui`'s `LiquidGlassStyle.pill`): a thick, near-white pane at 57.6 % over a 15.6 dp frost
 * in the light scheme, and a surface colour lifted seven tone steps at 48 % in the dark one — both
 * heavily saturated (2.1 / 1.925) rather than merely blurred. [NONE] paints an opaque surface;
 * [STANDARD] is that pane; [ULTRA] is clearer still (30 / 24 %) with a thicker frost and the colour
 * split on.
 *
 * [tintAlphaLight] / [tintAlphaDark] are how much of the surface colour stays over the blur. The
 * reference's pane is *deliberately milky*: at ~0.58 the bar reads as one piece of glass rather than
 * a window cut into the page, which is the look being matched here.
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
    // 参考实现是「奶白磨砂」：白底压到 57.6%（暗色下表面色 +7 阶、48%），模糊 15.6dp，饱和 2.1。
    STANDARD("standard", 16.dp, 36.dp, 0.576f, 0.48f, false),
    // Ultra 比 Standard 更透、模糊更厚，色彩分离也开着。
    ULTRA("ultra", 28.dp, 48.dp, 0.30f, 0.24f, true);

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
