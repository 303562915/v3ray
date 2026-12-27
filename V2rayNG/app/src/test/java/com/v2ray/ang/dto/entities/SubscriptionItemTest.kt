package com.v2ray.ang.dto.entities

import com.v2ray.ang.util.JsonUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SubscriptionItemTest {

    @Test
    fun legacyRecordWithoutRemarksAutoDecodesToNull() {
        // Records written before the field existed must stay "auto", i.e. not explicitly false.
        val json = """{"remarks":"airport","url":"https://p.example/sub?token=abc"}"""
        val item = JsonUtil.fromJsonSafe(json, SubscriptionItem::class.java)!!

        assertEquals("airport", item.remarks)
        assertNull(item.remarksAuto)
        assertEquals(false, item.lastUpdateFailed)
    }

    @Test
    fun failedUpdatePreservesLastSuccessAcrossReload() {
        val item = SubscriptionItem(lastUpdated = 1234L, lastUpdateFailed = true)
        val decoded = JsonUtil.fromJsonSafe(JsonUtil.toJson(item), SubscriptionItem::class.java)!!

        assertEquals(true, decoded.lastUpdateFailed)
        assertEquals(1234L, decoded.lastUpdated)
    }

    @Test
    fun userEditedNameSurvivesRoundTrip() {
        val item = SubscriptionItem(remarks = "mine", remarksAuto = false)

        val decoded = JsonUtil.fromJsonSafe(JsonUtil.toJson(item), SubscriptionItem::class.java)!!

        assertEquals(false, decoded.remarksAuto ?: true)
    }
}
