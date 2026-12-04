package com.v2ray.ang.handler

import com.v2ray.ang.enums.CountryPreset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The managed mode must be able to grow and shrink its region groups without ever touching a group
 * the user wrote by hand, so the decision is kept pure and tested here.
 */
class ManagedRegionGroupsTest {

    @Test
    fun `a region without a group is created`() {
        val plan = planRegionGroups(
            enabled = setOf(CountryPreset.Japan),
            existing = emptyMap()
        )

        assertEquals(listOf(CountryPreset.Japan), plan.create)
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `a region that already has its group is left alone`() {
        val plan = planRegionGroups(
            enabled = setOf(CountryPreset.Japan),
            existing = mapOf(CountryPreset.Japan.filter to "guid-jp")
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
        assertTrue(plan.isEmpty)
    }

    @Test
    fun `turning a region off removes exactly its group`() {
        val plan = planRegionGroups(
            enabled = emptySet(),
            existing = mapOf(
                CountryPreset.Japan.filter to "guid-jp",
                CountryPreset.UnitedStates.filter to "guid-us"
            )
        )

        assertTrue(plan.create.isEmpty())
        assertEquals(setOf("guid-jp", "guid-us"), plan.remove.toSet())
    }

    @Test
    fun `only the regions that are still missing are created`() {
        val plan = planRegionGroups(
            enabled = setOf(CountryPreset.Japan, CountryPreset.Singapore),
            existing = mapOf(CountryPreset.Japan.filter to "guid-jp")
        )

        assertEquals(listOf(CountryPreset.Singapore), plan.create)
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `a group the user wrote by hand is never removed`() {
        val handWritten = "^(自建组|我的机场)$"

        val plan = planRegionGroups(
            enabled = setOf(CountryPreset.Japan),
            existing = mapOf(
                CountryPreset.Japan.filter to "guid-jp",
                handWritten to "guid-custom"
            )
        )

        assertTrue(plan.create.isEmpty())
        assertTrue(plan.remove.isEmpty())
    }

    @Test
    fun `turning everything off keeps hand-written groups too`() {
        val handWritten = "(?i)(自建)"

        val plan = planRegionGroups(
            enabled = emptySet(),
            existing = mapOf(
                CountryPreset.Korea.filter to "guid-kr",
                handWritten to "guid-custom"
            )
        )

        assertEquals(listOf("guid-kr"), plan.remove)
    }
}
