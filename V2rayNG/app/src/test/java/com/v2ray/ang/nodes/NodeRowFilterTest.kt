package com.v2ray.ang.nodes

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.ui.mobile.main.component.ServerRowUiModel
import com.v2ray.ang.ui.mobile.main.component.filterNodeRows
import com.v2ray.ang.ui.mobile.main.component.searchCollapsedGroups
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NodeRowFilterTest {
    @Test
    fun searchTemporarilyRevealsCollapsedMatches() {
        val saved = setOf("hk", "jp")
        assertEquals(emptySet<String>(), searchCollapsedGroups(saved, searching = true))
        assertEquals(setOf("hk", "jp"), searchCollapsedGroups(saved, searching = false))
    }

    private val profile = ProfileItem(configType = EConfigType.VLESS)
    private val rows = listOf("a", "b", "c").map { ServerRowUiModel(it, profile, "", "", "", 0, "") }

    @Test
    fun `keeps every row when nothing is hidden`() {
        assertEquals(rows, filterNodeRows(rows, emptySet(), showHidden = false))
    }

    @Test
    fun `drops only the hidden rows`() {
        assertEquals(
            listOf("a", "c"),
            filterNodeRows(rows, setOf("b"), showHidden = false).map { it.guid },
        )
    }

    @Test
    fun `brings hidden rows back when show hidden is on`() {
        assertEquals(rows, filterNodeRows(rows, setOf("a", "b"), showHidden = true))
    }

    @Test
    fun `keeps the original order of the surviving rows`() {
        assertEquals(
            listOf("a", "c"),
            filterNodeRows(rows, setOf("b"), showHidden = false).map { it.guid },
        )
    }

    @Test
    fun `ignores hidden GUIDs that are not in this group`() {
        assertEquals(rows, filterNodeRows(rows, setOf("x", "y"), showHidden = false))
    }
}
