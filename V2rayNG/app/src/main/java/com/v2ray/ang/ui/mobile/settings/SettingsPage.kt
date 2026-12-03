package com.v2ray.ang.ui.mobile.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.AboutActivity
import com.v2ray.ang.ui.mobile.BackupActivity
import com.v2ray.ang.ui.mobile.CheckUpdateActivity
import com.v2ray.ang.ui.mobile.LogcatActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.PreferenceGroupHeader
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.vm.SettingsViewModel
import android.content.Intent
import androidx.compose.ui.platform.LocalContext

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
    Mux(R.string.title_mux_settings, R.drawable.ic_flash_on_24dp),
    Fragment(R.string.title_fragment_settings, R.drawable.ic_flash_off_24dp),
    Observatory(R.string.title_observatory_settings, R.drawable.ic_stopwatch_24dp),
    Appearance(R.string.title_ui_settings, R.drawable.ic_settings_24dp),
    Advanced(R.string.title_advanced, R.drawable.ic_edit_24dp),
}

/** Settings host: shows the entry list, or the selected section over it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBackClick: () -> Unit,
    onModeHelpClicked: () -> Unit,
    onSystemVpnSettingsClicked: () -> Unit,
    embedded: Boolean = false
) {
    // -1 is the entry list; any other value indexes [SettingsPage].
    var pageIndex by rememberSaveable { mutableIntStateOf(NO_PAGE) }
    val page = SettingsPage.entries.getOrNull(pageIndex)
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val systemVpnSettingsAvailable by viewModel.systemVpnSettingsAvailable.collectAsStateWithLifecycle()

    if (page == null) {
        SettingsHomeScreen(
            onBackClick = onBackClick,
            onPageSelected = { pageIndex = it.ordinal },
            embedded = embedded
        )
    } else {
        BackHandler { pageIndex = NO_PAGE }
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            topBar = {
                AppTopBar(
                    title = stringResource(page.titleRes),
                    onBackClick = { pageIndex = NO_PAGE },
                    isLoading = isLoading
                )
            }
        ) { innerPadding ->
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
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
                    SettingsPage.Mux -> MuxSettingsPage()
                    SettingsPage.Fragment -> FragmentSettingsPage()
                    SettingsPage.Observatory -> ObservatorySettingsPage(viewModel = viewModel)
                    SettingsPage.Appearance -> AppearanceSettingsPage()
                    SettingsPage.Advanced -> AdvancedSettingsPage(
                        systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                        onSystemVpnSettingsClicked = onSystemVpnSettingsClicked
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
                NavigationBarsSpacer()
            }
        }
    }
}

private const val NO_PAGE = -1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsHomeScreen(
    onBackClick: () -> Unit,
    onPageSelected: (SettingsPage) -> Unit,
    embedded: Boolean
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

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
            PreferenceGroupHeader(title = stringResource(R.string.settings_group_connection))
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_privacy_24dp),
                title = stringResource(R.string.title_vpn_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Vpn) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_share_24dp),
                title = stringResource(R.string.title_local_proxy_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.LocalProxy) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_routing_24dp),
                title = stringResource(R.string.title_dns_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Dns) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_qu_switch_24dp),
                title = stringResource(R.string.title_mode_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Mode) }
            )

            PreferenceGroupHeader(title = stringResource(R.string.settings_group_core))
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_source_code_24dp),
                title = stringResource(R.string.title_core_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Core) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_flash_on_24dp),
                title = stringResource(R.string.title_mux_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Mux) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_flash_off_24dp),
                title = stringResource(R.string.title_fragment_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Fragment) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_stopwatch_24dp),
                title = stringResource(R.string.title_observatory_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Observatory) }
            )

            PreferenceGroupHeader(title = stringResource(R.string.settings_group_appearance))
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_settings_24dp),
                title = stringResource(R.string.title_ui_settings),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Appearance) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_edit_24dp),
                title = stringResource(R.string.title_advanced),
                showChevron = true,
                onClick = { onPageSelected(SettingsPage.Advanced) }
            )

            PreferenceGroupHeader(title = stringResource(R.string.title_more_entry_points))
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_backup_24dp),
                title = stringResource(R.string.title_configuration_backup_restore),
                onClick = { context.startActivity(Intent(context, BackupActivity::class.java)) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_logcat_24dp),
                title = stringResource(R.string.title_logcat),
                onClick = { context.startActivity(Intent(context, LogcatActivity::class.java)) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_check_update_24dp),
                title = stringResource(R.string.update_check_for_update),
                onClick = { context.startActivity(Intent(context, CheckUpdateActivity::class.java)) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_about_24dp),
                title = stringResource(R.string.title_about),
                onClick = { context.startActivity(Intent(context, AboutActivity::class.java)) }
            )

            Spacer(modifier = Modifier.height(24.dp))
            NavigationBarsSpacer()
        }
    }
}
