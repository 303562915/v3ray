package com.v2ray.ang.ui.mobile.main.component

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.DockStyle
import com.v2ray.ang.ui.mobile.compose.FlGlyph
import com.v2ray.ang.ui.mobile.compose.FlGlyphIcon
import com.v2ray.ang.ui.mobile.compose.LiquidGlass
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.glass.LiquidBottomTab
import com.v2ray.ang.ui.mobile.compose.glass.LiquidBottomTabs

/**
 * Bottom navigation destinations, modelled on FlClash's and Bettbox's mobile bars.
 *
 * The declaration order is the bar order, and it follows Bettbox's own bar: dashboard, proxies,
 * profiles, tools. The glyphs are FlClash's own dock glyphs; the labels stay this app's.
 */
enum class MainTab(val glyph: FlGlyph, @StringRes val labelRes: Int) {
    Home(FlGlyph.Dashboard, R.string.menu_home),
    Nodes(FlGlyph.Proxies, R.string.tab_proxies),
    Subscriptions(FlGlyph.Profiles, R.string.tab_profiles),
    Settings(FlGlyph.Tools, R.string.title_settings),
}

private val DOCK_EDGE_MARGIN = 21.dp
private val DOCK_SHADOW_ROOM = 8.dp
private val DOCK_ICON_SIZE = 28.dp

/**
 * Backdrop effects are RenderEffect based, which Android only offers from API 31 on. Below that the
 * bar keeps a solid surface instead of drawing a sharp copy of the page under the glass.
 */
internal fun isGlassBackdropSupported(
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean = sdkInt >= Build.VERSION_CODES.S

/**
 * The app's bottom bar, built on the `LiquidBottomTabs` example from
 * Kyant0/AndroidLiquidGlass (see `compose/glass`). The host supplies the page backdrop; a missing
 * or disabled glass falls back to the plain surface inside that component.
 */
@Composable
fun MainNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    backdrop: LayerBackdrop?,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
    /** A second tap on the destination that is already current: pages scroll back to the top. */
    onTabReselected: (MainTab) -> Unit = {},
    /**
     * Whether a press can land on the dock. The host slides it out of the window on scroll, which
     * alone is enough on paper — nothing outside the window is hit tested — but the slide takes a
     * couple of hundred milliseconds, and a tap meant for the page must not be eaten while the dock
     * is on its way out or back. False takes the dock out of both touch and accessibility.
     */
    interactive: Boolean = true,
    /** The capsule that floats over the page, or the bar that leans on its bottom edge. */
    dockStyle: DockStyle = DockStyle.FLOATING,
    /** Whether the floating bar draws glass at all; tint levels are owned by the component. */
    liquidGlass: LiquidGlass = LiquidGlass.STANDARD,
) {
    val darkTheme = LocalDarkTheme.current
    val tabs = MainTab.entries
    val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
    val labels = tabs.map { stringResource(it.labelRes) }
    val floating = dockStyle == DockStyle.FLOATING
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomMargin = if (floating) maxOf(DOCK_EDGE_MARGIN, bottomInset) else 0.dp
    val scheme = MaterialTheme.colorScheme

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        LiquidBottomTabs(
            selectedTabIndex = { selectedIndex },
            onTabSelected = { index -> tabs.getOrNull(index)?.let(onTabSelected) },
            backdrop = backdrop.takeIf { glassEnabled && liquidGlass.isGlass },
            tabsCount = tabs.size,
            darkTheme = darkTheme,
            interactive = interactive,
            containerColor = scheme.surfaceContainer,
            selectionColor = scheme.primary.copy(alpha = 0.3f),
            accentColor = scheme.primary,
            modifier = Modifier.padding(
                start = if (floating) DOCK_EDGE_MARGIN else 0.dp,
                end = if (floating) DOCK_EDGE_MARGIN else 0.dp,
                top = if (floating) DOCK_SHADOW_ROOM else 0.dp,
                bottom = bottomMargin
            )
        ) {
            tabs.forEachIndexed { index, tab ->
                val tint = if (index == selectedIndex) scheme.primary else scheme.onSurfaceVariant
                val iconScale by animateFloatAsState(
                    targetValue = if (index == selectedIndex) 1.14f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "tabIconScale"
                )
                LiquidBottomTab(
                    onClick = {
                        if (index == selectedIndex) onTabReselected(tab) else onTabSelected(tab)
                    },
                    enabled = interactive
                ) {
                    FlGlyphIcon(
                        glyph = tab.glyph,
                        tint = tint,
                        modifier = Modifier
                            .size(DOCK_ICON_SIZE)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Text(
                        text = labels[index],
                        color = tint,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
