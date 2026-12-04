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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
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
    Advanced(R.string.title_advanced_settings, R.drawable.ic_edit_24dp),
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
    embedded: Boolean = false
) {
    // -1 is the entry list; any other value indexes [SettingsPage].
    var pageIndex by rememberSaveable { mutableIntStateOf(NO_PAGE) }
    val page = SettingsPage.entries.getOrNull(pageIndex)
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val systemVpnSettingsAvailable by viewModel.systemVpnSettingsAvailable.collectAsStateWithLifecycle()

    LaunchedEffect(page) { onDetailVisibilityChange(page != null) }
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
                onBack = { pageIndex = NO_PAGE }
            )
        }
    }
}

private const val NO_PAGE = -1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSectionScreen(
    page: SettingsPage,
    viewModel: SettingsViewModel,
    isLoading: Boolean,
    systemVpnSettingsAvailable: Boolean,
    onModeHelpClicked: () -> Unit,
    onSystemVpnSettingsClicked: () -> Unit,
    onBack: () -> Unit
) {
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
                SettingsPage.Advanced -> AdvancedSettingsPage(
                    viewModel = viewModel,
                    systemVpnSettingsAvailable = systemVpnSettingsAvailable,
                    onSystemVpnSettingsClicked = onSystemVpnSettingsClicked
                )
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
            // Every group is one card, the way the reference apps stack their settings rows.
            SettingsGroupCard(title = stringResource(R.string.settings_group_connection)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_privacy_24dp),
                    title = stringResource(R.string.title_vpn_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Vpn) }
                )
                SettingsGroupDivider()
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_share_24dp),
                    title = stringResource(R.string.title_local_proxy_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.LocalProxy) }
                )
                SettingsGroupDivider()
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_routing_24dp),
                    title = stringResource(R.string.title_dns_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Dns) }
                )
                SettingsGroupDivider()
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_qu_switch_24dp),
                    title = stringResource(R.string.title_mode_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Mode) }
                )
            }

            SettingsGroupCard(title = stringResource(R.string.settings_group_core)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_source_code_24dp),
                    title = stringResource(R.string.title_core_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Core) }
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

            SettingsGroupCard(title = stringResource(R.string.settings_group_advanced)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_edit_24dp),
                    title = stringResource(R.string.title_advanced_settings),
                    showChevron = true,
                    onClick = { onPageSelected(SettingsPage.Advanced) }
                )
            }

            SettingsGroupCard(title = stringResource(R.string.title_more_entry_points)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_backup_24dp),
                    title = stringResource(R.string.title_configuration_backup_restore),
                    onClick = { context.startActivity(Intent(context, BackupActivity::class.java)) }
                )
                SettingsGroupDivider()
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_logcat_24dp),
                    title = stringResource(R.string.title_logcat),
                    onClick = { context.startActivity(Intent(context, LogcatActivity::class.java)) }
                )
                SettingsGroupDivider()
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_check_update_24dp),
                    title = stringResource(R.string.update_check_for_update),
                    onClick = { context.startActivity(Intent(context, CheckUpdateActivity::class.java)) }
                )
                SettingsGroupDivider()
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

/** A settings group: its label, then the rows inside one rounded card. */
@Composable
private fun SettingsGroupCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    PreferenceGroupHeader(title = title)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        content = content
    )
}

/** Hairline between two rows of the same card, inset past the row's icon. */
@Composable
private fun SettingsGroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 52.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}
