package com.v2ray.ang.ui.mobile.compose

/**
 * How an accent seed becomes a colour scheme, taken from the reference app's `ColorStyle`.
 *
 * [VIVID] is what this app has always drawn: the accent at the saturation its seed asks for.
 * [SOFT] pulls the accent back towards the paper, for people who want a hint of colour rather than
 * a statement. [MONOCHROME] drops the hue entirely and leaves a grey scale, which is the only
 * setting that survives a "no colour anywhere" screen.
 */
enum class ColorStyle(val stored: String) {
    VIVID("vivid"),
    SOFT("soft"),
    MONOCHROME("monochrome");

    companion object {
        val Default = VIVID

        fun ofStored(value: String?): ColorStyle =
            entries.firstOrNull { it.stored == value } ?: Default
    }
}

/**
 * How a tab change animates: the page slides in from the side it sits on, or cross-fades in place.
 * The reference app defaults to the cross-fade, which is also the safer one on a phone that has to
 * keep a backdrop layer alive for the glass bar.
 */
enum class TabAnimation(val stored: String) {
    SLIDE("slide"),
    FADE("fade");

    companion object {
        val Default = FADE

        fun ofStored(value: String?): TabAnimation =
            entries.firstOrNull { it.stored == value } ?: Default
    }
}

/** Stored independently from tab transitions; keep the original slide/fade values readable. */
internal enum class BackAnimation(val stored: String) {
    CARD("card"),
    SLIDE("slide"),
    FADE("fade");

    companion object {
        fun ofStored(value: String?): BackAnimation = entries.firstOrNull { it.stored == value } ?: CARD
    }
}

/** How far the app's own text may be scaled, and how far one press moves it. */
object TextScaleRange {
    const val MIN = 0.8f
    const val MAX = 1.4f
    const val STEP = 0.05f
    const val DEFAULT = 1f

    /** A stored multiplier, clamped into [MIN]..[MAX]; anything unreadable falls back to 1. */
    fun coerce(value: Float?): Float = (value ?: DEFAULT).coerceIn(MIN, MAX)
}
