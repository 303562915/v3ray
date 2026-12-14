package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.drop

/** Horizontal navigation shared by the four primary destinations. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MainTabSwipePager(
    pageCount: Int,
    selectedIndex: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    val pagerState = rememberPagerState(
        initialPage = selectedIndex.coerceIn(0, pageCount - 1),
        pageCount = { pageCount },
    )

    LaunchedEffect(selectedIndex) {
        val page = selectedIndex.coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != page) pagerState.animateScrollToPage(page)
    }
    val currentSelectedIndex = rememberUpdatedState(selectedIndex)
    val currentOnPageSelected = rememberUpdatedState(onPageSelected)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .collect { page ->
                if (page != currentSelectedIndex.value) currentOnPageSelected.value(page)
            }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier,
        key = { it },
        userScrollEnabled = true,
    ) { page -> content(page) }
}
