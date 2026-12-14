package com.v2ray.ang.ui.settings

import com.v2ray.ang.ui.mobile.base.backCardCornerDp
import com.v2ray.ang.ui.mobile.base.backCardDrag
import com.v2ray.ang.ui.mobile.base.backCardOutlineRadiusDp
import com.v2ray.ang.ui.mobile.base.backCardProgress
import com.v2ray.ang.ui.mobile.base.backCardScale
import com.v2ray.ang.ui.mobile.compose.BackAnimation
import com.v2ray.ang.ui.mobile.base.backDragFraction
import com.v2ray.ang.ui.mobile.base.backVerticalDragFraction
import com.v2ray.ang.ui.mobile.base.predictiveBackTranslationFraction
import com.v2ray.ang.ui.mobile.settings.SettingsNavState
import com.v2ray.ang.ui.mobile.settings.SettingsPage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PredictiveBackTest {
    @Test
    fun previewTargetFollowsTheActualSettingsStackWithoutPoppingIt() {
        val navigation = SettingsNavState()
        navigation.push(SettingsPage.Network)
        navigation.push(SettingsPage.Vpn)

        assertEquals(listOf(null, SettingsPage.Network), navigation.ancestors())
        assertEquals(SettingsPage.Network, navigation.previous)
        assertEquals(SettingsPage.Vpn, navigation.current)

        navigation.pop()
        assertEquals(SettingsPage.Network, navigation.current)
        assertNull(navigation.previous)
    }

    @Test
    fun gestureEdgesMirrorEachOtherAndCommitMovesOffscreen() {
        val left = predictiveBackTranslationFraction(0.6f, 0f, fromRight = false)
        val right = predictiveBackTranslationFraction(0.6f, 0f, fromRight = true)
        assertEquals(-left, right, 0.0001f)
        assertEquals(0f, predictiveBackTranslationFraction(0f, 0f, fromRight = false), 0f)
        assertEquals(0.22f, predictiveBackTranslationFraction(1f, 0f, fromRight = false), 0.0001f)
        assertEquals(1f, predictiveBackTranslationFraction(0.6f, 1f, fromRight = false), 0.0001f)
    }

    @Test
    fun smallPhysicalDragsStaySmallFromEitherEdge() {
        val width = 400
        val left = backDragFraction(15f, 25f, width, fromRight = false)
        val right = backDragFraction(385f, 375f, width, fromRight = true)

        assertEquals(left, right, 0.0001f)
        assertEquals(2.22f, width * predictiveBackTranslationFraction(left, 0f, fromRight = false), 0.01f)
        assertEquals(0.98828125f, backCardScale(backCardProgress(left, 0f)), 0.0001f)
        assertEquals(0f, backDragFraction(15f, 15f, width, fromRight = false), 0f)
        assertEquals(0f, backDragFraction(15f, 10f, width, fromRight = false), 0f)
        assertEquals(0.2f, backDragFraction(15f, 15f, width, fromRight = false, initialFraction = 0.2f), 0f)
    }

    @Test
    fun movementStaysTwoDimensionalAfterCardShapingReachesItsLimit() {
        val first = backDragFraction(0f, 128f, 400, fromRight = false)
        val farther = backDragFraction(0f, 256f, 400, fromRight = false)
        assertEquals(0.22f, predictiveBackTranslationFraction(first, 0f, fromRight = false), 0.0001f)
        assertEquals(0.664f, predictiveBackTranslationFraction(farther, 0f, fromRight = false), 0.0001f)
        val fullWidth = backDragFraction(0f, 400f, 400, fromRight = false)
        val nearFullWidth = backDragFraction(0f, 396f, 400, fromRight = false)
        assertTrue(predictiveBackTranslationFraction(fullWidth, 0f, false) >
            predictiveBackTranslationFraction(nearFullWidth, 0f, false))
        assertEquals(1f, backCardDrag(farther, 0f), 0f)

        val up = backVerticalDragFraction(1000f, 500f, 2000)
        val down = backVerticalDragFraction(1000f, 1500f, 2000)
        assertEquals(-0.215f, up, 0.0001f)
        assertEquals(-up, down, 0.0001f)
        assertEquals(down, backVerticalDragFraction(1500f, 1500f, 2000, down), 0f)
        assertEquals(0.48f, backVerticalDragFraction(0f, 1800f, 2000), 0f)
        assertEquals(0.43f, backCardDrag(0f, up), 0.0001f)
    }

    @Test
    fun normalSwipeAlreadyShowsScaleAndRoundedCornersBeforeRelease() {
        val drag = backDragFraction(0f, 80f, 400, fromRight = false)
        val card = backCardProgress(drag, 0f)
        assertEquals(0.90625f, backCardScale(card), 0.0001f)
        assertEquals(15f, backCardCornerDp(card), 0.0001f)
        assertEquals(0.85f, backCardScale(backCardProgress(drag, 1f)), 0.0001f)
        assertEquals(24f, backCardCornerDp(backCardProgress(drag, 1f)), 0.0001f)
        assertEquals(1f, backCardScale(0f), 0f)
        assertEquals(0f, backCardCornerDp(0f), 0f)
    }

    @Test
    fun verticalDragCanPullTheUniformlyScaledCardPastEitherEdge() {
        val inset = (1f - backCardScale(1f)) / 2f
        val up = backVerticalDragFraction(1000f, 700f, 2000)
        val down = backVerticalDragFraction(1000f, 1300f, 2000)
        assertEquals(-up, down, 0.0001f)
        assertTrue(inset + up < 0f)
        assertTrue(inset - down < 0f)
    }

    @Test
    fun outlineRadiusIsQuantizedToHalfDpSteps() {
        assertEquals(0, backCardOutlineRadiusDp(0f))
        assertEquals(24, backCardOutlineRadiusDp(0.25f))
        assertEquals(96, backCardOutlineRadiusDp(1f))
    }

    @Test
    fun storedBackModesKeepTheOriginalTransitionsSelectable() {
        assertEquals(BackAnimation.CARD, BackAnimation.ofStored(null))
        assertEquals(BackAnimation.CARD, BackAnimation.ofStored("card"))
        assertEquals(BackAnimation.SLIDE, BackAnimation.ofStored("slide"))
        assertEquals(BackAnimation.FADE, BackAnimation.ofStored("fade"))
    }
}
