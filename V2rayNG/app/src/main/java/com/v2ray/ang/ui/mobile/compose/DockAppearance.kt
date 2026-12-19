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
 * heavily saturated (2.1 / 1.925) rather than merely blurred.
 *
 * FlClash's own two glass tiers are not two tints: [STANDARD] is its *standard* quality, where the
 * whole frost is the 15.6 dp haze; [ULTRA] is its *ultra* quality, where the shader mixes 72 % of
 * that haze with 28 % of the sharp page behind it and splits the rim's light. [NONE] paints an
 * opaque surface.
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
    /** Whether the rim splits the light into a slight chromatic edge (the reference's dispersion). */
    val chromaticAberration: Boolean,
    /** The share of the backdrop seen through the frost; 1 is all frost, the reference's is 0.72. */
    val hazeShare: Float,
    /** Surface pane opacity. */
    val paneAlpha: Float
) {
    NONE("none", 0.dp, 0.dp, 1f, 1f, false, 1f, 1f),
    // 标准：对应 FlClash 的 standard —— 整层雾面（blur = hazeBlur 15.6dp），不与清晰底图混合。
    STANDARD("standard", 15.6.dp, 60.dp, 0.576f, 0.48f, false, 0f, 1f),
    // 极致：对应 FlClash 的 ultra —— 72% 雾面 + 28% 清晰底图，边缘带色散。
    ULTRA("ultra", 15.6.dp, 60.dp, 0.576f, 0.48f, true, 0.72f, 1f);

    /** Whether a backdrop is worth recording at all. */
    val isGlass: Boolean
        get() = this != NONE

    companion object {
        /** What a fresh install gets: the glass this app is about. */
        val Default = STANDARD

        /** A stored value; unknown values fall back to [Default]. The old fourth tier folds into [ULTRA]. */
        fun ofStored(value: String?): LiquidGlass = when (value) {
            "max" -> ULTRA
            else -> entries.firstOrNull { it.stored == value } ?: Default
        }

        /**
         * The pre-enum switch: on meant the standard glass, off meant none. Mapping it this way is
         * what keeps an install that had the switch looking the same after the upgrade.
         */
        fun fromLegacySwitch(enabled: Boolean): LiquidGlass = if (enabled) STANDARD else NONE
    }
}
