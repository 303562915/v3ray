package com.v2ray.ang.ui.settings

import com.v2ray.ang.ui.mobile.base.backCardCornerDp
import com.v2ray.ang.ui.mobile.base.backCardProgress
import com.v2ray.ang.ui.mobile.base.backCardScale
import com.v2ray.ang.ui.mobile.base.backDragFraction
import com.v2ray.ang.ui.mobile.base.predictiveBackTranslationFraction
import com.v2ray.ang.ui.mobile.settings.SettingsNavState
import com.v2ray.ang.ui.mobile.settings.SettingsPage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
        assertEquals(0.9921875f, backCardScale(backCardProgress(left, 0f)), 0.0001f)
        assertEquals(0f, backDragFraction(15f, 15f, width, fromRight = false), 0f)
        assertEquals(0f, backDragFraction(15f, 10f, width, fromRight = false), 0f)
        assertEquals(0.2f, backDragFraction(15f, 15f, width, fromRight = false, initialFraction = 0.2f), 0f)
    }

    @Test
    fun normalSwipeAlreadyShowsScaleAndRoundedCornersBeforeRelease() {
        val drag = backDragFraction(0f, 80f, 400, fromRight = false)
        val card = backCardProgress(drag, 0f)
        assertEquals(0.9375f, backCardScale(card), 0.0001f)
        assertEquals(21.25f, backCardCornerDp(card), 0.0001f)
        assertEquals(0.90f, backCardScale(backCardProgress(drag, 1f)), 0.0001f)
        assertEquals(34f, backCardCornerDp(backCardProgress(drag, 1f)), 0.0001f)
        assertEquals(1f, backCardScale(0f), 0f)
        assertEquals(0f, backCardCornerDp(0f), 0f)
    }
}
