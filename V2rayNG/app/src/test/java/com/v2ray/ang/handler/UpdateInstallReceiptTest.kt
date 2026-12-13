package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UpdateInstallReceiptTest {
    @Test
    fun `version code increase confirms replaced package when dev version name is reused`() {
        assertTrue(
            UpdateInstallReceipt.confirmsInstall(
                expectedVersion = "4.3.46",
                actualVersion = "4.3.46",
                startedVersionCode = 101599L,
                actualVersionCode = 101604L,
                updatedAt = 1_800_000_001_000L,
                startedAt = 1_800_000_000_000L,
            )
        )
    }

    @Test
    fun `different version name never confirms even when version code increased`() {
        assertFalse(
            UpdateInstallReceipt.confirmsInstall(
                expectedVersion = "4.3.47",
                actualVersion = "4.3.46",
                startedVersionCode = 101599L,
                actualVersionCode = 101604L,
                updatedAt = 1_800_000_001_000L,
                startedAt = 1_800_000_000_000L,
            )
        )
    }

    @Test
    fun `unchanged package with older update time does not confirm installation`() {
        assertFalse(
            UpdateInstallReceipt.confirmsInstall(
                expectedVersion = "4.3.47",
                actualVersion = "4.3.46",
                startedVersionCode = 101599L,
                actualVersionCode = 101599L,
                updatedAt = 1_700_000_000_000L,
                startedAt = 1_800_000_000_000L,
            )
        )
    }

    @Test
    fun `receipt records update identity and original installed version code`() {
        val receipt = UpdateInstallReceipt.createReceipt(
            version = "4.3.46 (dev 1604)",
            source = "auto",
            fileName = "canta-dev-1604.apk",
            versionCode = 101604L,
            startedAt = 1_800_000_000_000L,
        )

        assertEquals("4.3.46 (dev 1604)", receipt.getString("version"))
        assertEquals("auto", receipt.getString("source"))
        assertEquals("canta-dev-1604.apk", receipt.getString("file"))
        assertEquals(101604L, receipt.getLong("versionCode"))
        assertEquals(1_800_000_000_000L, receipt.getLong("startedAt"))
        assertFalse(receipt.optBoolean("pendingLogged", false))
    }
}
