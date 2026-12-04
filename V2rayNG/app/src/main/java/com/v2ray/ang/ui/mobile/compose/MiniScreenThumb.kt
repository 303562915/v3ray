package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** A phone sketch at icon size: 56 x 40 dp, corners rounding the way a handset's do. */
private val MINI_WIDTH = 56.dp
private val MINI_HEIGHT = 40.dp
private val MINI_CORNER = 8.dp
private val MINI_SHAPE: Shape = RoundedCornerShape(MINI_CORNER)

/**
 * FlClash's `_MiniGeometry` unit, a twentieth of the sketch's width. Its painters size the dock
 * and the page insets in units, so taking the same unit keeps the proportions that reference
 * draws at 96 x 66.
 */
private val MINI_UNIT = MINI_WIDTH / 20f

/** The air under a floating bar, `unit * 1.5` in the reference painter. */
private val BAR_MARGIN = MINI_UNIT * 1.5f

/** Share of the width a floating capsule takes; narrower than the page so it reads as floating. */
private val BAR_WIDTH_FRACTION = 0.6f

private val FLOATING_BAR_HEIGHT = 7.dp

/** A docked bar is a little taller than the capsule, `unit * 3.6`, as it leans on the edge. */
private val DOCKED_BAR_HEIGHT = MINI_UNIT * 3.6f

private val BAR_SHAPE: Shape = RoundedCornerShape(percent = 50)
private val DOCK_SHAPE = RoundedCornerShape(topStart = MINI_UNIT, topEnd = MINI_UNIT)

/** Content starts a couple of units in from the edge, the way a page keeps its rows off it. */
private val CONTENT_INSET = MINI_UNIT * 2.8f
private val CONTENT_TOP = MINI_UNIT * 3.2f
private val CONTENT_LINE_HEIGHT = 2.dp
private val CONTENT_LINE_GAP = MINI_UNIT * 1.4f
private val CONTENT_LINE_SHAPE: Shape = RoundedCornerShape(percent = 50)

/** The reference sketch's `line` and `faint` alphas for placeholder text and quieter filler. */
private val CONTENT_LINE_ALPHA = 0.4f
private val CONTENT_FAINT_ALPHA = 0.16f

/** The app's own glass numbers, so the sketch matches the bar the skin actually draws. */
private val GLASS_ALPHA_LIGHT = 0.55f
private val GLASS_ALPHA_DARK = 0.62f
private val GLASS_HAIRLINE = 0.7.dp
private val GLASS_RIM_ALPHA = 0.7f

/** How opaque the sketch may draw the glass, however thick the setting asks for. */
private const val MAX_GLASS_ALPHA = 0.85f

/** A hairline ring keeps the sketch from bleeding into the card it stands on. */
private val MINI_OUTLINE_WIDTH = 0.5.dp
private val MINI_OUTLINE_ALPHA = 0.4f

/**
 * A phone-shaped sketch of the app's page, small enough to sit above a setting's label: a rounded
 * screen filled with the page surface, two faint content lines, and the bottom bar drawn the way
 * [floatingBar], [liquidGlass] and [pureBlack] would draw it at full size.
 *
 * The reference is FlClash's `MiniScreenThumb` / `MiniScreen`, which draws the same sketch in a
 * painter; a Compose layout gets the same look here without a canvas, so the bar keeps sharp
 * corners on every density.
 *
 * @param dark whether the sketch draws the dark palette or the light one; the palette comes from
 * [FlPalette], not from the current theme, so a choice can preview the mode it would switch to.
 * @param floatingBar true for the capsule that floats over the page, false for the full-width bar
 * that leans on the bottom edge.
 * @param liquidGlass true to draw the floating capsule as glass: a translucent fill plus a bright
 * hairline instead of a blur, which the sketch is too small for and older APIs lack.
 * @param glassStrength how thick that glass reads, 1 for the standard step; the ultra step passes
 * more so its thumbnail is not identical to the standard one.
 * @param pureBlack true to push a [dark] screen's page to [Color.Black].
 */
@Composable
fun MiniScreenThumb(
    modifier: Modifier = Modifier,
    dark: Boolean,
    floatingBar: Boolean = true,
    liquidGlass: Boolean = false,
    glassStrength: Float = 1f,
    pureBlack: Boolean = false,
) {
    // The sketch has to show the theme the user is looking at: when it draws the side that is
    // currently active, it takes the live scheme (accent, colour style, pure black and all),
    // and only falls back to the fixed palette for the side that is not on screen.
    val liveScheme = LocalFlColorScheme.current
    val scheme = when (dark) {
        LocalDarkTheme.current -> liveScheme
        true -> FlPalette.dark
        else -> FlPalette.light
    }
    val page = if (dark && pureBlack) Color.Black else scheme.surface
    // What the app itself fills a floating bar or a dock with: one surface level above the page,
    // which is `surfaceContainerHigh` on the dark palette.
    val dock = FlSurfaceLevel.floatingOf(scheme).colorOf(scheme)
    val glass = floatingBar && liquidGlass

    Box(
        modifier = modifier
            .size(MINI_WIDTH, MINI_HEIGHT)
            .clip(MINI_SHAPE)
            .background(page)
            .border(
                width = MINI_OUTLINE_WIDTH,
                color = scheme.outlineVariant.copy(alpha = MINI_OUTLINE_ALPHA),
                shape = MINI_SHAPE
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = CONTENT_INSET, end = CONTENT_INSET, top = CONTENT_TOP),
            verticalArrangement = Arrangement.spacedBy(CONTENT_LINE_GAP)
        ) {
            ContentLine(
                fraction = 0.78f,
                color = scheme.onSurfaceVariant.copy(alpha = CONTENT_LINE_ALPHA)
            )
            ContentLine(
                fraction = 0.46f,
                color = scheme.onSurfaceVariant.copy(alpha = CONTENT_FAINT_ALPHA)
            )
        }
        DockBar(
            floating = floatingBar,
            glass = glass,
            glassStrength = glassStrength,
            dark = dark,
            dock = dock
        )
    }
}

/** One placeholder line of page content; [fraction] of the content width, so lines read uneven. */
@Composable
private fun ContentLine(fraction: Float, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth(fraction)
            .height(CONTENT_LINE_HEIGHT)
            .clip(CONTENT_LINE_SHAPE)
            .background(color)
    )
}

/**
 * The foot of the sketch, where the options differ: a floating capsule with air under it, or a
 * bar flush with the edge whose top corners round into the page.
 */
@Composable
private fun BoxScope.DockBar(
    floating: Boolean,
    glass: Boolean,
    glassStrength: Float,
    dark: Boolean,
    dock: Color
) {
    if (floating) {
        // A thicker glass reads as more opaque with a heavier rim, which is the only difference a
        // 56 dp sketch can show between the standard and ultra steps.
        val fill = if (glass) {
            val base = if (dark) GLASS_ALPHA_DARK else GLASS_ALPHA_LIGHT
            dock.copy(alpha = (base * glassStrength).coerceAtMost(MAX_GLASS_ALPHA))
        } else {
            dock
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = BAR_MARGIN)
                .fillMaxWidth(BAR_WIDTH_FRACTION)
                .height(FLOATING_BAR_HEIGHT)
                .then(
                    if (glass) {
                        // A bright hairline stands in for the refracted rim: glass without a blur.
                        Modifier.border(
                            width = GLASS_HAIRLINE * glassStrength,
                            color = Color.White.copy(alpha = GLASS_RIM_ALPHA),
                            shape = BAR_SHAPE
                        )
                    } else {
                        // The reference lifts the capsule with a shadow one unit wide.
                        Modifier.shadow(elevation = MINI_UNIT, shape = BAR_SHAPE, clip = false)
                    }
                )
                .clip(BAR_SHAPE)
                .background(fill)
        )
    } else {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(DOCKED_BAR_HEIGHT)
                .clip(DOCK_SHAPE)
                .background(dock)
        )
    }
}
