package com.v2ray.ang.ui.mobile

import android.content.Context
import android.content.Intent
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.ContributionCredit
import com.v2ray.ang.dto.ContributionCreditsParser
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.handler.UpdatePolicy
import com.v2ray.ang.ui.TranslatorsActivity
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.ContributionBoard
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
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

// 关于页的卡片几何与字号取自 unicanta 的关于页（`ui/screen/AboutScreen.kt` 与
// `ui/component/AppCards.kt`、`ui/fl/FlTypography.kt`）：13dp 左右留白、12dp 圆角、每张卡片
// 上下 4dp 呼吸、卡片之间 6dp；字号 22 / 15 / 13 / 12 / 11sp。页面里不再自己插 Spacer，
// 卡片间距只有一个来源。

private val CardInset = 13.dp
private val CardCorner = 12.dp
private val CardRowInset = 4.dp
private val CardRowGap = 6.dp
private val CardPaddingH = 14.dp
private val CardPaddingV = 11.dp

private val TitleStyle = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.W700)
private val RowTitleStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
private val FootnoteStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
private val CaptionStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp)
private val ActionStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)

@Composable
fun AboutScreen(
    viewModel: AboutViewModel,
    updateViewModel: CheckUpdateViewModel,
    onBackClick: () -> Unit,
    onTranslatorsClick: () -> Unit
) {
    val context = LocalContext.current
    var showSponsorCode by remember { mutableStateOf(false) }
    var showChannelPicker by remember { mutableStateOf(false) }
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

    // 安装通道与各通道此刻能不能用：页面里要显示当前值，选择弹窗要显示每条的摘要，
    // 所以两者都提到页面级，不让弹窗去猜 Column 里的局部变量。
    var installChannel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        installChannel = withContext(Dispatchers.IO) { currentInstallChannel(context) }
    }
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
    val systemSummary = stringResource(R.string.install_route_system_ready)
    val channel = installChannel
    val channelLabel = when (channel) {
        CHANNEL_ROOT -> stringResource(R.string.install_route_root)
        CHANNEL_SHIZUKU -> stringResource(R.string.install_route_shizuku)
        else -> stringResource(R.string.installer_system)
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
                .padding(top = 6.dp, bottom = 28.dp),
            // 每张卡片之间只有这一个行距，页面里不再自己插 Spacer。
            verticalArrangement = Arrangement.spacedBy(CardRowGap)
        ) {
            AboutHero(versionText = updateViewModel.versionText)

            // 更新这件事的画面就是这张卡：状态、进度、线路、失败原因都在上面。整行可点 ——
            // 查到新版本时点它就是「开始下载」，下载中点它是「停止」。
            UpdateCard(
                state = updateState,
                onCheck = { updateViewModel.check() },
                onStartDownload = { updateViewModel.startDownload() },
                onCancelDownload = { updateViewModel.cancelDownload() },
                onInstall = { updateViewModel.installReady() },
            )

            var autoUpdate by remember {
                mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_AUTO_UPDATE, false))
            }
            var confirmInstall by remember {
                mutableStateOf(MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_INSTALL, false))
            }
            // 自动更新 + 开发版：两个开关并排，一行装下。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardInset, vertical = CardRowInset),
                horizontalArrangement = Arrangement.spacedBy(CardRowGap),
            ) {
                AboutToggleTile(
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
                    modifier = Modifier.weight(1f),
                )
                AboutToggleTile(
                    title = stringResource(R.string.update_check_pre_release),
                    checked = checkPreRelease,
                    onCheckedChange = { updateViewModel.toggleCheckPreRelease(it) },
                    modifier = Modifier.weight(1f),
                )
            }

            // 安装前确认 + 安装方式：左边开关，右边一行「装到哪里」，点开选 root / Shizuku / 系统安装器。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardInset, vertical = CardRowInset),
                horizontalArrangement = Arrangement.spacedBy(CardRowGap),
            ) {
                AboutToggleTile(
                    title = stringResource(R.string.title_pref_confirm_install),
                    checked = confirmInstall,
                    onCheckedChange = { enabled ->
                        confirmInstall = enabled
                        MmkvManager.encodeSettings(AppConfig.PREF_CONFIRM_INSTALL, enabled)
                    },
                    modifier = Modifier.weight(1f),
                )
                AboutActionTile(
                    title = stringResource(R.string.title_silent_install_route),
                    value = channelLabel,
                    // 「自动」时显示的就是它此刻会先落到哪一条，不是另写一个「自动」。
                    onClick = { showChannelPicker = true },
                    modifier = Modifier.weight(1f),
                )
            }

            // 「应用信息」只回答"这个包是谁做的"：翻译的人（另有名单页）、贡献榜、赞赏方式。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardInset, vertical = CardRowInset)
                    .clip(RoundedCornerShape(CardCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                AboutLinkRow(
                    iconRes = R.drawable.ic_translate_24dp,
                    title = stringResource(R.string.title_translators),
                    onClick = onTranslatorsClick,
                )
                AboutCardDivider()
                ContributionBoard(
                    credits = credits,
                    expanded = boardExpanded,
                    onToggle = { boardExpanded = !boardExpanded }
                )
                // 榜收起时它自己不画收尾线，这一行下面要补一条；展开时它末尾已经画过。
                if (!boardExpanded) AboutCardDivider()
                AboutLinkRow(
                    iconRes = R.drawable.ic_qr_code_24dp,
                    title = stringResource(R.string.title_sponsor_code),
                    onClick = { showSponsorCode = true },
                    divider = false,
                )
            }

            // 最新版本（原「下载页」）：一条路，整行可点。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardInset, vertical = CardRowInset)
                    .clip(RoundedCornerShape(CardCorner))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                AboutLinkRow(
                    iconRes = R.drawable.ic_cloud_download_24dp,
                    title = stringResource(R.string.title_download_page),
                    onClick = { viewModel.openDownloadPageUrl(context) },
                    divider = false,
                )
            }

            // 「最近更新」放最下面、默认折叠：它答的是「最近几版改了什么」，是翻到底才要找的东西。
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

            NavigationBarsSpacer()
        }
    }

    UpdateDialog(viewModel = updateViewModel)

    if (showSponsorCode) {
        SponsorCodeDialog(onDismiss = { showSponsorCode = false })
    }

    if (showChannelPicker) {
        val options = listOf(CHANNEL_ROOT, CHANNEL_SHIZUKU, CHANNEL_SYSTEM)
        SelectListDialog(
            options = options,
            optionText = { option ->
                when (option) {
                    CHANNEL_ROOT -> stringResource(R.string.install_route_root)
                    CHANNEL_SHIZUKU -> stringResource(R.string.install_route_shizuku)
                    else -> stringResource(R.string.installer_system)
                }
            },
            optionSummary = { option ->
                when (option) {
                    CHANNEL_ROOT -> rootSummary
                    CHANNEL_SHIZUKU -> shizukuSummary
                    else -> systemSummary
                }
            },
            selectedOption = channel,
            showRadio = true,
            title = stringResource(R.string.title_silent_install_route),
            onSelected = { selected ->
                showChannelPicker = false
                if (selected != installChannel) {
                    installChannel = selected
                    applyInstallChannel(selected)
                    // 选中 Shizuku 就顺带申请授权：已授权时 requestPermission 直接按已授权回报。
                    if (selected == CHANNEL_SHIZUKU) {
                        updateViewModel.requestInstallAccess()
                    }
                }
            },
            onDismiss = { showChannelPicker = false },
        )
    }
}

/** 页头：图标、名称、版本。几何与字号照 unicanta 的 `AppHero`。 */
@Composable
private fun AboutHero(versionText: String) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardInset + 3.dp, vertical = CardRowInset + 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 只用 PNG 的 ic_launcher_foreground，不加载 mipmap/ic_launcher：后者在
        // mipmap-anydpi-v26 里是 adaptive-icon XML，Compose 的 painterResource 解析它会在
        // 部分系统上直接抛异常闪退。本项目其它入口（抽屉、TV 抽屉）同样只用这张 PNG。
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.mipmap.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                colorFilter = ColorFilter.tint(scheme.onPrimary, BlendMode.SrcIn),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = TitleStyle,
                color = scheme.onSurface,
            )
            Text(
                text = versionText,
                style = FootnoteStyle,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** 卡片里的一行：图标、标题、可选的右侧动作文字；整行可点。 */
@Composable
private fun AboutLinkRow(
    iconRes: Int,
    title: String,
    onClick: () -> Unit,
    action: String? = null,
    divider: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = CardPaddingH, vertical = CardPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = scheme.primary,
        )
        Spacer(Modifier.width(11.dp))
        Text(
            text = title,
            style = RowTitleStyle,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            Text(text = action, style = ActionStyle, color = scheme.primary, maxLines = 1)
        }
    }
    if (divider) AboutCardDivider()
}

/** 同组两张卡片之间的细线，缩进与行内文字对齐。 */
@Composable
private fun AboutCardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = CardPaddingH),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/** 开关块：标题 + 开关，整块可点。两个并排时各占一半宽。 */
@Composable
private fun AboutToggleTile(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(CardCorner))
            .background(scheme.surfaceContainerLow)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = CardPaddingH, vertical = CardPaddingV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = CaptionStyle,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        // 默认尺寸的开关在这张半宽卡片里偏大，缩到 0.8 才和 11sp 的行高相称。
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.8f),
        )
    }
}

/** 取值的块：标题 + 当前值，点开选择。与 [AboutToggleTile] 同高同宽。 */
@Composable
private fun AboutActionTile(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(CardCorner))
            .background(scheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = CardPaddingH, vertical = CardPaddingV),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = CaptionStyle,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = ActionStyle,
            color = scheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ---------------------------------------------------------------- 安装通道检测与映射

/** 安装通道的选择值：把「静默通道」和「兜底安装器」两个 pref 合成的一个单选。 */
private const val CHANNEL_SHIZUKU = "shizuku"
private const val CHANNEL_ROOT = "root"
private const val CHANNEL_SYSTEM = "system"

/** 各通道此刻能不能用，进页面读一次；检测的是环境，不是选择。 */
private data class EnvDetection(val root: Boolean = false)

private fun detectEnv(context: Context): EnvDetection =
    EnvDetection(root = ShizukuInstaller.rootLikely(context))

/**
 * 两个 pref 的当前组合对应哪个通道。
 *
 * 没固定过（`auto`，首装默认）时列表里没有第四项可显示：按安装时真正会走的顺序回落到第一条
 * 可用的，也就是 root → Shizuku → 系统安装器，显示的正是它此刻会先落到哪一条。
 */
private fun currentInstallChannel(context: Context): String {
    val silent = MmkvManager.decodeSettingsString(
        AppConfig.PREF_SILENT_INSTALL_ROUTE,
        AppConfig.INSTALL_ROUTE_AUTO,
    ) ?: AppConfig.INSTALL_ROUTE_AUTO
    val installer = MmkvManager.decodeSettingsString(
        AppConfig.PREF_INSTALLER,
        AppConfig.INSTALLER_AUTO,
    ) ?: AppConfig.INSTALLER_AUTO
    // 存量里可能还是旧的合并选择（含已下线的 InstallerX）：先归一，再按归一后的值显示。
    val (route, fallback) = UpdatePolicy.migrateLegacyInstallerChoice(silent, installer)
    if (route != silent || fallback != installer) {
        MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, route)
        MmkvManager.encodeSettings(AppConfig.PREF_INSTALLER, fallback)
    }
    return when (route) {
        AppConfig.INSTALL_ROUTE_SHIZUKU -> CHANNEL_SHIZUKU
        AppConfig.INSTALL_ROUTE_ROOT -> CHANNEL_ROOT
        AppConfig.INSTALL_ROUTE_OFF -> CHANNEL_SYSTEM
        else -> autoChannel(context)
    }
}

/** 「自动」此刻会先试哪一条：root 有没有、Shizuku 在不在，其余交给系统安装器。 */
private fun autoChannel(context: Context): String = when {
    ShizukuInstaller.rootLikely(context) -> CHANNEL_ROOT
    ShizukuInstaller.access(context) != ShizukuInstaller.Access.MISSING -> CHANNEL_SHIZUKU
    else -> CHANNEL_SYSTEM
}

/** 选中 [channel] 后写回两个 pref；安装逻辑仍分别读它们，这里只是入口。 */
private fun applyInstallChannel(channel: String) {
    val (silent, installer) = when (channel) {
        CHANNEL_SHIZUKU -> AppConfig.INSTALL_ROUTE_SHIZUKU to AppConfig.INSTALLER_AUTO
        CHANNEL_ROOT -> AppConfig.INSTALL_ROUTE_ROOT to AppConfig.INSTALLER_AUTO
        else -> AppConfig.INSTALL_ROUTE_OFF to AppConfig.INSTALLER_SYSTEM
    }
    MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, silent)
    MmkvManager.encodeSettings(AppConfig.PREF_INSTALLER, installer)
}
