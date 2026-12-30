package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.dto.DashboardGroupEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TopologyGroupsTest {
    @Test
    fun encodeAndDecodeRoundTripDropsSingletons() {
        val encoded = encodeTopologyGroups(
            listOf(
                listOf("a", "b", "a"),
                listOf("c"),
                listOf("d", "e")
            )
        )
        assertEquals("a,b;d,e", encoded)
        assertEquals(listOf(listOf("a", "b"), listOf("d", "e")), decodeTopologyGroups(encoded))
    }

    @Test
    fun decodeKeepsEachPolicyInItsFirstGroup() {
        assertEquals(listOf(listOf("a", "b")), decodeTopologyGroups("a,b;b,f"))
    }

    @Test
    fun decodeIgnoresBlankAndMalformedEntries() {
        assertEquals(emptyList<List<String>>(), decodeTopologyGroups(null))
        assertEquals(emptyList<List<String>>(), decodeTopologyGroups("  "))
        assertEquals(listOf(listOf("x", "y")), decodeTopologyGroups(";x,y;;z,"))
    }

    @Test
    fun mergeReplacesBothPreviousGroupsWithOneCombinedGroup() {
        val groups = listOf(listOf("a", "b"), listOf("c", "d"), listOf("e", "f"))
        val merged = mergeTopologyGroups(groups, listOf("a", "b"), listOf("c"))
        assertEquals(listOf(listOf("e", "f"), listOf("a", "b", "c")), merged)
    }

    @Test
    fun removeDissolvesGroupWhenFewerThanTwoRemain() {
        val groups = listOf(listOf("a", "b"), listOf("c", "d", "e"))
        val afterFirst = removeFromTopologyGroups(groups, "a")
        assertEquals(listOf(listOf("c", "d", "e")), afterFirst)
        val afterSecond = removeFromTopologyGroups(groups, "c")
        assertEquals(listOf(listOf("a", "b"), listOf("d", "e")), afterSecond)
        assertTrue(removeFromTopologyGroups(emptyList(), "x").isEmpty())
    }

    @Test
    fun topologyGroupLookupUsesIdOrOutboundTagButNeverBuiltins() {
        val groups = listOf(
            DashboardGroupEntry(id = "group-id", name = "Japan", nodeCount = 2),
            DashboardGroupEntry(id = "other-id", name = "direct", nodeCount = 1),
        )

        assertEquals("group-id", topologyPolicyGroup("group-id", groups)?.id)
        assertEquals("group-id", topologyPolicyGroup("Japan", groups)?.id)
        assertNull(topologyPolicyGroup("direct", groups))
        assertNull(topologyPolicyGroup("block", groups))
        assertNull(topologyPolicyGroup("proxy", groups))
        assertNull(topologyPolicyGroup("unknown", groups))
    }
}
