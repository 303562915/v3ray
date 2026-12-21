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
    ) = ServerRowUiModel(
        guid = guid,
        profile = ProfileItem(configType = EConfigType.VLESS),
        remarks = guid,
        statistics = "",
        typeDescription = "",
        testDelayMillis = delayMillis,
        subscriptionBadge = "",
        probe = if (downMbps > 0.0) NodeProbe(downMbps = downMbps) else null,
    )

    @Test
    fun `highest measured speed wins on the policy group page`() {
        val rows = listOf(
            row("low-latency", delayMillis = 50L, downMbps = 8.0),
            row("fastest", delayMillis = 220L, downMbps = 64.0),
        )

        assertEquals("fastest", bestServerRowGuid(rows))
    }

    @Test
    fun `failed delay test is excluded from the best member`() {
        val rows = listOf(
            row("stale-fast", delayMillis = -1L, downMbps = 120.0),
            row("healthy", delayMillis = 180L, downMbps = 16.0),
        )

        assertEquals("healthy", bestServerRowGuid(rows))
    }

    @Test
    fun `no speed record falls back to the lowest positive delay`() {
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
