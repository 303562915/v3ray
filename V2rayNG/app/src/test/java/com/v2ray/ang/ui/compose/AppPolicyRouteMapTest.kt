package com.v2ray.ang.ui.compose

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.ui.mobile.compose.buildAppPolicyRouteNodes
import com.v2ray.ang.ui.mobile.compose.resolvedOutboundTag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppPolicyRouteMapTest {

    @Test
    fun resolvedOutboundTag_defaultsToProxyWhenMissing() {
        assertEquals(AppConfig.TAG_PROXY, AppPolicyItem(id = "a").resolvedOutboundTag())
        assertEquals(AppConfig.TAG_PROXY, AppPolicyItem(id = "a", outboundTag = "  ").resolvedOutboundTag())
        assertEquals("direct", AppPolicyItem(id = "a", outboundTag = " direct ").resolvedOutboundTag())
    }

    @Test
    fun buildNodes_countsOnlyRealPackagesAndIncludes() {
        val nodes = buildAppPolicyRouteNodes(
            listOf(
                AppPolicyItem(
                    id = "a",
                    remarks = "Game",
                    packages = listOf("com.game", " ", ""),
                    includes = listOf("child", ""),
                    outboundTag = "group-jp"
                ),
                AppPolicyItem(id = "b", enabled = false)
            )
        )

        assertEquals(2, nodes.size)
        assertEquals("Game", nodes[0].title)
        assertEquals(1, nodes[0].appCount)
        assertEquals(1, nodes[0].nestedCount)
        assertEquals("group-jp", nodes[0].tag)
        assertTrue(!nodes[0].untitled)
        assertTrue(nodes[1].untitled)
        assertTrue(!nodes[1].enabled)
        assertEquals(AppConfig.TAG_PROXY, nodes[1].tag)
    }
}