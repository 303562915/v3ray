package com.v2ray.ang.ui.mobile

import android.content.Context
import android.content.Intent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.ContributionCredit
import com.v2ray.ang.dto.ContributionCreditsParser
import com.v2ray.ang.handler.AppUpdateManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.handler.UpdateGate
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
import com.v2ray.ang.ui.mobile.compose.UpdateCard
import com.v2ray.ang.ui.mobile.compose.UpdateHistoryCard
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

    val checkPreRelease by updateViewModel.checkPreRelease.collectAsStateWithLifecycle()
    val updateState by updateViewModel.state.collectAsStateWithLifecycle()
    val history by updateViewModel.history.collectAsStateWithLifecycle()
    // Shizuku 授权状态：进页面读一次，点「授权」后由 ViewModel 重读。
    val installAccess by updateViewModel.installAccess.collectAsStateWithLifecycle()
    // 上次自动安装失败、被放下的那一版：卡片旁边多一行「重新尝试」。
    val skippedVersion = UpdateGate.skippedVersion()
    var historyExpanded by rememberSaveable {
        mutableStateOf(
            MmkvManager.decodeSettingsBool(AppConfig.PREF_UPDATE_HISTORY_EXPANDED, false)
        )
    }

    // 进这一页就是那次「查一下」：一分钟内查过就不重复；查到新版本会直接开始下载，所以卡片上立刻
    // 就是进度条。「最近更新」与 Shizuku 授权状态各读一次，换通道时 `toggleCheckPreRelease` 会重读。
    LaunchedEffect(Unit) {
        updateViewModel.refreshInstallAccess()
        updateViewModel.loadHistory()
        updateViewModel.autoUpdateCheck()
    }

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
            // 更新这件事的画面就是这张卡：状态、进度、速度、线路、失败原因都在上面。整行可点 ——
            // 查到新版本时点它就是「开始下载」，下载中点它是「停止」。
            UpdateCard(
                state = updateState,
                onCheck = { updateViewModel.check() },
                onStartDownload = { updateViewModel.startDownload() },
                onCancelDownload = { updateViewModel.cancelDownload() },
                onInstall = { updateViewModel.installReady() },
            )

            SettingsGroupCard(title = stringResource(R.string.settings_group_update), modifier = Modifier.padding(top = 8.dp)) {
                // 这一版自动装过、没装上：一行「重新尝试」是回去的路。它同时清掉跳过标记和失败次数，
                // 否则 `check()` 还会因为次数用尽而拒绝自动下载。
                if (skippedVersion.isNotBlank()) {
                    SettingsMenuItem(
                        icon = painterResource(R.drawable.ic_cloud_download_24dp),
                        title = stringResource(R.string.update_retry_skipped, skippedVersion),
                        onClick = { updateViewModel.retrySkipped() },
                        divider = true,
                    )
                }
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
                // 安装前确认：和「自动更新」一样是一句就说得清的开关，紧跟其后，三个更新开关聚在一起。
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
                // 安装通道：把「静默通道」和「兜底安装器」合成一个选择，每项右侧带实时检测结果，
                // 哪个能用一眼就知道。切换只写两个 pref 的组合，安装逻辑不变。
                var installChannel by remember { mutableStateOf(currentInstallChannel()) }
                val envDetection by produceState(initialValue = EnvDetection()) {
                    value = withContext(Dispatchers.IO) { detectEnv(context) }
                }
                val shizukuSummary = when (installAccess) {
                    ShizukuInstaller.Access.READY -> stringResource(R.string.shizuku_state_ready)
                    ShizukuInstaller.Access.UNAUTHORIZED -> stringResource(R.string.shizuku_state_unauthorized)
                    ShizukuInstaller.Access.NOT_RUNNING -> stringResource(R.string.shizuku_state_not_running)
                    ShizukuInstaller.Access.MISSING -> stringResource(R.string.shizuku_state_missing)
                    null -> ""
                }
                val rootSummary = if (envDetection.root) {
                    stringResource(R.string.install_route_root_present)
                } else {
                    stringResource(R.string.install_route_root_absent)
                }
                val installerXSummary = if (envDetection.installerX) {
                    stringResource(R.string.install_route_installer_x_present)
                } else {
                    stringResource(R.string.install_route_installer_x_absent)
                }
                val systemSummary = stringResource(R.string.install_route_system_ready)
                SettingsListItem(
                    icon = painterResource(R.drawable.ic_system_update_24dp),
                    title = stringResource(R.string.title_silent_install_route),
                    entries = listOf(
                        stringResource(R.string.install_route_auto),
                        stringResource(R.string.install_route_shizuku),
                        stringResource(R.string.install_route_root),
                        stringResource(R.string.installer_x),
                        stringResource(R.string.installer_system),
                    ),
                    values = listOf(
                        CHANNEL_AUTO,
                        CHANNEL_SHIZUKU,
                        CHANNEL_ROOT,
                        CHANNEL_INSTALLER_X,
                        CHANNEL_SYSTEM,
                    ),
                    selectedValue = installChannel,
                    onSelected = { channel ->
                        installChannel = channel
                        applyInstallChannel(channel)
                    },
                    optionSummaries = listOf(
                        shizukuSummary,
                        shizukuSummary,
                        rootSummary,
                        installerXSummary,
                        systemSummary,
                    ),
                    divider = true,
                )
                // Shizuku 未授权时给一个「点这里授权」的入口，点它弹出 Shizuku 的授权框。
                if (installAccess == ShizukuInstaller.Access.UNAUTHORIZED) {
                    SettingsMenuItem(
                        icon = painterResource(R.drawable.ic_lock_24dp),
                        title = stringResource(R.string.shizuku_state_unauthorized),
                        onClick = { updateViewModel.requestInstallAccess() },
                        divider = true,
                    )
                }
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_cloud_download_24dp),
                    title = stringResource(R.string.title_download_page),
                    onClick = { viewModel.openDownloadPageUrl(context) }
                )
            }

            // 「最近更新」放最下面、默认折叠：它答的是「最近几版改了什么」，是翻到底才要找的东西。
            // 展开与否记在设置里，下次进来还是这个样子。
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                UpdateHistoryCard(
                    entries = history,
                    expanded = historyExpanded,
                    onToggle = {
                        historyExpanded = !historyExpanded
                        MmkvManager.encodeSettings(
                            AppConfig.PREF_UPDATE_HISTORY_EXPANDED,
                            historyExpanded
                        )
                    },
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

// ---------------------------------------------------------------- 安装通道检测与映射

/** 安装通道的选择值：把「静默通道」和「兜底安装器」两个 pref 合成的一个单选。 */
private const val CHANNEL_AUTO = "auto"
private const val CHANNEL_SHIZUKU = "shizuku"
private const val CHANNEL_ROOT = "root"
private const val CHANNEL_INSTALLER_X = "installer_x"
private const val CHANNEL_SYSTEM = "system"

/** 各通道此刻能不能用，进页面读一次；检测的是环境，不是选择。 */
private data class EnvDetection(
    val root: Boolean = false,
    val installerX: Boolean = false,
)

private fun detectEnv(context: Context): EnvDetection = EnvDetection(
    root = ShizukuInstaller.rootLikely(context),
    installerX = AppUpdateManager.installerXPresent(context),
)

/** 两个 pref 的当前组合对应哪个通道。 */
private fun currentInstallChannel(): String {
    val silent = MmkvManager.decodeSettingsString(
        AppConfig.PREF_SILENT_INSTALL_ROUTE,
        AppConfig.INSTALL_ROUTE_AUTO,
    ) ?: AppConfig.INSTALL_ROUTE_AUTO
    val installer = MmkvManager.decodeSettingsString(
        AppConfig.PREF_INSTALLER,
        AppConfig.INSTALLER_AUTO,
    ) ?: AppConfig.INSTALLER_AUTO
    return when {
        silent == AppConfig.INSTALL_ROUTE_SHIZUKU -> CHANNEL_SHIZUKU
        silent == AppConfig.INSTALL_ROUTE_ROOT -> CHANNEL_ROOT
        silent == AppConfig.INSTALL_ROUTE_OFF && installer == AppConfig.INSTALLER_X -> CHANNEL_INSTALLER_X
        silent == AppConfig.INSTALL_ROUTE_OFF && installer == AppConfig.INSTALLER_SYSTEM -> CHANNEL_SYSTEM
        else -> CHANNEL_AUTO
    }
}

/** 选中 [channel] 后写回两个 pref；安装逻辑仍分别读它们，这里只是入口。 */
private fun applyInstallChannel(channel: String) {
    val (silent, installer) = when (channel) {
        CHANNEL_SHIZUKU -> AppConfig.INSTALL_ROUTE_SHIZUKU to AppConfig.INSTALLER_AUTO
        CHANNEL_ROOT -> AppConfig.INSTALL_ROUTE_ROOT to AppConfig.INSTALLER_AUTO
        CHANNEL_INSTALLER_X -> AppConfig.INSTALL_ROUTE_OFF to AppConfig.INSTALLER_X
        CHANNEL_SYSTEM -> AppConfig.INSTALL_ROUTE_OFF to AppConfig.INSTALLER_SYSTEM
        else -> AppConfig.INSTALL_ROUTE_AUTO to AppConfig.INSTALLER_AUTO
    }
    MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, silent)
    MmkvManager.encodeSettings(AppConfig.PREF_INSTALLER, installer)
}
