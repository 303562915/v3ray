package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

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
    fun `a same-name unfiltered manual group serves as the subscription entry`() {
        val handWritten = ExistingPolicyGroup(
            guid = "manual-1",
            remarks = "123",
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
    fun `a differently named manual group leaves room for the subscription entry`() {
        val subscription = target("sub-1", "123")
        val manual = ExistingPolicyGroup("manual-1", "123 全部节点", "sub-1", hasFilter = false, managed = false)

        assertEquals(
            SubscriptionGroupPlan(listOf(subscription), emptyList(), emptyList()),
            planSubscriptionGroups(listOf(subscription), listOf(manual))
        )
    }

    @Test
    fun `a same-name manual group with a remarks filter leaves room for the subscription entry`() {
        val subscription = target("sub-1", "123")
        val manual = ExistingPolicyGroup("manual-1", "123", "sub-1", hasFilter = true, managed = false)

        assertEquals(
            SubscriptionGroupPlan(listOf(subscription), emptyList(), emptyList()),
            planSubscriptionGroups(listOf(subscription), listOf(manual))
        )
    }

    @Test
    fun `a same-name manual group with probe criteria leaves room for the subscription entry`() {
        val subscription = target("sub-1", "123")
        val manual = ExistingPolicyGroup(
            guid = "manual-1",
            remarks = "123",
            scope = "sub-1",
            hasFilter = false,
            managed = false,
            hasProbeCriteria = true,
        )

        assertEquals(
            SubscriptionGroupPlan(listOf(subscription), emptyList(), emptyList()),
            planSubscriptionGroups(listOf(subscription), listOf(manual))
        )
        assertTrue(
            planSubscriptionGroups(listOf(subscription), listOf(manual), removedScopes = setOf("sub-1")).isEmpty
        )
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
    fun `an active generated group is left alone when its scope is marked deleted`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(managed("group-1", "sub-1", remarks = "123")),
            removedScopes = setOf("sub-1")
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `explicit recovery creates only the requested group and leaves other groups alone`() {
        val requested = target("sub-1", "123")
        val plan = planSubscriptionGroups(
            subscriptions = listOf(requested, target("sub-2", "456"), target("sub-3", "789"), target("sub-4", "012")),
            groups = listOf(managed("group-3", "sub-3", remarks = "旧名字"), managed("inactive", "sub-5")),
            removedScopes = setOf("sub-1", "sub-2", "sub-5"),
            restoreScope = "sub-1"
        )

        assertEquals(SubscriptionGroupPlan(listOf(requested), emptyList(), emptyList()), plan)
    }

    @Test
    fun `explicit recovery of an inactive subscription leaves other groups alone`() {
        val plan = planSubscriptionGroups(
            subscriptions = listOf(target("sub-1", "123")),
            groups = listOf(managed("inactive", "sub-2")),
            removedScopes = setOf("sub-2"),
            restoreScope = "sub-2"
        )

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `explicit recovery reuses an existing generated or same-name unfiltered manual entry`() {
        val subscription = target("sub-1", "123")
        val existing = managed("group-1", "sub-1", remarks = "123")
        for (group in listOf(existing, existing.copy(managed = false))) {
            val plan = planSubscriptionGroups(
                subscriptions = listOf(subscription),
                groups = listOf(group),
                removedScopes = setOf("sub-1"),
                restoreScope = "sub-1"
            )

            assertTrue(plan.isEmpty)
        }
    }
}
