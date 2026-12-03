package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.hazeBlur

/** Bottom navigation destinations, modelled on FlClash's four-tab mobile bar. */
enum class MainTab(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Nodes(R.drawable.ic_qu_switch_24dp, R.string.menu_nodes),
    Subscriptions(R.drawable.ic_subscriptions_24dp, R.string.title_sub_setting),
    Routing(R.drawable.ic_routing_24dp, R.string.routing_settings_title),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
}

// Values from FlClash's navigation dock: 62 dp bar, 21 dp edge margin, 28 dp glyphs,
// 10 sp labels.
private val NAV_HEIGHT = 62.dp
private val NAV_EDGE_MARGIN = 21.dp
private val NAV_ICON_SIZE = 26.dp
private val NAV_GLASS_BLUR = 12.dp
private val NAV_HAIRLINE = 0.7.dp
private val NAV_PILL = RoundedCornerShape(31.dp)
private val ITEM_PILL = RoundedCornerShape(18.dp)

/**
 * Floating glass navigation bar with the four primary destinations.
 *
 * The bar replaces the drawer: every destination lives here, and secondary screens are reached
 * from the settings tab.
 */
@Composable
fun MainNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    hazeState: HazeState?,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = LocalDarkTheme.current
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val glassStyle = remember(surfaceColor, isDarkTheme) {
        HazeBlurStyle {
            blurRadius(NAV_GLASS_BLUR)
            backgroundColor(surfaceColor.copy(alpha = if (isDarkTheme) 0.62f else 0.55f))
            noiseFactor(0.02f)
        }
    }
    val rimColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.60f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = NAV_EDGE_MARGIN, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(NAV_HEIGHT)
                .shadow(elevation = 8.dp, shape = NAV_PILL)
                .clip(NAV_PILL)
        ) {
            if (glassEnabled && hazeState != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeBlur(input = HazeInput.Sources(hazeState), style = glassStyle)
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(surfaceColor))
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MainTab.entries.forEach { tab ->
                    NavItem(
                        tab = tab,
                        selected = tab == selectedTab,
                        onClick = { onTabSelected(tab) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(width = NAV_HAIRLINE, color = rimColor, shape = NAV_PILL)
            )
        }
    }
}

@Composable
private fun NavItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
    val color = if (selected) activeColor else inactiveColor
    val label = stringResource(tab.labelRes)

    Column(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .clip(ITEM_PILL)
            .clickable(onClick = onClick)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                else Color.Transparent
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(tab.iconRes),
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(NAV_ICON_SIZE)
        )
        Text(
            text = label,
            color = color,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp)
        )
    }
}
