package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InstallPermissionPolicyTest {
    @Test
    fun `install attempt requests missing grant at most once then falls back`() {
        assertTrue(InstallPermissionPolicy.shouldRequestDuringInstall(shizukuDenied = true, alreadyRequested = false))
        assertFalse(InstallPermissionPolicy.shouldRequestDuringInstall(shizukuDenied = true, alreadyRequested = true))
    }
}
