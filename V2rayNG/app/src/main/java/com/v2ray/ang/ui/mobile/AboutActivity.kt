package com.v2ray.ang.ui.mobile

import android.content.Context
import android.content.Intent
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.v2ray.ang.ui.TranslatorsActivity
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.ContributionBoard
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsPairPicker
import com.v2ray.ang.ui.mobile.compose.SettingsPairRow
import com.v2ray.ang.ui.mobile.compose.SettingsPairSwitch
import com.v2ray.ang.ui.mobile.compose.SponsorCodeDialog
import com.v2ray.ang.ui.mobile.compose.UpdateCard
import com.v2ray.ang.ui.mobile.compose.UpdateHistoryCard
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
                .padding(top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AboutHero(versionText = updateViewModel.versionText)

            // 更新这件事的画面就是这张卡：状态、进度、速度、线路、失败原因都在上面。整行可点 ——
            // 查到新版本时点它就是「开始下载」，下载中点它是「停止」。
            UpdateCard(
                state = updateState,
                onCheck = { updateViewModel.check() },
                onStartDownload = { updateViewModel.startDownload() },
                onCancelDownload = { updateViewModel.cancelDownload() },
                onInstall = { updateViewModel.installReady() },
            )

            SettingsGroupCard(title = stringResource(R.string.settings_group_update)) {
                var autoUpdate by remember {
                    mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false))
                }
                var confirmInstall by remember {
                    mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false))
                }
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

                // 自动更新 + 开发版：两个开关并排，一行装下，省掉两条独立开关的高度。
                SettingsPairRow(divider = true) {
                    SettingsPairSwitch(
                        title = stringResource(R.string.title_pref_auto_update),
                        checked = autoUpdate,
                        onCheckedChange = { enabled ->
                            autoUpdate = enabled
                            MmkvManager.encodeSettings(AppConfig.PREF_AUTO_UPDATE, enabled)
                            // 开 = 现在就开始一次检查；关 = 别替我下，包括当下这一份。
                            if (enabled) {
                                updateViewModel.autoUpdateCheck(force = true)
                            } else {
                                UpdateCenter.onAutoDownloadDisabled()
                            }
                        },
                    )
                    SettingsPairSwitch(
                        title = stringResource(R.string.update_check_pre_release),
                        checked = checkPreRelease,
                        onCheckedChange = { updateViewModel.toggleCheckPreRelease(it) },
                    )
                }

                // 安装前确认 + 静默安装通道：开关 + 选择并排。选中 Shizuku 且没授权时直接调授权。
                SettingsPairRow(divider = true) {
                    SettingsPairSwitch(
                        title = stringResource(R.string.title_pref_confirm_install),
                        checked = confirmInstall,
                        onCheckedChange = { enabled ->
                            confirmInstall = enabled
                            MmkvManager.encodeSettings(AppConfig.PREF_CONFIRM_INSTALL, enabled)
                        },
                    )
                    SettingsPairPicker(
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
                            // 对齐 unicanta：安装通道的 Auto 表示先试 Shizuku/root 静默 pm install，
                            // 只有静默路径失败才交系统安装器；InstallerX 保留为显式选择。
                            // 选中 Shizuku 就顺带申请授权：已授权时 requestPermission 直接按已授权回报，
                            // 不会重复弹框。
                            if (channel == CHANNEL_SHIZUKU) {
                                updateViewModel.requestInstallAccess()
                            }
                        },
                        optionSummaries = listOf(
                            shizukuSummary,
                            shizukuSummary,
                            rootSummary,
                            installerXSummary,
                            systemSummary,
                        ),
                    )
                }

                // 最新版本（原「下载页」）。
                SettingsMenuItem(
                    icon = painterResource(R.drawable.ic_cloud_download_24dp),
                    title = stringResource(R.string.title_download_page),
                    onClick = { viewModel.openDownloadPageUrl(context) }
                )
            }

            // 「最近更新」放最下面、默认折叠：它答的是「最近几版改了什么」，是翻到底才要找的东西。
            // 展开与否记在设置里，下次进来还是这个样子。
            if (history.isNotEmpty()) {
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

            // 应用信息只回答"这个包是谁做的"：翻译的人（另有名单页）、贡献榜、赞赏方式。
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

            NavigationBarsSpacer()
        }
    }

    UpdateDialog(viewModel = updateViewModel)

    if (showSponsorCode) {
        SponsorCodeDialog(onDismiss = { showSponsorCode = false })
    }
}

@Composable
private fun AboutHero(versionText: String) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 只用 PNG 的 ic_launcher_foreground，不加载 mipmap/ic_launcher：后者在
            // mipmap-anydpi-v26 里是 adaptive-icon XML，Compose 的 painterResource 解析它会在
            // 部分系统上直接抛异常闪退。本项目其它入口（抽屉、TV 抽屉）同样只用这张 PNG。
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                    colorFilter = ColorFilter.tint(scheme.onPrimary, BlendMode.SrcIn),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = versionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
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
    var silent = MmkvManager.decodeSettingsString(
        AppConfig.PREF_SILENT_INSTALL_ROUTE,
        AppConfig.INSTALL_ROUTE_AUTO,
    ) ?: AppConfig.INSTALL_ROUTE_AUTO
    var installer = MmkvManager.decodeSettingsString(
        AppConfig.PREF_INSTALLER,
        AppConfig.INSTALLER_AUTO,
    ) ?: AppConfig.INSTALLER_AUTO
    // Existing installs may retain the old combined-picker value, which explicitly disabled pm routes.
    if (silent == AppConfig.INSTALL_ROUTE_OFF && installer == AppConfig.INSTALLER_X) {
        silent = AppConfig.INSTALL_ROUTE_AUTO
        installer = AppConfig.INSTALLER_AUTO
        MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, silent)
        MmkvManager.encodeSettings(AppConfig.PREF_INSTALLER, installer)
    }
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
