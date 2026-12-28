package com.v2ray.ang.dto.entities

import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class ProfileItemIdentityTest {
    @Test
    fun duplicateIdentityIgnoresSubscriptionMetadata() {
        val original = ProfileItem.create(EConfigType.VMESS).copy(
            subscriptionId = "sub-a",
            addedTime = 1L,
            remarks = "Old label",
            description = "Old description",
            server = "edge.example",
            serverPort = "443",
            username = "uuid"
        )
        val refreshed = original.copy(
            configVersion = original.configVersion + 1,
            subscriptionId = "sub-b",
            addedTime = 2L,
            remarks = "New label",
            description = "New description"
        )

        assertEquals(original.duplicateIdentity(), refreshed.duplicateIdentity())
        assertNotEquals(
            original.duplicateIdentity(),
            refreshed.copy(serverPort = "8443").duplicateIdentity()
        )
    }
}
