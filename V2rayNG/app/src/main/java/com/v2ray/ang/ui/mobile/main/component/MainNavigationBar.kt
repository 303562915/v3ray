package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme

/**
 * Bottom navigation destinations, modelled on FlClash's and Bettbox's mobile bars.
 *
 * The declaration order is the bar order. Bettbox's own bar reads dashboard → proxies → profiles,
 * this one keeps the subscription groups in front of the node list because that is the order asked
 * for here; the node and subscription tabs are otherwise the same pair as Bettbox's proxies and
 * profiles.
 */
enum class MainTab(@DrawableRes val iconRes: Int, @StringRes val labelRes: Int) {
    Home(R.drawable.ic_qu_start_24dp, R.string.menu_home),
    Subscriptions(R.drawable.ic_subscriptions_24dp, R.string.title_sub_setting),
    Nodes(R.drawable.ic_qu_switch_24dp, R.string.menu_nodes),
    Settings(R.drawable.ic_settings_24dp, R.string.title_settings),
}

// Values from FlClash's navigation dock: 62 dp bar, 21 dp edge margin, 26 dp glyphs, 10 sp labels.
private val NAV_HEIGHT = 62.dp
private val NAV_EDGE_MARGIN = 21.dp
private val NAV_ICON_SIZE = 26.dp

/**
 * Gaussian radius of the frosted layer. FlClash ships 12 dp for its dock; the extra reach here is
 * what makes the gaussian read as glass on a phone instead of a flat scrim, since Android's
 * RenderEffect blur loses contrast faster than Flutter's backdrop filter.
 */
private val NAV_GLASS_BLUR = 20.dp

/** Lens refraction strength of the glass rim. */
private val NAV_LENS = 22.dp
private val NAV_HAIRLINE = 0.7.dp

/** Inner padding of the tab row, insetting every slot from the capsule's rim. */
private val NAV_ROW_PADDING = 4.dp

/** Gap between one tab slot and the next, and between a slot and the selection pill. */
private val NAV_ITEM_PADDING = 2.dp

/** Vertical inset of the selection pill inside a slot. */
private val NAV_INDICATOR_PADDING = 6.dp

/** Duration of the selection pill sliding to another tab. */
private const val NAV_INDICATOR_DURATION_MS = 260

/**
 * Backdrop effects are RenderEffect based, which Android only offers from API 31 on. Below that the
 * bar keeps a solid surface instead of drawing a sharp copy of the page under the glass.
 */
internal fun isGlassBackdropSupported(): Boolean =
    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/**
 * Floating liquid-glass navigation bar with the four primary destinations.
 *
 * The glass is drawn from [backdrop], the layer the host records its page content into, so the bar
 * refracts what actually scrolls underneath it. Below API 31 there is no RenderEffect support and
 * the bar falls back to a solid surface, which is why the host may pass null.
 */
@Composable
fun MainNavigationBar(
    selectedTab: MainTab,
    onTabSelected: (MainTab) -> Unit,
    backdrop: LayerBackdrop?,
    glassEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val isDarkTheme = LocalDarkTheme.current
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val glassActive = glassEnabled && backdrop != null && isGlassBackdropSupported()
    val containerColor = surfaceColor.copy(alpha = if (isDarkTheme) 0.62f else 0.55f)
    val rimColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.White.copy(alpha = 0.60f)
    }
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = NAV_EDGE_MARGIN, vertical = 10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(NAV_HEIGHT)
        ) {
            if (glassActive && backdrop != null) {
                // The bar surface: vibrancy keeps the tint alive, blur frosts the page underneath and
                // the lens bends it at the rim like a thick piece of glass.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { Capsule() },
                            effects = {
                                vibrancy()
                                blur(NAV_GLASS_BLUR.toPx())
                                lens(
                                    NAV_GLASS_BLUR.toPx(),
                                    NAV_LENS.toPx(),
                                    chromaticAberration = true
                                )
                            },
                            highlight = { Highlight.Default },
                            shadow = { Shadow(radius = 18.dp, alpha = 0.35f) },
                            onDrawSurface = { drawRect(containerColor) }
                        )
                )
            } else {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(surfaceColor)
                )
            }

            // One shared selection pill slides between slots, so a tab switch reads as a single
            // movement instead of two static backgrounds swapping.
            val tabCount = MainTab.entries.size
            val slotWidth = (maxWidth - NAV_ROW_PADDING * 2) / tabCount
            val selectedIndex = MainTab.entries.indexOf(selectedTab).coerceAtLeast(0)
            val indicatorOffset by animateDpAsState(
                targetValue = NAV_ROW_PADDING + slotWidth * selectedIndex + NAV_ITEM_PADDING,
                animationSpec = tween(
                    durationMillis = NAV_INDICATOR_DURATION_MS,
                    easing = FastOutSlowInEasing
                ),
                label = "navigationSelectionIndicator"
            )
            val indicatorModifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = indicatorOffset)
                .width(slotWidth - NAV_ITEM_PADDING * 2)
                .fillMaxHeight()
                .padding(vertical = NAV_INDICATOR_PADDING)
            if (glassActive && backdrop != null) {
                // The pill is glass too: it refracts the bar behind it and picks up the accent tint.
                Box(
                    modifier = indicatorModifier.drawBackdrop(
                        backdrop = backdrop,
                        shape = { Capsule() },
                        effects = {
                            lens(8.dp.toPx(), NAV_LENS.toPx(), chromaticAberration = true)
                        },
                        highlight = { Highlight.Default },
                        shadow = null,
                        innerShadow = null,
                        onDrawSurface = { drawRect(accent.copy(alpha = 0.16f)) }
                    )
                )
            } else {
                Box(
                    modifier = indicatorModifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(accent.copy(alpha = 0.12f))
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = NAV_ROW_PADDING),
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

            if (!glassActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(width = NAV_HAIRLINE, color = rimColor, shape = RoundedCornerShape(percent = 50))
                )
            }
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
            // The shared indicator behind this row carries the selected background.
            .padding(horizontal = NAV_ITEM_PADDING)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(vertical = NAV_INDICATOR_PADDING),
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
