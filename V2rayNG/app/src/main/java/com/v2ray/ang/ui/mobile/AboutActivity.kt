package com.v2ray.ang.ui.mobile

import android.content.Intent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.ContributionCredit
import com.v2ray.ang.dto.ContributionCreditsParser
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.ui.TranslatorsActivity
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.ContributionBoard
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsListItem
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.SponsorCodeDialog
import com.v2ray.ang.ui.mobile.compose.VersionInfoBlock
import com.v2ray.ang.util.Utils
import com.v2ray.ang.vm.AboutViewModel
import com.v2ray.ang.vm.CheckUpdateViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AboutActivity : BaseComponentActivity() {

    private val viewModel: AboutViewModel by viewModels()
    private val updateViewModel: CheckUpdateViewModel by viewModels()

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
    var showSponsorCode by remember { mutableStateOf(false) }
    var boardExpanded by rememberSaveable { mutableStateOf(false) }
    // 榜是静态数据（`assets/contributors.json`），进来读一次就够；收起再展开不重读。
    // 读盘放在 IO 线程：这是这一页唯一的磁盘访问，不该落在组合的主线程上。
    val credits by produceState(initialValue = emptyList<ContributionCredit>()) {
        value = withContext(Dispatchers.IO) {
            ContributionCreditsParser.parse(Utils.readTextFromAssets(context, "contributors.json"))
        }
    }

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
                    icon = painterResource(R.drawable.ic_explore_24dp),
                    title = stringResource(R.string.update_check_pre_release),
                    checked = checkPreRelease,
                    onCheckedChange = { updateViewModel.toggleCheckPreRelease(it) },
                    divider = true,
                )
                // One switch, no interval: auto-update means "check whenever the app starts or this
                // page opens", and the check itself is a single pass, not a background poll.
                var autoUpdate by remember {
                    mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false))
                }
                SettingsSwitchItem(
                    icon = painterResource(R.drawable.ic_refresh_24dp),
                    title = stringResource(R.string.title_pref_auto_update),
                    checked = autoUpdate,
                    onCheckedChange = { enabled ->
                        autoUpdate = enabled
                        MmkvManager.encodeSettings(AppConfig.PREF_AUTO_UPDATE, enabled)
                        // Turning it on acts now: the switch is the answer to "check when I open
                        // this page", so waiting for the next visit would look like it did nothing.
                        if (enabled) {
                            updateViewModel.autoUpdateCheck(force = true)
                        } else {
                            // 关掉的意思是「别替我下」，包括当下这一份。
                            UpdateCenter.onAutoDownloadDisabled()
                        }
                    },
                    divider = true,
                )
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
                    icon = painterResource(R.drawable.ic_system_update_24dp),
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
                    icon = painterResource(R.drawable.ic_action_done),
                    title = stringResource(R.string.title_pref_confirm_install),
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

            // 应用信息只回答"这个包是谁做的"：翻译的人（另有名单页）、贡献榜、赞助方式。
            // 源码、开源许可、反馈、群、隐私那几行都去掉了——它们是"去哪里找上游"，不是这个包的作者。
            SettingsGroupCard(title = stringResource(R.string.settings_group_app_info)) {
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_translate_24dp),
                    title = stringResource(R.string.title_translators),
                    onClick = onTranslatorsClick,
                    divider = true,
                )
                ContributionBoard(
                    credits = credits,
                    expanded = boardExpanded,
                    onToggle = { boardExpanded = !boardExpanded }
                )
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_qr_code_24dp),
                    title = stringResource(R.string.title_sponsor_code),
                    onClick = { showSponsorCode = true }
                )
            }

            VersionInfoBlock(versionText = updateViewModel.versionText)
            NavigationBarsSpacer()
        }
    }

    UpdateDialog(viewModel = updateViewModel)

    if (showSponsorCode) {
        SponsorCodeDialog(onDismiss = { showSponsorCode = false })
    }
}
