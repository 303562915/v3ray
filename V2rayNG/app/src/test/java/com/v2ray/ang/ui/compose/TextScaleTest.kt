package com.v2ray.ang.ui.compose

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.ui.mobile.compose.FlTypography
import com.v2ray.ang.ui.mobile.compose.formatScalePercent
import com.v2ray.ang.ui.mobile.compose.scaledBy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The in-app text scale: one multiplier over the theme's type scale, with every slot following it
 * and nothing else about a style changing.
 */
class TextScaleTest {
    /** Gone from the settings page means 1×, and 1× must not hand the theme a new object. */
    @Test
    fun theDefaultMultiplierReturnsTheSameTypography() {
        assertSame(FlTypography, FlTypography.scaledBy(1f))
    }

    @Test
    fun bodyLargeGrowsByTheMultiplier() {
        val scaled = FlTypography.scaledBy(1.2f)

        assertEquals(FlTypography.bodyLarge.fontSize.value * 1.2f, scaled.bodyLarge.fontSize.value, 0.001f)
        assertTrue(scaled.bodyLarge.fontSize.isSp)
    }

    @Test
    fun lineHeightFollowsTheFontSize() {
        val scaled = FlTypography.scaledBy(1.2f)

        assertEquals(
            FlTypography.bodyLarge.lineHeight.value * 1.2f,
            scaled.bodyLarge.lineHeight.value,
            0.001f,
        )
    }

    /** A slot left out of the copy would silently ignore the setting, so all 15 are checked. */
    @Test
    fun everySlotIsScaled() {
        val scaled = FlTypography.scaledBy(1.2f)
        val slots = listOf(
            FlTypography.displayLarge to scaled.displayLarge,
            FlTypography.displayMedium to scaled.displayMedium,
            FlTypography.displaySmall to scaled.displaySmall,
            FlTypography.headlineLarge to scaled.headlineLarge,
            FlTypography.headlineMedium to scaled.headlineMedium,
            FlTypography.headlineSmall to scaled.headlineSmall,
            FlTypography.titleLarge to scaled.titleLarge,
            FlTypography.titleMedium to scaled.titleMedium,
            FlTypography.titleSmall to scaled.titleSmall,
            FlTypography.bodyLarge to scaled.bodyLarge,
            FlTypography.bodyMedium to scaled.bodyMedium,
            FlTypography.bodySmall to scaled.bodySmall,
            FlTypography.labelLarge to scaled.labelLarge,
            FlTypography.labelMedium to scaled.labelMedium,
            FlTypography.labelSmall to scaled.labelSmall,
        )

        assertEquals(15, slots.size)
        slots.forEach { (base, out) ->
            assertEquals(base.fontSize.value * 1.2f, out.fontSize.value, 0.001f)
            assertEquals(base.lineHeight.value * 1.2f, out.lineHeight.value, 0.001f)
        }
    }

    /** `TextUnit.times` throws on an unspecified unit; a style that never set one has to survive. */
    @Test
    fun unspecifiedSizesStayUnspecified() {
        val base = Typography(
            bodyLarge = TextStyle(fontSize = TextUnit.Unspecified, lineHeight = TextUnit.Unspecified),
            labelSmall = TextStyle(fontSize = TextUnit.Unspecified),
        )

        val scaled = base.scaledBy(1.3f)

        assertEquals(TextUnit.Unspecified, scaled.bodyLarge.fontSize)
        assertEquals(TextUnit.Unspecified, scaled.bodyLarge.lineHeight)
        assertEquals(TextUnit.Unspecified, scaled.labelSmall.fontSize)
        assertFalse(scaled.bodyLarge.fontSize.isSp)
    }

    /** An em size resolves against the surrounding text, so scaling it here would double up. */
    @Test
    fun emSizesAreLeftAlone() {
        val base = Typography(titleSmall = TextStyle(fontSize = 1.2.em, lineHeight = 1.4.em))

        val scaled = base.scaledBy(1.25f)

        assertEquals(1.2f, scaled.titleSmall.fontSize.value, 0.001f)
        assertEquals(1.4f, scaled.titleSmall.lineHeight.value, 0.001f)
        assertFalse(scaled.titleSmall.fontSize.isSp)
    }

    @Test
    fun everythingButTheSizeIsCarriedOver() {
        val base = Typography(
            titleLarge = TextStyle(
                fontSize = 20.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight.W600,
                letterSpacing = 0.5.sp,
            ),
        )

        val scaled = base.scaledBy(1.1f).titleLarge

        assertEquals(22f, scaled.fontSize.value, 0.001f)
        assertEquals(27.5f, scaled.lineHeight.value, 0.001f)
        assertEquals(FontWeight.W600, scaled.fontWeight)
        assertEquals(0.5f, scaled.letterSpacing.value, 0.001f)
    }

    @Test
    fun theSettingsRowShowsWholePercent() {
        assertEquals("100%", formatScalePercent(1f))
        assertEquals("115%", formatScalePercent(1.15f))
        assertEquals("100%", formatScalePercent(1.004f))
    }
}
