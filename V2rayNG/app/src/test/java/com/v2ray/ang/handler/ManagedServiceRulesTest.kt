package com.v2ray.ang.handler

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The managed mode writes routing rules for services; the decision of what to add and what to drop
 * is kept pure so it can be checked without touching the stored routing table.
 */
class ManagedServiceRulesTest {

    @Test
    fun `an enabled service without a rule is created`() {
        val plan = planServiceRules(enabled = setOf("youtube"), existingServiceIds = emptySet())

        assertEquals(listOf("youtube"), plan.create.map { it.id })
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `a service that already has its rule is left alone`() {
        val plan = planServiceRules(enabled = setOf("youtube"), existingServiceIds = setOf("youtube"))

        assertTrue(plan.isEmpty)
    }

    @Test
    fun `turning a service off drops exactly its rule`() {
        val plan = planServiceRules(
            enabled = emptySet(),
            existingServiceIds = setOf("youtube", "google")
        )

        assertTrue(plan.create.isEmpty())
        assertEquals(setOf("youtube", "google"), plan.remove.toSet())
    }

    @Test
    fun `an unknown id is ignored instead of generating a rule`() {
        val plan = planServiceRules(enabled = setOf("not-a-service"), existingServiceIds = emptySet())

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `only the missing services are created`() {
        val plan = planServiceRules(
            enabled = setOf("youtube", "google"),
            existingServiceIds = setOf("youtube")
        )

        assertEquals(listOf("google"), plan.create.map { it.id })
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `every catalog entry has a geosite target`() {
        assertTrue(ManagedServiceCatalog.services.isNotEmpty())
        assertTrue(ManagedServiceCatalog.services.all { it.domains.isNotEmpty() })
        assertEquals(
            ManagedServiceCatalog.services.size,
            ManagedServiceCatalog.services.map { it.id }.toSet().size
        )
    }
}
