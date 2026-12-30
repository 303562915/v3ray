package com.v2ray.ang.ui.main

import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.ui.mobile.main.component.ServerRowUiModel
import com.v2ray.ang.ui.mobile.main.component.bestServerRowGuid
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class BestServerRowTest {

    private fun row(
        guid: String,
        delayMillis: Long = 0L,
        downMbps: Double = 0.0,
        purity: Int? = null,
        favorite: Boolean = false,
    ) = ServerRowUiModel(
        guid = guid,
        profile = ProfileItem(configType = EConfigType.VLESS),
        remarks = guid,
        statistics = "",
        typeDescription = "",
        testDelayMillis = delayMillis,
        subscriptionBadge = "",
        isFavorite = favorite,
        probe = if (purity != null || downMbps > 0.0) {
            NodeProbe(purity = purity, downMbps = downMbps)
        } else {
            null
        },
    )

    @Test
    fun `favorite wins on the policy group page`() {
        val rows = listOf(
            row("clean", delayMillis = 20L, downMbps = 100.0, purity = 100),
            row("favorite", delayMillis = 300L, downMbps = 8.0, purity = 70, favorite = true),
        )

        assertEquals("favorite", bestServerRowGuid(rows))
    }

    @Test
    fun `higher purity wins on the policy group page`() {
        val rows = listOf(
            row("fast-lower-purity", delayMillis = 50L, downMbps = 64.0, purity = 70),
            row("clean-slower", delayMillis = 220L, downMbps = 8.0, purity = 95),
        )

        assertEquals("clean-slower", bestServerRowGuid(rows))
    }

    @Test
    fun `equal purity prefers lower real delay`() {
        val rows = listOf(
            row("slow", delayMillis = 220L, downMbps = 64.0, purity = 90),
            row("fast", delayMillis = 50L, downMbps = 8.0, purity = 90),
        )

        assertEquals("fast", bestServerRowGuid(rows))
    }

    @Test
    fun `equal purity and delay prefers higher speed`() {
        val rows = listOf(
            row("slower", delayMillis = 120L, downMbps = 16.0, purity = 90),
            row("faster", delayMillis = 120L, downMbps = 64.0, purity = 90),
        )

        assertEquals("faster", bestServerRowGuid(rows))
    }

    @Test
    fun `failed real connection is skipped`() {
        val rows = listOf(
            row("stale-clean", delayMillis = -1L, downMbps = 120.0, purity = 100),
            row("healthy", delayMillis = 180L, downMbps = 16.0, purity = 80),
        )

        assertEquals("healthy", bestServerRowGuid(rows))
    }

    @Test
    fun `no speed record falls back to the lowest positive real delay`() {
        val rows = listOf(
            row("slower", delayMillis = 180L),
            row("faster", delayMillis = 60L),
        )

        assertEquals("faster", bestServerRowGuid(rows))
    }

    @Test
    fun `no usable measurement has no best member`() {
        assertNull(bestServerRowGuid(emptyList()))
        assertNull(
            bestServerRowGuid(
                listOf(
                    row("unmeasured"),
                    row("failed", delayMillis = -1L),
                )
            )
        )
    }
}
