package com.v2ray.ang.ui.settings

import com.v2ray.ang.ui.mobile.base.normalizedBackProgress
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

        assertEquals(SettingsPage.Network, navigation.previous)
        assertEquals(SettingsPage.Vpn, navigation.current)

        navigation.pop()
        assertEquals(SettingsPage.Network, navigation.current)
        assertNull(navigation.previous)
    }

    @Test
    fun gestureEdgesMirrorEachOtherAndCommitMovesPastTheScreen() {
        val left = predictiveBackTranslationFraction(0.6f, 0f, fromRight = false)
        val right = predictiveBackTranslationFraction(0.6f, 0f, fromRight = true)
        assertEquals(-left, right, 0.0001f)
        assertEquals(0f, predictiveBackTranslationFraction(0f, 0f, fromRight = false), 0f)
        assertTrue(predictiveBackTranslationFraction(0.1f, 0f, fromRight = false) < 0.015f)
        assertEquals(0.40f, predictiveBackTranslationFraction(1f, 0f, fromRight = false), 0.0001f)
        assertEquals(1f, predictiveBackTranslationFraction(0.6f, 1f, fromRight = false), 0.0001f)
    }

    @Test
    fun gestureStartsAtZeroEvenWhenAndroidReportsAnOffset() {
        assertEquals(0f, normalizedBackProgress(0.2f, 0.2f), 0f)
        assertEquals(0f, normalizedBackProgress(0.1f, 0.2f), 0f)
        assertEquals(0.5f, normalizedBackProgress(0.6f, 0.2f), 0.0001f)
        assertEquals(1f, normalizedBackProgress(1f, 0.2f), 0f)
    }
}
