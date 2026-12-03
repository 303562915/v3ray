package com.v2ray.ang.core

import com.v2ray.ang.dto.entities.AppPolicyItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppPolicyExpanderTest {

    @Test
    fun expand_keepsListOrderAcrossPolicies() {
        val policies = listOf(
            policy(id = "first", packages = listOf("com.a"), outboundTag = "direct"),
            policy(id = "second", packages = listOf("com.b"), outboundTag = "proxy"),
        )

        val expanded = AppPolicyExpander.expand(policies)

        assertEquals(listOf("first", "second"), expanded.map { it.policyId })
    }

    @Test
    fun expand_placesIncludedPoliciesBeforeTheirParent() {
        val child = policy(id = "child", domain = listOf("full:child.example"), outboundTag = "direct")
        val parent = policy(
            id = "parent",
            packages = listOf("com.parent"),
            includes = listOf("child"),
            domain = listOf("full:parent.example"),
            outboundTag = "block",
        )

        val expanded = AppPolicyExpander.expand(listOf(parent, child))

        // The child is expanded inside the parent, then again as its own top-level policy.
        assertEquals(listOf("child", "parent", "child"), expanded.map { it.policyId })
        assertEquals(listOf("full:child.example"), expanded[0].domain)
        assertEquals("direct", expanded[0].outboundTag)
        assertEquals(listOf("full:parent.example"), expanded[1].domain)
        assertEquals("block", expanded[1].outboundTag)
    }

    @Test
    fun expand_inheritsParentAppsAndAddsChildApps() {
        val child = policy(id = "child", packages = listOf("com.child", "com.parent"))
        val parent = policy(id = "parent", packages = listOf("com.parent"), includes = listOf("child"))

        val expanded = AppPolicyExpander.expand(listOf(parent, child))

        // Inherited apps come first, then the child's own additions without duplicates.
        assertEquals(listOf("com.parent", "com.child"), expanded[0].packages)
        assertEquals(listOf("com.parent"), expanded[1].packages)
        assertEquals(listOf("com.child", "com.parent"), expanded[2].packages)
    }

    @Test
    fun expand_breaksCycles() {
        val a = policy(id = "a", packages = listOf("com.a"), includes = listOf("b"))
        val b = policy(id = "b", packages = listOf("com.b"), includes = listOf("a"))

        val expanded = AppPolicyExpander.expand(listOf(a, b))

        // Each top-level policy expands once; the cycle adds no extra rule.
        assertEquals(listOf("b", "a", "a", "b"), expanded.map { it.policyId })
        assertEquals(
            listOf(
                listOf("com.a", "com.b"),
                listOf("com.a"),
                listOf("com.b", "com.a"),
                listOf("com.b"),
            ),
            expanded.map { it.packages }
        )
    }

    @Test
    fun expand_skipsDisabledPoliciesAndTheirSubtrees() {
        val child = policy(id = "child", packages = listOf("com.child"), enabled = false)
        val parent = policy(id = "parent", packages = listOf("com.parent"), includes = listOf("child"))
        val disabledTop = policy(id = "disabled", packages = listOf("com.disabled"), enabled = false)

        val expanded = AppPolicyExpander.expand(listOf(disabledTop, parent, child))

        assertEquals(listOf("parent"), expanded.map { it.policyId })
    }

    @Test
    fun expand_ignoresUnknownIncludesAndSelfReference() {
        val parent = policy(id = "parent", packages = listOf("com.parent"), includes = listOf("missing", "parent", " "))

        val expanded = AppPolicyExpander.expand(listOf(parent))

        assertEquals(1, expanded.size)
        assertEquals("parent", expanded[0].policyId)
    }

    @Test
    fun expand_defaultsOutboundToProxy() {
        val expanded = AppPolicyExpander.expand(listOf(policy(id = "p", packages = listOf("com.a"), outboundTag = "  ")))

        assertEquals("proxy", expanded.single().outboundTag)
    }

    @Test
    fun expand_keepsMatchlessPolicyAsCatchAllForItsApps() {
        val expanded = AppPolicyExpander.expand(
            listOf(policy(id = "p", packages = listOf("com.a"), outboundTag = "direct"))
        )

        val rule = expanded.single()
        assertTrue(rule.domain == null && rule.ip == null && rule.port == null)
        assertEquals(listOf("com.a"), rule.packages)
    }

    @Test
    fun expand_normalizesMatchLists() {
        val expanded = AppPolicyExpander.expand(
            listOf(
                policy(
                    id = "p",
                    domain = listOf(" full:a.com ", "", "full:a.com"),
                    ip = listOf(" 1.1.1.1 "),
                    protocol = listOf(" tls"),
                    port = "443",
                    network = " tcp ",
                )
            )
        )

        val rule = expanded.single()
        assertEquals(listOf("full:a.com"), rule.domain)
        assertEquals(listOf("1.1.1.1"), rule.ip)
        assertEquals(listOf("tls"), rule.protocol)
        assertEquals("443", rule.port)
        assertEquals("tcp", rule.network)
    }

    private fun policy(
        id: String,
        remarks: String = id,
        enabled: Boolean = true,
        packages: List<String>? = null,
        includes: List<String>? = null,
        domain: List<String>? = null,
        ip: List<String>? = null,
        port: String? = null,
        network: String? = null,
        protocol: List<String>? = null,
        outboundTag: String? = null,
    ) = AppPolicyItem(
        id = id,
        remarks = remarks,
        enabled = enabled,
        packages = packages,
        includes = includes,
        domain = domain,
        ip = ip,
        port = port,
        network = network,
        protocol = protocol,
        outboundTag = outboundTag,
    )
}
