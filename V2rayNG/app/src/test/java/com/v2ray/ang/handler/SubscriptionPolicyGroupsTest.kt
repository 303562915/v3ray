package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every enabled subscription has to end up with exactly one generated strategy group, and a group
 * the user wrote by hand must never be duplicated or deleted. The decision is pure, so it is
 * covered here instead of through MMKV.
 */
class SubscriptionPolicyGroupsTest {

    private fun target(id: String, remarks: String) = SubscriptionGroupTarget(id, remarks)

    private fun managed(guid: String, scope: String, remarks: String = "订阅") =
        ExistingPolicyGroup(guid = guid, remarks = remarks, scope = scope, hasFilter = false, managed = true)

    @Test
    fun `each enabled subscription gets a group`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = emptyList()
        )

        assertEquals(listOf(target("sub-1", "123")), plan.create)
        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.rename.isEmpty())
    }

    @Test
    fun `a subscription that already has its group is left alone`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(managed("group-1", "sub-1", remarks = "123"))
        )

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `renaming the subscription renames its group`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "新名字")),
            groups = listOf(managed("group-1", "sub-1", remarks = "旧名字"))
        )

        assertEquals(listOf("group-1" to "新名字"), plan.rename)
        assertTrue(plan.create.isEmpty())
    }

    @Test
    fun `a removed or disabled subscription loses its group`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-2", "另一个")),
            groups = listOf(managed("group-1", "sub-1"))
        )

        assertEquals(listOf("group-1"), plan.remove)
        assertEquals(listOf(target("sub-2", "另一个")), plan.create)
    }

    @Test
    fun `a hand-written group that already covers the subscription is not duplicated`() {
        val handWritten = ExistingPolicyGroup(
            guid = "manual-1",
            remarks = "123 全部节点",
            scope = "sub-1",
            hasFilter = false,
            managed = false,
        )

        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(handWritten)
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `a hand-written group with a filter does not stop the subscription group`() {
        val filtered = ExistingPolicyGroup(
            guid = "manual-1",
            remarks = "123 日本",
            scope = "sub-1",
            hasFilter = true,
            managed = false,
        )

        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(filtered)
        )

        assertEquals(listOf(target("sub-1", "123")), plan.create)
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `a generated group with no scope is cleaned up`() {
        val plan = planSubscriptionGroups(
            subscriptions = emptyList(),
            groups = listOf(managed("group-1", ""))
        )

        assertEquals(listOf("group-1"), plan.remove)
        assertTrue(plan.create.isEmpty())
    }

    @Test
    fun `a group the user deleted is not generated again`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = emptyList(),
            removedScopes = setOf("sub-1")
        )

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `deleting one group leaves the other subscriptions alone`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123"), target("sub-2", "456")),
            groups = listOf(managed("group-2", "sub-2", remarks = "456")),
            removedScopes = setOf("sub-1")
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.rename.isEmpty())
    }

    @Test
    fun `a generated group that still exists is removed even when the scope was deleted`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(managed("group-1", "sub-1", remarks = "123")),
            removedScopes = setOf("sub-1")
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `the explicit recovery ignores a previous deletion`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = emptyList(),
            removedScopes = setOf("sub-1"),
            force = true
        )

        assertEquals(listOf(target("sub-1", "123")), plan.create)
    }

    @Test
    fun `the explicit recovery still refuses to duplicate an existing group`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(managed("group-1", "sub-1", remarks = "123")),
            force = true
        )

        assertTrue(plan.isEmpty)
    }
}
