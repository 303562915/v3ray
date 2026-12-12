package com.v2ray.ang.ui.compose

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.ui.mobile.compose.activePolicyIconPackages
import com.v2ray.ang.ui.mobile.compose.buildAppPolicyRouteNodes
import com.v2ray.ang.ui.mobile.compose.resolvedOutboundTag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
        assertEquals(listOf("com.game"), nodes[0].iconPackages)
        assertEquals(1, nodes[0].nestedCount)
        assertEquals("group-jp", nodes[0].tag)
        assertTrue(!nodes[0].untitled)
        assertTrue(nodes[1].untitled)
        assertTrue(!nodes[1].enabled)
        assertEquals(AppConfig.TAG_PROXY, nodes[1].tag)
    }

    @Test
    fun isProxied_onlyHighlightsEnabledNonDirectNonBlockedPolicies() {
        assertTrue(AppPolicyItem(id = "proxy").let {
            buildAppPolicyRouteNodes(listOf(it)).single().isProxied
        })
        assertFalse(buildAppPolicyRouteNodes(listOf(
            AppPolicyItem(id = "direct", outboundTag = AppConfig.TAG_DIRECT)
        )).single().isProxied)
        assertFalse(buildAppPolicyRouteNodes(listOf(
            AppPolicyItem(id = "blocked", outboundTag = AppConfig.TAG_BLOCKED)
        )).single().isProxied)
        assertFalse(buildAppPolicyRouteNodes(listOf(
            AppPolicyItem(id = "disabled", enabled = false)
        )).single().isProxied)
    }

    @Test
    fun iconBrightnessFollowsPerPackageProxyTrafficNotTheConfiguredPolicy() {
        val node = buildAppPolicyRouteNodes(listOf(
            AppPolicyItem(id = "policy", packages = listOf("com.active", "com.idle"))
        )).single()

        assertTrue(node.isProxied)
        assertTrue(activePolicyIconPackages(node, emptyMap(), running = true).isEmpty())
        assertEquals(
            setOf("com.active"),
            activePolicyIconPackages(
                node,
                mapOf("policy" to setOf("com.active")),
                running = true,
            )
        )
        assertTrue(
            activePolicyIconPackages(
                node,
                mapOf("policy" to setOf("com.active", "com.idle")),
                running = false,
            ).isEmpty()
        )
    }

    @Test
    fun directPolicyNeverShowsActiveProxyIcons() {
        val node = buildAppPolicyRouteNodes(listOf(
            AppPolicyItem(id = "direct", packages = listOf("com.app"), outboundTag = AppConfig.TAG_DIRECT)
        )).single()

        assertTrue(
            activePolicyIconPackages(node, mapOf("direct" to setOf("com.app")), running = true).isEmpty()
        )
    }

    @Test
    fun buildNodes_keepsOnlyTheFirstFivePackagesForIcons() {
        val packages = (1..8).map { "com.app$it" }
        val nodes = buildAppPolicyRouteNodes(
            listOf(AppPolicyItem(id = "a", remarks = "Many", packages = packages))
        )

        assertEquals(8, nodes[0].appCount)
        assertEquals(packages.take(5), nodes[0].iconPackages)
    }
}