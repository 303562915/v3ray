package com.v2ray.ang.ui.mobile.settings

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.ui.mobile.AppPolicyActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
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
    @DrawableRes val iconRes: Int
) {
    Vpn(R.string.title_vpn_settings, R.drawable.ic_privacy_24dp),
    LocalProxy(R.string.title_local_proxy_settings, R.drawable.ic_share_24dp),
    Dns(R.string.title_dns_settings, R.drawable.ic_routing_24dp),
    Mode(R.string.title_mode_settings, R.drawable.ic_qu_switch_24dp),
    Core(R.string.title_core_settings, R.drawable.ic_source_code_24dp),
    Appearance(R.string.title_ui_settings, R.drawable.ic_settings_24dp),
    Managed(R.string.managed_mode_title, R.drawable.ic_flash_on_24dp),
    Kernel(R.string.title_kernel_control, R.drawable.ic_qu_switch_24dp),
    Route(R.string.title_route_rules, R.drawable.ic_routing_24dp),
    PolicyGroup(R.string.title_policy_group, R.drawable.ic_flash_on_24dp),
    Tuning(R.string.title_tuning, R.drawable.ic_edit_24dp),
    NodeFilter(R.string.settings_node_filter, R.drawable.ic_search_24dp),
    General(R.string.title_general_settings, R.drawable.ic_settings_24dp),
}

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
    isRunning: Boolean = false
) {
    // -1 is the entry list; any other value indexes [SettingsPage].
    var pageIndex by rememberSaveable { mutableIntStateOf(NO_PAGE) }
    val page = SettingsPage.entries.getOrNull(pageIndex)
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val systemVpnSettingsAvailable by viewModel.systemVpnSettingsAvailable.collectAsStateWithLifecycle()

    // The entry list keeps one scroll state across section pushes, and it is reset to the top on
    // the way back: re-creating the list halfway down reads as the page sliding down by itself.
    val homeScrollState = rememberScrollState()

    LaunchedEffect(page) {
        onDetailVisibilityChange(page != null)
        if (page == null) homeScrollState.scrollTo(0)
    }
    DisposableEffect(Unit) { onDispose { onDetailVisibilityChange(false) } }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(tween(240)) { width -> width / 4 } + fadeIn(tween(180))) togetherWith
                    fadeOut(tween(120))
            } else {
                fadeIn(tween(180)) togetherWith
                    (slideOutHorizontally(tween(240)) { width -> width / 4 } + fadeOut(tween(180)))
            }
        },
        label = "settingsSection"
    ) { currentPage ->
        if (currentPage == null) {
            SettingsHomeScreen(
                onBackClick = onBackClick,
                onPageSelected = { pageIndex = it.ordinal },
                scrollState = homeScrollState,
                embedded = embedded
            )
        } else {
            BackHandler { pageIndex = NO_PAGE }
            SettingsSectionScreen(
                page = currentPage,
                viewModel = viewModel,
                isLoading = isLoading,
                systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                onModeHelpClicked = onModeHelpClicked,
                onSystemVpnSettingsClicked = onSystemVpnSettingsClicked,
                onPageSelected = { pageIndex = it.ordinal },
                embedded = embedded,
                isRunning = isRunning,
                onBack = { pageIndex = NO_PAGE }
            )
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
    embedded: Boolean,
    isRunning: Boolean,
    onBack: () -> Unit
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            // The host hides its own bar while a section is open (onDetailVisibilityChange), so this
            // one is the only title and the only back affordance on screen.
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
                SettingsPage.Managed -> ManagedModeSettingsPage(
                    viewModel = androidx.lifecycle.viewmodel.compose.viewModel()
                )
                SettingsPage.Kernel -> KernelSettingsPage(viewModel = viewModel, isRunning = isRunning)
                SettingsPage.Route -> RouteSettingsPage()
                SettingsPage.PolicyGroup -> PolicyGroupDetectionPage(viewModel = viewModel)
                SettingsPage.Tuning -> TuningSettingsPage(
                    systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                    onSystemVpnSettingsClicked = onSystemVpnSettingsClicked
                )
                SettingsPage.NodeFilter -> NodeFilterSettingsPage()
                SettingsPage.General -> GeneralSettingsPage(onPageSelected = onPageSelected)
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
            if (!embedded) {
                AppTopBar(
                    title = stringResource(R.string.title_settings),
                    onBackClick = onBackClick
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
        ) {
            // Every group a user reaches for most sits here as its own card; the set-once
            // knobs wait behind the general settings entry at the bottom.
            SettingsGroupCard(title = stringResource(R.string.settings_group_connection)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_privacy_24dp),
                    title = stringResource(R.string.title_vpn_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Vpn) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_share_24dp),
                    title = stringResource(R.string.title_local_proxy_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.LocalProxy) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_routing_24dp),
                    title = stringResource(R.string.title_dns_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Dns) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_qu_switch_24dp),
                    title = stringResource(R.string.title_mode_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Mode) }
                )
            }

            // Everything that decides where a request goes: the rules, the automatic pick, and the
            // node list it picks from.
            SettingsGroupCard(title = stringResource(R.string.settings_group_routing)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_routing_24dp),
                    title = stringResource(R.string.title_route_rules),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Route) },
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
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_flash_on_24dp),
                    title = stringResource(R.string.title_policy_group),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.PolicyGroup) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_search_24dp),
                    title = stringResource(R.string.settings_node_filter),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.NodeFilter) }
                )
            }

            // The daily toggle: starting and stopping the engine.
            SettingsGroupCard(title = stringResource(R.string.settings_group_core)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_qu_switch_24dp),
                    title = stringResource(R.string.title_kernel_control),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Kernel) }
                )
            }

            SettingsGroupCard(title = stringResource(R.string.settings_group_appearance)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_settings_24dp),
                    title = stringResource(R.string.title_ui_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Appearance) }
                )
            }

            // Engine internals, traffic tuning, managed mode and the system entries: set once and
            // rarely revisited, so they stay behind one entry instead of four more rows here.
            SettingsGroupCard {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_settings_24dp),
                    title = stringResource(R.string.title_general_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.General) }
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