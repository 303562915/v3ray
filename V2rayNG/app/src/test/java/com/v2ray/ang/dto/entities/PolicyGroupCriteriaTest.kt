package com.v2ray.ang.dto.entities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PolicyGroupCriteriaTest {

    private fun probe(
        country: String? = "US",
        quality: String? = "Residential",
        mbps: Double = 30.0,
        delay: Long = 80L,
    ) = NodeProbe(
        country = country,
        quality = quality,
        downMbps = mbps,
        delayMillis = delay,
    )

    @Test
    fun `no condition matches every node including unprobed ones`() {
        val criteria = PolicyGroupCriteria()
        assertTrue(criteria.isEmpty())
        assertTrue(criteria.matches("anything", null, 0L))
        assertTrue(criteria.matches("anything", probe(), 80L))
    }

    @Test
    fun `a line type condition never matches an unprobed node`() {
        val criteria = PolicyGroupCriteria(lineTypes = listOf("Residential"))
        assertTrue(criteria.matches("x", probe(quality = "Residential"), 0L))
        assertFalse(criteria.matches("x", probe(quality = "Datacenter"), 0L))
        assertFalse(criteria.matches("x", null, 0L))
    }

    @Test
    fun `speed needs a measurement at or above the threshold`() {
        val criteria = PolicyGroupCriteria(minMbps = 20)
        assertTrue(criteria.matches("x", probe(mbps = 20.0), 0L))
        assertTrue(criteria.matches("x", probe(mbps = 85.4), 0L))
        assertFalse(criteria.matches("x", probe(mbps = 19.9), 0L))
        assertFalse(criteria.matches("x", probe(mbps = 0.0), 0L))
        assertFalse(criteria.matches("x", null, 0L))
    }

    @Test
    fun `region uses the probed country and falls back to the remark when unprobed`() {
        val criteria = PolicyGroupCriteria(countries = listOf("UnitedStates"))
        assertTrue(criteria.matches("JP relay to US", probe(country = "US"), 0L))
        // A probed exit outranks the name: "US" in the remark must not drag a Japanese exit in.
        assertFalse(criteria.matches("US Los Angeles", probe(country = "JP"), 0L))
        assertTrue(criteria.matches("US Los Angeles", probe(country = null), 0L))
        assertTrue(criteria.matches("US Los Angeles", null, 0L))
        assertFalse(criteria.matches("Tokyo only", null, 0L))
    }

    @Test
    fun `delay uses the probe result and falls back to the stored delay test`() {
        val criteria = PolicyGroupCriteria(maxDelayMs = 100)
        assertTrue(criteria.matches("x", probe(delay = 90L), 0L))
        assertFalse(criteria.matches("x", probe(delay = 140L), 0L))
        // No probe delay recorded: the standalone delay test decides.
        assertTrue(criteria.matches("x", probe(delay = 0L), 90L))
        assertFalse(criteria.matches("x", probe(delay = 0L), 120L))
        // Never tested at all: the node cannot be claimed as fast.
        assertFalse(criteria.matches("x", null, 0L))
    }

    @Test
    fun `every condition is combined with and`() {
        val criteria = PolicyGroupCriteria(
            countries = listOf("Japan"),
            lineTypes = listOf("Residential"),
            minMbps = 20,
            maxDelayMs = 150,
        )
        assertTrue(criteria.matches("x", probe(country = "JP", quality = "Residential", mbps = 45.0, delay = 120L), 0L))
        assertFalse(criteria.matches("x", probe(country = "JP", quality = "Datacenter", mbps = 45.0, delay = 120L), 0L))
        assertFalse(criteria.matches("x", probe(country = "SG", quality = "Residential", mbps = 45.0, delay = 120L), 0L))
        assertFalse(criteria.matches("x", probe(country = "JP", quality = "Residential", mbps = 5.0, delay = 120L), 0L))
        assertFalse(criteria.matches("x", probe(country = "JP", quality = "Residential", mbps = 45.0, delay = 400L), 0L))
    }

    @Test
    fun `stored json round trips every list and threshold`() {
        val criteria = PolicyGroupCriteria(
            countries = listOf("Japan", "Singapore"),
            lineTypes = listOf("Residential", "Mobile"),
            minMbps = 20,
            maxDelayMs = 200,
        )
        assertEquals(criteria, PolicyGroupCriteria.fromJson(criteria.toJson()))
    }

    @Test
    fun `blank or empty criteria reads as no conditions`() {
        assertNull(PolicyGroupCriteria.fromJson(null))
        assertNull(PolicyGroupCriteria.fromJson(""))
        assertNull(PolicyGroupCriteria.fromJson("   "))
        assertNull(PolicyGroupCriteria.fromJson(PolicyGroupCriteria().toJson()))
    }
}
