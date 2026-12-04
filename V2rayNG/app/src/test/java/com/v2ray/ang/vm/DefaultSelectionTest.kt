package com.v2ray.ang.vm

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class DefaultSelectionTest {

    private fun node(
        guid: String,
        remarks: String,
        server: String = "1.2.3.4",
    ): Pair<String, ProfileItem> = guid to ProfileItem.create(EConfigType.VMESS).apply {
        this.remarks = remarks
        this.server = server
    }

    private fun group(guid: String, filter: String?): Pair<String, ProfileItem> =
        guid to ProfileItem.create(EConfigType.POLICYGROUP).apply {
            remarks = guid
            policyGroupFilter = filter
            policyGroupType = "0"
        }

    @Test
    fun policyGroupWinsWhenItsFilterMatchesAMember() {
        val profiles = listOf(
            node("jp-1", "日本 01"),
            group("group-jp", "(?i)(日本|japan)"),
            node("us-1", "美国 01"),
        )

        assertEquals("group-jp", pickDefaultSelectionGuid(profiles))
    }

    @Test
    fun policyGroupWithoutMatchingMemberFallsBackToTheFirstUsableNode() {
        val profiles = listOf(
            group("group-jp", "(?i)(日本)"),
            node("us-1", "美国 01"),
        )

        assertEquals("us-1", pickDefaultSelectionGuid(profiles))
    }

    @Test
    fun plainNodesArePickedWhenThereIsNoPolicyGroup() {
        val profiles = listOf(
            node("hk-1", "香港 01"),
            node("us-1", "美国 01"),
        )

        assertEquals("hk-1", pickDefaultSelectionGuid(profiles))
    }

    @Test
    fun blankFilterAcceptsAnyMember() {
        val profiles = listOf(
            node("hk-1", "香港 01"),
            group("group-all", ""),
        )

        assertEquals("group-all", pickDefaultSelectionGuid(profiles))
    }

    @Test
    fun profileWithUnusableHostIsSkipped() {
        val profiles = listOf(
            node("broken", "坏节点", server = "not a host"),
            node("ok", "好节点"),
        )

        assertEquals("ok", pickDefaultSelectionGuid(profiles))
    }

    @Test
    fun nothingSelectableReturnsNull() {
        assertNull(pickDefaultSelectionGuid(emptyList()))
        assertNull(pickDefaultSelectionGuid(listOf(group("group-empty", "(?i)(日本)"))))
    }
}
