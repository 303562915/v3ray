package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.AppDropdownMenuItems
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarButton
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarGroup
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarGroupButton
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar

@Composable
fun MainTopBar(
    isLoading: Boolean,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onSearchClose: () -> Unit,
    onSearchToggle: (Boolean) -> Unit,
    onMoreMenuAction: (MainMoreMenuAction) -> Unit,
    // The locate shortcut sits beside the search icon; a caller that has nothing to locate (an
    // empty list, another tab) leaves it out by passing null.
    onLocateClick: (() -> Unit)? = null,
    title: String = stringResource(R.string.tab_proxies),
    onBackClick: (() -> Unit)? = null,
    menuActions: List<MainMoreMenuAction> = MainMoreMenuAction.entries.filter { it !in nodeMenuHiddenActions },
    backdrop: Backdrop? = null,
    liquidGlass: LiquidGlass = LiquidGlass.NONE,
) {
    var showMenu by remember { mutableStateOf(false) }
    val moreMenuScrollState = rememberScrollState()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val maxMenuHeight = LocalConfiguration.current.screenHeightDp.dp - statusBarHeight - navBarHeight - 20.dp

    AppTopBar(
        title = title,
        onBackClick = onBackClick ?: {},
        isLoading = isLoading,
        isSearchActive = showSearch,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        onSearchClose = onSearchClose,
        searchPlaceholder = stringResource(R.string.menu_item_search),
        navigationIcon = if (onBackClick != null) null else {
            {
                if (showSearch) {
                    IconButton(onClick = onSearchClose) {
                        Icon(painterResource(R.drawable.ic_arrow_back_24dp), contentDescription = stringResource(R.string.acc_back))
                    }
                }
            }
        },
        actions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!showSearch) {
                    LiquidGlassTopBarGroup(
                        backdrop = backdrop,
                        liquidGlass = liquidGlass
                    ) {
                        if (onLocateClick != null) {
                            LiquidGlassTopBarGroupButton(
                                onClick = onLocateClick,
                                painter = painterResource(R.drawable.ic_my_location_24dp),
                                contentDescription = stringResource(R.string.title_locate_selected_config)
                            )
                        }
                        LiquidGlassTopBarGroupButton(
                            onClick = { onSearchToggle(true) },
                            painter = painterResource(R.drawable.ic_search_24dp),
                            contentDescription = stringResource(R.string.acc_search)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                    LiquidGlassTopBarButton(
                        onClick = { showMenu = true },
                        painter = painterResource(R.drawable.ic_more_vert_24dp),
                        contentDescription = stringResource(R.string.acc_more),
                        backdrop = backdrop,
                        liquidGlass = liquidGlass
                    )
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                        scrollState = moreMenuScrollState,
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .heightIn(max = maxMenuHeight)
                            .verticalScrollbar(moreMenuScrollState)
                    ) {
                        AppDropdownMenuItems(
                            items = menuActions,
                            labelRes = { it.labelRes },
                            onSelected = { action ->
                                showMenu = false
                                onMoreMenuAction(action)
                            }
                        )
                    }
                }
            }
        }
    )
}
