package com.v2ray.ang.ui.main

import com.v2ray.ang.ui.mobile.main.component.MainMoreMenuAction
import com.v2ray.ang.ui.mobile.main.component.ServerMenuAction
import com.v2ray.ang.ui.mobile.main.component.nodeMenuHiddenActions
import com.v2ray.ang.ui.mobile.main.component.serverMenuActions
import com.v2ray.ang.ui.tv.main.tvMoreMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MainImportMenuTest {

    @Test
    fun tvMoreMenuLeavesRestartAndPhoneOnlyActionsOut() {
        assertEquals(
            listOf(
                MainMoreMenuAction.RestartService,
                MainMoreMenuAction.DeleteAll,
                MainMoreMenuAction.PerAppProxy,
                MainMoreMenuAction.NodePageSettings,
            ),
            MainMoreMenuAction.entries - tvMoreMenuActions.toSet(),
        )
    }

    @Test
    fun nodeMenuHidesActionsTheNodePageAlreadyOffers() {
        assertEquals(
            listOf(
                MainMoreMenuAction.RestartService,
                MainMoreMenuAction.DeleteAll,
                MainMoreMenuAction.DeleteDuplicate,
                MainMoreMenuAction.ExportAll,
                MainMoreMenuAction.SortByTestResults,
                MainMoreMenuAction.TestAllRealPing,
                MainMoreMenuAction.ProbeAllNodes,
                MainMoreMenuAction.NewPolicyGroup,
                MainMoreMenuAction.NodePageSettings,
            ),
            MainMoreMenuAction.entries.filter { it !in nodeMenuHiddenActions },
        )
    }

    @Test
    fun regularShareMenuContainsOnlyShareActions() {
        val expected = listOf(
            ServerMenuAction.ShareQRCode,
            ServerMenuAction.ShareClipboard,
            ServerMenuAction.ShareFullContent,
        )
        assertEquals(expected, serverMenuActions(isComplexProfile = false, includeManagementActions = false))
    }

    @Test
    fun regularMoreMenuContainsEveryActionInDisplayOrder() {
        assertEquals(
            ServerMenuAction.entries,
            serverMenuActions(
                isComplexProfile = false,
                includeManagementActions = true,
                includeFavorite = true,
            ),
        )
    }

    @Test
    fun complexShareMenuContainsOnlyFullContent() {
        assertEquals(
            listOf(ServerMenuAction.ShareFullContent),
            serverMenuActions(isComplexProfile = true, includeManagementActions = false),
        )
    }

    @Test
    fun complexMoreMenuRetainsManagementActions() {
        val expected = listOf(
            ServerMenuAction.ShareFullContent,
            ServerMenuAction.Edit,
            ServerMenuAction.HideServer,
            ServerMenuAction.Delete,
        )
        assertEquals(expected, serverMenuActions(isComplexProfile = true, includeManagementActions = true))
    }
}
