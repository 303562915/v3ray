package com.v2ray.ang.ui.mobile

import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.TranslatorsActivity
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsListItem
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.VersionInfoBlock
import com.v2ray.ang.vm.AboutViewModel
import com.v2ray.ang.vm.CheckUpdateViewModel

class AboutActivity : BaseComponentActivity() {

    private val viewModel: AboutViewModel by viewModels()
    private val updateViewModel: CheckUpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun ScreenContent() {
        AboutScreen(
            viewModel = viewModel,
            updateViewModel = updateViewModel,
            onBackClick = { finish() },
            onTranslatorsClick = {
                startActivity(Intent(this, TranslatorsActivity::class.java))
            }
        )
    }
}

@Composable
fun AboutScreen(
    viewModel: AboutViewModel,
    updateViewModel: CheckUpdateViewModel,
    onBackClick: () -> Unit,
    onTranslatorsClick: () -> Unit
) {
    val context = LocalContext.current
    var showOssDialog by remember { mutableStateOf(false) }

    val availableVersion by updateViewModel.availableVersion.collectAsStateWithLifecycle()
    val checkPreRelease by updateViewModel.checkPreRelease.collectAsStateWithLifecycle()

    // The update switches and the update check share one page now, so opening it is the
    // "check now" event: with auto-update on, one pass runs per page — no second screen, no poll.
    LaunchedEffect(Unit) { updateViewModel.autoUpdateCheck() }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_about),
                onBackClick = onBackClick
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsGroupCard(title = stringResource(R.string.settings_group_update)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_check_update_24dp),
                    title = stringResource(R.string.update_check_for_update),
                    subtitle = availableVersion
                        .takeIf { it.isNotEmpty() }
                        ?.let { stringResource(R.string.summary_update_available, it) },
                    onClick = { updateViewModel.checkForUpdates() },
                    divider = true,
                )
                SettingsSwitchItem(
                    icon = painterResource(R.drawable.ic_source_code_24dp),
                    title = stringResource(R.string.update_check_pre_release),
                    checked = checkPreRelease,
                    onCheckedChange = { updateViewModel.toggleCheckPreRelease(it) },
                    divider = true,
                )
                // One switch and one interval, not two rows writing the same preference: the switch
                // says whether any check happens, the interval says how often.
                var autoUpdate by remember {
                    mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false))
                }
                var autoCheckHours by remember {
                    mutableStateOf(
                        MmkvManager.decodeSettingsInt(AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS, 24)
                            // Only the offered steps mean anything: a value outside them (a stored 30,
                            // or 0 behind a re-enabled switch) reads as the default below.
                            .takeIf { it == 6 || it == 12 || it == 24 } ?: 24
                    )
                }
                SettingsSwitchItem(
                    title = stringResource(R.string.title_pref_auto_update),
                    summary = stringResource(R.string.summary_pref_auto_update),
                    checked = autoUpdate,
                    onCheckedChange = { enabled ->
                        autoUpdate = enabled
                        MmkvManager.encodeSettings(AppConfig.PREF_AUTO_UPDATE, enabled)
                        // A stale value behind an on switch would mean the picker cannot show what it
                        // stores; turning it on re-arms one of the offered steps instead.
                        val storedHours =
                            MmkvManager.decodeSettingsInt(AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS, 24)
                        if (enabled && !(storedHours == 6 || storedHours == 12 || storedHours == 24)) {
                            autoCheckHours = 24
                            MmkvManager.encodeSettings(AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS, 24)
                        }
                        // Turning it on acts now: the switch is the answer to "check when I open
                        // this page", so waiting for the next visit would look like it did nothing.
                        if (enabled) updateViewModel.autoUpdateCheck(force = true)
                    },
                    divider = true,
                )
                if (autoUpdate) {
                    SettingsListItem(
                        title = stringResource(R.string.title_auto_check_update),
                        entries = listOf(
                            stringResource(R.string.auto_check_6h),
                            stringResource(R.string.auto_check_12h),
                            stringResource(R.string.auto_check_daily)
                        ),
                        values = listOf("6", "12", "24"),
                        selectedValue = autoCheckHours.toString(),
                        onSelected = { value ->
                            val hours = value.toIntOrNull() ?: 24
                            autoCheckHours = hours
                            MmkvManager.encodeSettings(AppConfig.PREF_AUTO_CHECK_UPDATE_HOURS, hours)
                        },
                        divider = true,
                    )
                }
                // One choice instead of a switch: the phone may hold root, Shizuku or neither,
                // and the user is the one who knows which channel it should use.
                var installRoute by remember {
                    mutableStateOf(
                        MmkvManager.decodeSettingsString(
                            AppConfig.PREF_SILENT_INSTALL_ROUTE,
                            AppConfig.INSTALL_ROUTE_AUTO
                        ) ?: AppConfig.INSTALL_ROUTE_AUTO
                    )
                }
                SettingsListItem(
                    title = stringResource(R.string.title_silent_install_route),
                    entries = listOf(
                        stringResource(R.string.install_route_off),
                        stringResource(R.string.install_route_auto),
                        stringResource(R.string.install_route_shizuku),
                        stringResource(R.string.install_route_root)
                    ),
                    values = listOf(
                        AppConfig.INSTALL_ROUTE_OFF,
                        AppConfig.INSTALL_ROUTE_AUTO,
                        AppConfig.INSTALL_ROUTE_SHIZUKU,
                        AppConfig.INSTALL_ROUTE_ROOT
                    ),
                    selectedValue = installRoute,
                    onSelected = { route ->
                        installRoute = route
                        MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, route)
                    },
                    divider = true,
                )
                var confirmInstall by remember {
                    mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false))
                }
                SettingsSwitchItem(
                    title = stringResource(R.string.title_pref_confirm_install),
                    summary = stringResource(R.string.summary_pref_confirm_install),
                    checked = confirmInstall,
                    onCheckedChange = { enabled ->
                        confirmInstall = enabled
                        MmkvManager.encodeSettings(AppConfig.PREF_CONFIRM_INSTALL, enabled)
                    },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_cloud_download_24dp),
                    title = stringResource(R.string.title_download_page),
                    onClick = { viewModel.openDownloadPageUrl(context) }
                )
            }

            SettingsGroupCard(title = stringResource(R.string.settings_group_data)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_backup_24dp),
                    title = stringResource(R.string.title_configuration_backup_restore),
                    onClick = { context.startActivity(Intent(context, BackupActivity::class.java)) }
                )
            }

            SettingsGroupCard(title = stringResource(R.string.settings_group_app_info)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_source_code_24dp),
                    title = stringResource(R.string.title_source_code),
                    onClick = { viewModel.openSourceCodeUrl(context) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.license_24px),
                    title = stringResource(R.string.title_oss_license),
                    onClick = { showOssDialog = true },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_translate_24dp),
                    title = stringResource(R.string.title_translators),
                    onClick = onTranslatorsClick,
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_feedback_24dp),
                    title = stringResource(R.string.title_pref_feedback),
                    onClick = { viewModel.openIssuesUrl(context) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_telegram_24dp),
                    title = stringResource(R.string.title_tg_channel),
                    onClick = { viewModel.openTelegramChannelUrl(context) },
                    divider = true,
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_privacy_24dp),
                    title = stringResource(R.string.title_privacy_policy),
                    onClick = { viewModel.openPrivacyPolicyUrl(context) }
                )
            }

            VersionInfoBlock(versionText = updateViewModel.versionText)
            NavigationBarsSpacer()
        }
    }

    UpdateDialog(viewModel = updateViewModel)

    if (showOssDialog) {
        AlertDialog(
            onDismissRequest = { showOssDialog = false },
            title = { Text(stringResource(R.string.title_oss_license)) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            loadUrl("file:///android_asset/open_source_licenses.html")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 300.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { showOssDialog = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(bottom = 60.dp)
        )
    }
}
