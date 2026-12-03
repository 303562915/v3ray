package com.v2ray.ang.core

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class InsecureNodeWarningTest {

    @Test
    fun warnsForUnencryptedNodeWithoutPin() {
        assertTrue(InsecureNodeWarning.shouldWarn(insecure = true, pinnedCA256 = null, ignoreWarning = false))
        assertTrue(InsecureNodeWarning.shouldWarn(insecure = true, pinnedCA256 = "", ignoreWarning = false))
    }

    @Test
    fun staysSilentWhenCertificateIsPinned() {
        assertFalse(InsecureNodeWarning.shouldWarn(insecure = true, pinnedCA256 = "ab:cd", ignoreWarning = false))
    }

    @Test
    fun staysSilentWhenUserIgnoresTheWarning() {
        assertFalse(InsecureNodeWarning.shouldWarn(insecure = true, pinnedCA256 = null, ignoreWarning = true))
        assertFalse(InsecureNodeWarning.shouldWarn(insecure = true, pinnedCA256 = "", ignoreWarning = true))
    }

    @Test
    fun staysSilentForEncryptedNode() {
        assertFalse(InsecureNodeWarning.shouldWarn(insecure = false, pinnedCA256 = null, ignoreWarning = false))
        assertFalse(InsecureNodeWarning.shouldWarn(insecure = null, pinnedCA256 = null, ignoreWarning = false))
    }
}
