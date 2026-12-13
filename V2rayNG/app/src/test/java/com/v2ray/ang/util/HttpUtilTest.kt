package com.v2ray.ang.util

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HttpUtilTest {

    @Test
    fun appwriteExecutionRequiresFunctionSuccess() {
        assertTrue(HttpUtil.isAppwriteExecutionAccepted("""{"responseStatusCode":200}"""))
        assertFalse(HttpUtil.isAppwriteExecutionAccepted("""{"responseStatusCode":502}"""))
        assertFalse(HttpUtil.isAppwriteExecutionAccepted("""{"status":"completed"}"""))
        assertFalse(HttpUtil.isAppwriteExecutionAccepted("not json"))
        assertFalse(HttpUtil.isAppwriteExecutionAccepted(null))
    }
}
