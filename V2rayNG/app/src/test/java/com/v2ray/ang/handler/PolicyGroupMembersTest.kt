package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.dto.entities.PolicyGroupCriteria
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServerAffiliationInfo
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.LogUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test

class PolicyGroupMembersTest {

    private fun node(guid: String) =
        guid to ProfileItem(configType = EConfigType.VLESS, remarks = guid)

    private fun group(criteria: PolicyGroupCriteria) =
        ProfileItem(
            configType = EConfigType.POLICYGROUP,
            policyGroupCriteria = criteria.toJson(),
        )

    @Test
    fun `cached measurements filter policy group candidates`() {
        val candidates = listOf(node("fast"), node("slow"))
        val measurements = mapOf(
            "fast" to ServerAffiliationInfo(
                testDelayMillis = 80L,
                probe = NodeProbe(
                    country = "US",
                    quality = "Residential",
                    downMbps = 40.0,
                ),
            ),
            "slow" to ServerAffiliationInfo(
                testDelayMillis = 300L,
                probe = NodeProbe(
                    country = "US",
                    quality = "Residential",
                    downMbps = 5.0,
                ),
            ),
        )
        val criteria = PolicyGroupCriteria(
            countries = listOf("UnitedStates"),
            lineTypes = listOf("Residential"),
            minMbps = 20,
        )

        val result = PolicyGroupMembers.resolveCandidates(
            group = group(criteria),
            candidates = candidates,
            measurements = measurements,
        )

        assertEquals(listOf("fast"), result.map { it.first })
    }

    @Test
    fun `missing or null cached measurement is treated as unprobed`() {
        val candidates = listOf(node("measured"), node("missing"), node("null"))
        val measurements: Map<String, ServerAffiliationInfo?> = mapOf(
            "measured" to ServerAffiliationInfo(
                probe = NodeProbe(quality = "Residential"),
            ),
            "null" to null,
        )
        val criteria = PolicyGroupCriteria(lineTypes = listOf("Residential"))

        val result = PolicyGroupMembers.resolveCandidates(
            group = group(criteria),
            candidates = candidates,
            measurements = measurements,
        )

        assertEquals(listOf("measured"), result.map { it.first })
    }

    @Test
    fun `cached measurements fall back to unfiltered candidates when nothing matches`() {
        val candidates = listOf(node("a"), node("b"))
        val measurements = mapOf(
            "a" to ServerAffiliationInfo(
                testDelayMillis = 300L,
                probe = NodeProbe(country = "US", downMbps = 5.0),
            ),
            "b" to ServerAffiliationInfo(
                testDelayMillis = 400L,
                probe = NodeProbe(country = "US", downMbps = 5.0),
            ),
        )
        val criteria = PolicyGroupCriteria(minMbps = 100)

        val result = PolicyGroupMembers.resolveCandidates(
            group = group(criteria),
            candidates = candidates,
            measurements = measurements,
        )

        assertEquals(candidates.map { it.first }, result.map { it.first })
    }

    companion object {
        /** The no-match fallback logs through LogUtil; silence it so no Android or MMKV call runs. */
        @BeforeAll
        @JvmStatic
        fun silenceLogs() {
            LogUtil::class.java.getDeclaredField("cachedMinPriority")
                .apply { isAccessible = true }
                .set(null, Int.MAX_VALUE)
        }
    }
}
