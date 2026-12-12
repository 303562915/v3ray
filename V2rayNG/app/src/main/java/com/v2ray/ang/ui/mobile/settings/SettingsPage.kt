package com.v2ray.ang.ui.mobile.settings

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.ui.mobile.AboutActivity
import com.v2ray.ang.ui.mobile.LogcatActivity
import com.v2ray.ang.ui.mobile.AppPolicyActivity
import com.v2ray.ang.ui.mobile.PerAppProxyActivity
import com.v2ray.ang.ui.mobile.telemetry.TelemetryCleanerPage
import com.v2ray.ang.ui.mobile.base.BackPreview
import com.v2ray.ang.ui.mobile.base.BackPreviewScrim
import com.v2ray.ang.ui.mobile.base.PredictiveBackGesture
import com.v2ray.ang.ui.mobile.base.backPreviewBounds
import com.v2ray.ang.ui.mobile.base.backPreviewForeground
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.BackAnimation
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.vm.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Secondary settings screens.
 *
 * The settings tab is an entry list; every section with more than one control owns a full screen
 * instead of living in one long scroll, so a single option can be reached by its section name.
 */
enum class SettingsPage(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    /**
     * How far the section sits from the entry list: 1 = opened from the list, 2 = opened from a
     * section. Only drives the push/pop animation direction; the back target comes from the stack
     * that [SettingsScreen] keeps, so a page can be reached from more than one parent later.
     */
    val depth: Int = 1
) {
    Vpn(R.string.title_vpn_settings, R.drawable.ic_privacy_24dp, depth = 2),
    LocalProxy(R.string.title_local_proxy_settings, R.drawable.ic_share_24dp, depth = 2),
    Dns(R.string.title_dns_settings, R.drawable.ic_routing_24dp, depth = 2),
    Mode(R.string.title_mode_settings, R.drawable.ic_qu_switch_24dp, depth = 2),
    Core(R.string.title_core_settings, R.drawable.ic_source_code_24dp, depth = 2),
    Appearance(R.string.title_ui_settings, R.drawable.ic_palette_24dp),
    BuiltinSplit(R.string.settings_builtin_split, R.drawable.ic_routing_24dp),
    PolicyGroup(R.string.title_policy_group, R.drawable.ic_flash_on_24dp),
    Tuning(R.string.title_tuning, R.drawable.ic_edit_24dp, depth = 2),
    General(R.string.title_general_settings, R.drawable.ic_settings_24dp),
    Network(R.string.title_network_settings, R.drawable.ic_routing_24dp),
    TelemetryCleaner(R.string.tc_app_name, R.drawable.ic_delete_24dp),
}

/**
 * The stack of settings sections currently open, the page on screen last. Empty = the entry list.
 *
 * The host can clear the stack when the user changes tabs. Each page draws its own top bar so
 * the preview can expose the actual previous page and title together.
 */
@Stable
class SettingsNavState internal constructor(initial: List<Int> = emptyList()) {

    private val stack = mutableStateListOf<Int>().apply { addAll(initial) }

    /** The section on screen, or null while the entry list is showing. */
    val current: SettingsPage?
        get() = SettingsPage.entries.getOrNull(stack.lastOrNull() ?: NO_PAGE)

    internal val previous: SettingsPage?
        get() = SettingsPage.entries.getOrNull(stack.getOrNull(stack.lastIndex - 1) ?: NO_PAGE)

    fun push(page: SettingsPage) {
        // Tapping the row of the page already on top must not grow the stack.
        if (stack.lastOrNull() != page.ordinal) stack.add(page.ordinal)
    }

    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    /** Drops the whole stack, so the tab opens on the entry list again. */
    fun clear() {
        stack.clear()
    }

    internal fun toList(): List<Int> = stack.toList()

    internal fun ancestors(): List<SettingsPage?> = if (stack.isEmpty()) {
        emptyList()
    } else {
        listOf(null) + stack.dropLast(1).mapNotNull { SettingsPage.entries.getOrNull(it) }
    }
}

private val SettingsNavStateSaver: Saver<SettingsNavState, Any> = listSaver(
    save = { it.toList() },
    restore = { SettingsNavState(it) }
)

@Composable
fun rememberSettingsNavState(): SettingsNavState =
    rememberSaveable(saver = SettingsNavStateSaver) { SettingsNavState() }

/**
 * Settings host: shows the entry list, or the selected section pushed over it.
 *
 * The section arrives the way a pushed page does in the reference apps — sliding in from the end
 * over the list that stays behind — instead of swapping in place, and the host is told to step its
 * floating dock aside while it is open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onModeHelpClicked: () -> Unit,
    onSystemVpnSettingsClicked: () -> Unit,
    /** Fires while a section is pushed over the list, so the host can hide what it floats. */
    onDetailVisibilityChange: (Boolean) -> Unit = {},
    embedded: Boolean = false,
    /** Live core state, so the kernel switch reflects it instead of a local copy. */
    isRunning: Boolean = false,
    /**
     * Section stack, shared with the host so the bar it draws can title the section and go back.
     * Left at its default, the screen owns the stack itself.
     */
    navState: SettingsNavState = rememberSettingsNavState(),
    active: Boolean = true,
    onHomePreviewChange: (Boolean) -> Unit = {},
) {
    val page = navState.current
    val backAnimation by ThemeManager.backAnimation.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val systemVpnSettingsAvailable by viewModel.systemVpnSettingsAvailable.collectAsStateWithLifecycle()

    // One scroll state for the entry list across section pushes: coming back must land where the
    // user left it, not at the top.
    val homeScrollState = rememberScrollState()

    LaunchedEffect(page) { onDetailVisibilityChange(page != null) }
    DisposableEffect(Unit) { onDispose { onDetailVisibilityChange(false) } }

    val preview = remember { BackPreview() }
    val dockReveal by remember { derivedStateOf { preview.progress >= 0.12f || kotlin.math.abs(preview.verticalDrag) >= 0.015f || preview.exit > 0f } }
    val homePreview = active && preview.visible && page != null && navState.previous == null && dockReveal
    LaunchedEffect(homePreview) { onHomePreviewChange(homePreview) }
    DisposableEffect(Unit) { onDispose { onHomePreviewChange(false) } }
    val pageState = rememberSaveableStateHolder()
    val ordinaryProgress = remember { Animatable(1f) }
    var displayed by remember { mutableStateOf(page) }
    var departing by remember { mutableStateOf<SettingsPage?>(null) }
    var animating by remember { mutableStateOf(false) }
    val end = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
    val forward = (displayed?.depth ?: 0) >= (departing?.depth ?: 0)

    LaunchedEffect(page) {
        if (page != displayed) {
            ordinaryProgress.snapTo(0f)
            departing = displayed
            displayed = page
            animating = true
            ordinaryProgress.animateTo(1f, tween(140, easing = FastOutSlowInEasing))
            animating = false
            departing = null
        }
    }

    PredictiveBackGesture(
        enabled = active && page != null,
        preview = preview,
        showCard = backAnimation == BackAnimation.CARD,
        canHandleBack = { active && navState.current != null },
        onPreviewStart = {
            displayed = navState.current
            animating = false
            departing = null
        },
        onBack = { shown ->
            navState.pop()
            if (shown) {
                displayed = navState.current
                preview.visible = false
                preview.resetMotion()
            }
        },
    )

    // Retain the open ancestry (settings has at most two detail levels), not every visited page.
    // Stable keys keep scroll and in-flight state when each ancestor becomes the foreground again.
    val pages = buildList {
        addAll(navState.ancestors())
        if (page != displayed && page !in this) add(page)
        if (animating && departing != displayed && departing !in this) add(departing)
        remove(displayed)
        add(displayed)
    }
    val previewBackground = preview.visible && page != null
    val previousPage = navState.previous
    Box(Modifier.fillMaxSize().backPreviewBounds(preview).clipToBounds().background(MaterialTheme.colorScheme.surface)) {
        for (currentPage in pages) key(currentPage) {
            val foreground = currentPage == pages.last()
            val behind = previewBackground && !foreground && currentPage == previousPage
            val ordinaryOutgoing = animating && !preview.visible && currentPage == departing
            val layer = when {
                preview.visible && foreground -> Modifier.backPreviewForeground(preview)
                behind -> Modifier
                animating && !preview.visible && (foreground || ordinaryOutgoing) -> Modifier.graphicsLayer {
                    val fraction = ordinaryProgress.value
                    val direction = if (forward) end else -end
                    if (backAnimation == BackAnimation.SLIDE) {
                        translationX = size.width * 0.25f * direction *
                            (if (foreground) 1f - fraction else -fraction)
                    }
                    alpha = if (foreground) fraction else 1f - fraction
                }
                !foreground -> Modifier.graphicsLayer { alpha = 0f }
                else -> Modifier
            }
            Box(
                Modifier.fillMaxSize().then(layer).then(
                    if (foreground) Modifier else Modifier.focusProperties { canFocus = false }.clearAndSetSemantics {}
                )
            ) {
                pageState.SaveableStateProvider(currentPage?.ordinal ?: NO_PAGE) {
                    if (currentPage == null) {
                        SettingsHomeScreen(
                            onBackClick = onBackClick,
                            onPageSelected = { if (!preview.visible) navState.push(it) },
                            scrollState = homeScrollState,
                            embedded = embedded
                        )
                    } else {
                        SettingsSectionScreen(
                            page = currentPage,
                            viewModel = viewModel,
                            isLoading = isLoading,
                            systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                            onModeHelpClicked = onModeHelpClicked,
                            onSystemVpnSettingsClicked = onSystemVpnSettingsClicked,
                            onPageSelected = { if (!preview.visible) navState.push(it) },
                            isRunning = isRunning,
                            onBack = { if (!preview.visible) navState.pop() }
                        )
                    }
                }
                if (!foreground) BackPreviewScrim(preview)
            }
        }
    }
}

private const val NO_PAGE = -1

/**
 * Gap between the top bar and the first card.
 *
 * A section card that carries no label of its own would otherwise start flush under the bar,
 * while a labelled one gets its gap from the label.
 */
private val SECTION_TOP_PADDING = 10.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSectionScreen(
    page: SettingsPage,
    viewModel: SettingsViewModel,
    isLoading: Boolean,
    systemVpnSettingsAvailable: Boolean,
    onModeHelpClicked: () -> Unit,
    onSystemVpnSettingsClicked: () -> Unit,
    onPageSelected: (SettingsPage) -> Unit,
    isRunning: Boolean,
    onBack: () -> Unit
) {
    if (page == SettingsPage.TelemetryCleaner) {
        TelemetryCleanerPage(onBack = onBack)
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(page.titleRes),
                onBackClick = onBack,
                isLoading = isLoading
            )
        }
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(top = SECTION_TOP_PADDING)
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
        ) {
            when (page) {
                SettingsPage.Vpn -> VpnSettingsPage()
                SettingsPage.LocalProxy -> LocalProxySettingsPage()
                SettingsPage.Dns -> DnsSettingsPage()
                SettingsPage.Mode -> ModeSettingsPage(
                    viewModel = viewModel,
                    onModeHelpClicked = onModeHelpClicked
                )

                SettingsPage.Core -> CoreSettingsPage()
                SettingsPage.Appearance -> AppearanceSettingsPage()
                SettingsPage.BuiltinSplit -> BuiltinSplitSettingsPage()
                SettingsPage.PolicyGroup -> PolicyGroupDetectionPage(viewModel = viewModel)
                SettingsPage.Tuning -> TuningSettingsPage(
                    systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                    onSystemVpnSettingsClicked = onSystemVpnSettingsClicked
                )
                SettingsPage.General -> GeneralSettingsPage(
                    viewModel = viewModel,
                    isRunning = isRunning
                )
                SettingsPage.Network -> NetworkSettingsPage(onPageSelected = onPageSelected)
                SettingsPage.TelemetryCleaner -> Unit
            }
            Spacer(modifier = Modifier.height(24.dp))
            NavigationBarsSpacer()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHomeScreen(
    onBackClick: () -> Unit,
    onPageSelected: (SettingsPage) -> Unit,
    scrollState: ScrollState,
    embedded: Boolean
) {
    val context = LocalContext.current

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_settings),
                onBackClick = onBackClick,
                showBackButton = !embedded
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
        ) {
            // Routing is the group that is reached for most, so it stays on the tab itself. The
            // rule list and the managed mode that fills it in are one feature seen from two sides
            // — what the rules say, and where the built-in service rules point — so they share one
            // page instead of two entries that only differ by which half of it you need.
            SettingsGroupCard(title = stringResource(R.string.settings_group_routing)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_routing_24dp),
                    title = stringResource(R.string.settings_builtin_split),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.BuiltinSplit) },
                    divider = true,
                )
                // Per-app routing lives on its own screen; keeping the entry here saves the trip
                // through the routing screen's overflow menu.
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_per_apps_24dp),
                    title = stringResource(R.string.app_policy_title),
                    showChevron = true,
                    onClick = {
                        context.startActivity(Intent(context, AppPolicyActivity::class.java))
                    },
                    divider = true,
                )
                // The per-app VPN filter (which apps go through the tunnel at all) is a different
                // switch from the app policies above, and it used to only live on the dashboard
                // shortcut. It belongs next to the policy row.
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_checklist_24dp),
                    title = stringResource(R.string.per_app_proxy_settings),
                    showChevron = true,
                    onClick = {
                        context.startActivity(Intent(context, PerAppProxyActivity::class.java))
                    },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_flash_on_24dp),
                    title = stringResource(R.string.title_policy_group),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.PolicyGroup) },
                    divider = true,
                )
                // Theme settings are reached for most from the routing group, so they share the
                // card instead of standing alone in their own.
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_palette_24dp),
                    title = stringResource(R.string.title_ui_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Appearance) }
                )
            }

            // Everything else is one tap away: the two grouped pages, then the about page, which is
            // kept here because it carries the update checker.
            SettingsGroupCard(title = stringResource(R.string.settings_group_other)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_routing_24dp),
                    title = stringResource(R.string.title_network_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Network) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_settings_24dp),
                    title = stringResource(R.string.title_general_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.General) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_delete_24dp),
                    title = stringResource(R.string.tc_app_name),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.TelemetryCleaner) },
                    divider = true,
                )
                // The log lives on the tab itself: finding it used to mean two levels down (general
                // settings → other), which is the wrong depth for the screen a bug report starts from.
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_logcat_24dp),
                    title = stringResource(R.string.title_logcat),
                    showChevron = true,
                    onClick = {
                        context.startActivity(Intent(context, LogcatActivity::class.java))
                    },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_about_24dp),
                    title = stringResource(R.string.title_about),
                    onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) }
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            NavigationBarsSpacer()
        }
    }
}

/**
 * The privileged route the updater can use, with the state it is in right now.
 *
 * A bare switch cannot answer "why did the update open the system installer", which is the question
 * this row exists for: it names the missing step (install a runtime, start it, grant this app) and
 * the tap asks for that grant.
 */
@Composable
private fun ShizukuAccessCard(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    access: ShizukuInstaller.Access?,
    onRequestAccess: () -> Unit
) {
    val status = when {
        !enabled -> stringResource(R.string.shizuku_state_disabled)
        access == ShizukuInstaller.Access.READY -> stringResource(R.string.shizuku_state_ready)
        access == ShizukuInstaller.Access.UNAUTHORIZED -> stringResource(R.string.shizuku_state_unauthorized)
        access == ShizukuInstaller.Access.NOT_RUNNING -> stringResource(R.string.shizuku_state_not_running)
        access == ShizukuInstaller.Access.MISSING -> stringResource(R.string.shizuku_state_missing)
        else -> ""
    }

    SettingsGroupCard(title = stringResource(R.string.settings_group_phone_access)) {
        SettingsMenuItem(
            icon = painterResource(R.drawable.ic_lock_24dp),
            title = stringResource(R.string.title_pref_shizuku_install),
            subtitle = status,
            onClick = { if (enabled) onRequestAccess() },
            divider = true,
        )
        SettingsSwitchItem(
            title = stringResource(R.string.title_pref_shizuku_install),
            summary = stringResource(R.string.summary_pref_shizuku_install),
            checked = enabled,
            onCheckedChange = onEnabledChange
        )
    }
}