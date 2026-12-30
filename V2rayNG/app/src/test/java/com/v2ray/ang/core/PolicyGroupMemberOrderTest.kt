package com.v2ray.ang.core

import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.dto.entities.ServerAffiliationInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The local route order used before the observatory has its own probe data:
 * purity, then real-connection delay, then measured speed, with dead members last.
 */
class PolicyGroupMemberOrderTest {

    private fun measurement(
        delayMillis: Long = 0L,
        purity: Int? = null,
        downMbps: Double = 0.0,
    ): ServerAffiliationInfo = ServerAffiliationInfo(
        testDelayMillis = delayMillis,
        probe = if (purity != null || downMbps > 0.0) {
            NodeProbe(purity = purity, downMbps = downMbps)
        } else {
            null
        },
    )

    private fun order(
        members: List<String>,
        measurements: Map<String, ServerAffiliationInfo>,
        favorites: Set<String> = emptySet(),
    ): List<String> = CoreConfigManager.orderPolicyGroupMembers(
        items = members,
        guidOf = { it },
        measurementOf = { measurements[it] },
        favoriteOf = { it in favorites },
    )

    @Test
    fun favoriteWinsEvenWithLowerPurityAndSpeed() {
        val order = order(
            members = listOf("clean", "favorite"),
            measurements = mapOf(
                "clean" to measurement(delayMillis = 20L, purity = 100, downMbps = 100.0),
                "favorite" to measurement(delayMillis = 300L, purity = 70, downMbps = 8.0),
            ),
            favorites = setOf("favorite"),
        )

        assertEquals(listOf("favorite", "clean"), order)
    }

    @Test
    fun favoriteDeadNodeStillGoesLast() {
        val order = order(
            members = listOf("dead-favorite", "alive"),
            measurements = mapOf(
                "dead-favorite" to measurement(delayMillis = -1L, purity = 100),
                "alive" to measurement(delayMillis = 300L),
            ),
            favorites = setOf("dead-favorite"),
        )

        assertEquals(listOf("alive", "dead-favorite"), order)
    }

    @Test
    fun purityOutranksRealDelayAndSpeed() {
        val order = order(
            members = listOf("fast-lower-purity", "clean-slower"),
            measurements = mapOf(
                "fast-lower-purity" to measurement(delayMillis = 20L, purity = 70, downMbps = 100.0),
                "clean-slower" to measurement(delayMillis = 300L, purity = 95, downMbps = 10.0),
            ),
        )

        assertEquals(listOf("clean-slower", "fast-lower-purity"), order)
    }

    @Test
    fun equalPurityPrefersLowerRealDelay() {
        val order = order(
            members = listOf("slow", "fast"),
            measurements = mapOf(
                "slow" to measurement(delayMillis = 320L, purity = 90, downMbps = 64.0),
                "fast" to measurement(delayMillis = 45L, purity = 90, downMbps = 8.0),
            ),
        )

        assertEquals(listOf("fast", "slow"), order)
    }

    @Test
    fun equalPurityAndDelayPrefersHigherSpeed() {
        val order = order(
            members = listOf("slower", "faster"),
            measurements = mapOf(
                "slower" to measurement(delayMillis = 120L, purity = 90, downMbps = 10.0),
                "faster" to measurement(delayMillis = 120L, purity = 90, downMbps = 80.0),
            ),
        )

        assertEquals(listOf("faster", "slower"), order)
    }

    @Test
    fun deadMemberGoesLastEvenWithTheBestStoredProbe() {
        val order = order(
            members = listOf("dead-clean", "unknown", "alive"),
            measurements = mapOf(
                "dead-clean" to measurement(delayMillis = -1L, purity = 100, downMbps = 200.0),
                "unknown" to measurement(),
                "alive" to measurement(delayMillis = 300L),
            ),
        )

        assertEquals(listOf("alive", "unknown", "dead-clean"), order)
    }

    @Test
    fun measuredMembersComeBeforeUnknownAndDeadMembers() {
        val order = order(
            members = listOf("slow", "fast", "unmeasuredA", "failed", "unmeasuredB"),
            measurements = mapOf(
                "slow" to measurement(delayMillis = 320L),
                "fast" to measurement(delayMillis = 45L),
                "unmeasuredA" to measurement(),
                "failed" to measurement(delayMillis = -1L),
            ),
        )

        assertEquals(listOf("fast", "slow", "unmeasuredA", "unmeasuredB", "failed"), order)
    }

    @Test
    fun equalCandidatesKeepTheConfiguredOrder() {
        val members = listOf("first", "second", "third")
        val measurements = members.associateWith { measurement(delayMillis = 120L) }

        assertEquals(members, order(members, measurements))
    }

    @Test
    fun anEmptyOrSingleMemberGroupIsReturnedUnchanged() {
        assertEquals(emptyList<String>(), order(emptyList(), emptyMap()))
        assertEquals(listOf("only"), order(listOf("only"), mapOf("only" to measurement())))
    }
}
