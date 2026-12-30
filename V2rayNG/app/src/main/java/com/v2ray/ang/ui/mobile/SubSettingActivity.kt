package com.v2ray.ang.ui.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.LiquidGlassTopBarButton
import com.v2ray.ang.ui.mobile.compose.NavigationBarsBottomPadding
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.ReorderableListItem
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.compose.ThemeManager
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.ui.mobile.main.component.isGlassBackdropSupported
import com.v2ray.ang.vm.SubscriptionsViewModel
import com.v2ray.ang.vm.UsageOutcome
import kotlinx.coroutines.delay
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private val SubscriptionMotionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

private enum class SubscriptionShareAction(@StringRes val labelRes: Int) {
    QRCode(R.string.share_subscription_qrcode),
    Clipboard(R.string.share_subscription_clipboard)
}

private data class SubscriptionDeleteTarget(val guid: String, val name: String)

/** Actions behind a profile card's overflow menu, as Bettbox's profile menu offers them. */
private enum class SubscriptionMenuAction(
    @StringRes val labelRes: Int,
    /** Whether the action needs a source url; a manually added profile has none. */
    val needsUrl: Boolean
) {
    Update(R.string.title_sub_update, true),
    RefreshUsage(R.string.sub_info_refresh, false),
    /** Puts the airport's generated strategy group back; the node page can delete it. */
    GenerateGroup(R.string.menu_item_import_config_policy_group, false),
    Share(R.string.acc_share_subscription, true),
    Edit(R.string.acc_edit, false),
    Delete(R.string.acc_delete, false),
}

private data class SubscriptionMenuTarget(val guid: String, val url: String, val name: String)

/**
 * What a card prints under its name.
 *
 * The traffic line is the one worth reading, so it gets the louder style; the fallbacks exist so a
 * card with no numbers says why instead of looking like the old card.
 */
private enum class SubscriptionSubtitleKind { Quota, Note, NoteError, Url }

class SubSettingActivity : BaseComponentActivity() {
    private val viewModel: SubscriptionsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun ScreenContent() {
        val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
        SubSettingScreen(
            viewModel = viewModel,
            isLoading = isLoading,
            onBackClick = { finish() },
            onAddClick = { startActivity(Intent(this, SubEditActivity::class.java)) },
            onSubUpdate = { viewModel.updateSubscriptions() },
            onSingleSubUpdate = { subId -> viewModel.updateSubscriptions(subId) },
            onEditSub = { subId ->
                startActivity(Intent(this, SubEditActivity::class.java).putExtra("subId", subId))
            },
            onRemoveSub = { subId -> removeSub(subId) },
            onGenerateGroup = viewModel::ensurePolicyGroup,
            onShareQRCode = viewModel::shareQRCode,
            onShareClipboard = { url -> viewModel.shareClipboard(url) }
        )
    }

    override fun onResume() {
        super.onResume()
        viewModel.reload()
    }

    private fun removeSub(subId: String) {
        viewModel.remove(subId)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubSettingScreen(
    viewModel: SubscriptionsViewModel,
    isLoading: Boolean,
    onBackClick: () -> Unit,
    onAddClick: () -> Unit,
    onSubUpdate: () -> Unit,
    onSingleSubUpdate: (String) -> Unit,
    onEditSub: (String) -> Unit,
    onRemoveSub: (String) -> Unit,
    onGenerateGroup: (String) -> Unit = {},
    onShareQRCode: (String) -> Unit,
    onShareClipboard: (String) -> Unit,
    /**
     * Height of the floating bars the host draws over this screen. As a tab, the add button has to
     * clear them; as its own activity there is nothing underneath it.
     */
    fabBottomInset: Dp = 0.dp,
    embedded: Boolean = false,
    /** Fired after the enabled switch flips, so the host can rebuild the nodes tab's groups. */
    onGroupsChanged: () -> Unit = {}
) {
    val subscriptions by viewModel.subsFlow.collectAsStateWithLifecycle()
    val usageOutcomes by viewModel.usageOutcomes.collectAsStateWithLifecycle()
    // The traffic and expiry on a card ride in the subscription's response headers, which used to
    // arrive only on a full update. The list asks for those headers when it opens instead, so a
    // card never sits on a quota from days ago — the view model throttles the repeated calls.
    LaunchedEffect(Unit) { viewModel.refreshUsageInfo() }
    // Coming back from the editor is how a profile is added here; without this the list kept the
    // snapshot it was composed with and the new card only appeared after a tab switch.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.reload() }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var pendingUpdateSubId by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<SubscriptionDeleteTarget?>(null) }
    val confirmRemove by rememberMmkvBool(AppConfig.PREF_CONFIRM_REMOVE, false)

    var shareTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Profile whose overflow menu is open; Bettbox-style actions live behind the card's menu. */
    var menuTarget by remember { mutableStateOf<SubscriptionMenuTarget?>(null) }
    val qrCodeBitmap by viewModel.qrCode.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
    // Standalone screen: capture its content only. The embedded tab's top bar is hosted by MainScreen.
    val glassBackdrop = rememberLayerBackdrop()
    val liquidGlass by ThemeManager.liquidGlass.collectAsStateWithLifecycle()
    val glassActive = !embedded && liquidGlass.isGlass && isGlassBackdropSupported()
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        viewModel.move(from.index, to.index)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_sub_setting),
                onBackClick = onBackClick,
                isLoading = isLoading,
                visible = !embedded,
                actions = {
                    LiquidGlassTopBarButton(
                        onClick = {
                            pendingUpdateSubId = null
                            showUpdateDialog = true
                        },
                        painter = painterResource(R.drawable.ic_restore_24dp),
                        contentDescription = stringResource(R.string.acc_update_subscriptions),
                        backdrop = glassBackdrop.takeIf { glassActive },
                        liquidGlass = liquidGlass,
                    )
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(end = SUB_FAB_MARGIN, bottom = SUB_FAB_MARGIN + fabBottomInset)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add_24dp),
                    contentDescription = stringResource(R.string.acc_add_subscription)
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (glassActive) Modifier.layerBackdrop(glassBackdrop) else Modifier)
        ) {
            if (subscriptions.isEmpty()) {
                EmptySubscriptionsState(
                    onAddClick = onAddClick,
                    modifier = Modifier.weight(1f)
                )
            } else {
                val pullState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = isLoading,
                    onRefresh = onSubUpdate,
                    modifier = Modifier.weight(1f),
                    state = pullState,
                    indicator = {
                        // Both hosts show subscription updates in their top bar.
                        if (!isLoading) {
                            PullToRefreshDefaults.Indicator(
                                state = pullState,
                                isRefreshing = false,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    }
                ) {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScrollbar(lazyListState),
                    // The floating add button reserves 96dp, so the last card stays reachable.
                    contentPadding = PaddingValues(
                        bottom = NavigationBarsBottomPadding().calculateBottomPadding() + SUB_FAB_RESERVE
                    )
                ) {
                    itemsIndexed(
                        items = subscriptions,
                        key = { _, item -> item.guid }
                    ) { index, subCache ->
                        val usageInfo = subCache.subscription.usageInfo
                        // Three shapes reach here: headers (used + total), notice nodes with both
                        // numbers, and notice nodes that only say what is left — the last one is
                        // what subconverter-style airports publish, so it gets its own line.
                        val usageText = usageInfo?.let { info ->
                            when {
                                info.total > 0L -> stringResource(
                                    R.string.sub_info_traffic,
                                    info.used.toTrafficString(),
                                    info.total.toTrafficString()
                                )

                                info.remaining > 0L -> stringResource(
                                    R.string.sub_info_remaining,
                                    info.remaining.toTrafficString()
                                )

                                info.used > 0L -> stringResource(
                                    R.string.sub_info_traffic,
                                    info.used.toTrafficString(),
                                    stringResource(R.string.sub_info_unlimited)
                                )

                                else -> null
                            }
                        }
                        val usageRatio = usageInfo
                            ?.takeIf { it.total > 0L }
                            ?.let { (it.used.toFloat() / it.total.toFloat()).coerceIn(0f, 1f) }
                        // The panel decides all three lines: a missing header leaves the traffic line
                        // and the expiry line off, while a zero expiry is its way of saying "no end".
                        // Expiry is counted in days rather than printed as a date: a number of days
                        // left reads at a glance, and it lets the colour carry the urgency.
                        val nowMillis = System.currentTimeMillis()
                        val nowSeconds = nowMillis / 1000L
                        val expireSeconds = usageInfo?.expire ?: 0L
                        val expired = expireSeconds > 0L && expireSeconds < nowSeconds
                        val expireDays = if (expireSeconds > 0L) {
                            daysOf(expireSeconds - nowSeconds)
                        } else {
                            0
                        }
                        val expireLevel = when {
                            expireSeconds <= 0L -> ExpireLevel.None
                            expired || expireDays <= 3 -> ExpireLevel.Urgent
                            expireDays <= 7 -> ExpireLevel.Soon
                            else -> ExpireLevel.Normal
                        }
                        val expireText = usageInfo?.let { info ->
                            when {
                                info.expire <= 0L -> stringResource(R.string.sub_info_no_expire)
                                expired -> stringResource(R.string.sub_info_expired, expireDays)
                                expireDays <= 0 -> stringResource(R.string.sub_info_expire_today)
                                else -> stringResource(R.string.sub_info_expire, expireDays)
                            }
                        }.orEmpty()
                        // The update line is relative too: the timestamp itself says nothing about
                        // whether the subscription is being kept current.
                        val updatedText = if (subCache.subscription.lastUpdated <= 0L) {
                            ""
                        } else {
                            stringResource(
                                R.string.sub_info_updated,
                                relativeTimeText(subCache.subscription.lastUpdated, nowMillis)
                            )
                        }
                        val outcome = usageOutcomes[subCache.guid]
                        val subtitleText: String?
                        val subtitleKind: SubscriptionSubtitleKind
                        when {
                            !usageText.isNullOrEmpty() -> {
                                subtitleText = usageText
                                subtitleKind = SubscriptionSubtitleKind.Quota
                            }

                            // Expiry without numbers: the card has something to report, so it
                            // prints no source url and no "still reading" note either.
                            usageInfo != null -> {
                                subtitleText = null
                                subtitleKind = SubscriptionSubtitleKind.Url
                            }

                            outcome == UsageOutcome.Reading -> {
                                subtitleText = stringResource(R.string.sub_info_reading)
                                subtitleKind = SubscriptionSubtitleKind.Note
                            }

                            outcome == UsageOutcome.Failed -> {
                                subtitleText = stringResource(R.string.sub_info_failed)
                                subtitleKind = SubscriptionSubtitleKind.NoteError
                            }

                            subCache.subscription.url.isNotEmpty() -> {
                                subtitleText = subCache.subscription.url
                                subtitleKind = SubscriptionSubtitleKind.Url
                            }

                            else -> {
                                subtitleText = null
                                subtitleKind = SubscriptionSubtitleKind.Url
                            }
                        }
                        val entrance = remember(subCache.guid) { Animatable(0f) }
                        LaunchedEffect(subCache.guid) {
                            delay(index.coerceAtMost(6) * 35L)
                            entrance.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(
                                    durationMillis = 300,
                                    easing = SubscriptionMotionEasing
                                )
                            )
                        }
                        ReorderableItem(reorderableState, key = subCache.guid) { isDragging ->
                            val itemScope = this
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        alpha = entrance.value
                                        translationY = (1f - entrance.value) * 18.dp.toPx()
                                    }
                            ) {
                                ReorderableListItem(
                                    scope = itemScope,
                                    isDragging = isDragging
                                ) {
                                    SubscriptionCard(
                                        remarks = subCache.subscription.remarks,
                                        subtitleText = subtitleText,
                                        subtitleKind = subtitleKind,
                                        usageRefreshing = outcome == UsageOutcome.Reading,
                                        enabled = subCache.subscription.enabled,
                                        usageRatio = usageRatio,
                                        updatedText = updatedText,
                                        updateFailed = subCache.subscription.lastUpdateFailed && subCache.subscription.url.isNotBlank(),
                                        retryEnabled = !isLoading && subCache.subscription.enabled,
                                        onRetry = { onSingleSubUpdate(subCache.guid) },
                                        expireText = expireText,
                                        expireLevel = expireLevel,
                                        onEnabledChange = { checked ->
                                            val updated = subCache.subscription.copy()
                                            updated.enabled = checked
                                            viewModel.update(subCache.guid, updated)
                                            onGroupsChanged()
                                        },
                                        onMenu = {
                                            menuTarget = SubscriptionMenuTarget(
                                                guid = subCache.guid,
                                                url = subCache.subscription.url,
                                                name = subCache.subscription.remarks
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    menuTarget?.let { target ->
        val actions = SubscriptionMenuAction.entries.filter {
            target.url.isNotEmpty() || !it.needsUrl
        }
        SelectListDialog(
            options = actions,
            optionText = { stringResource(it.labelRes) },
            onSelected = { action ->
                menuTarget = null
                when (action) {
                    SubscriptionMenuAction.Update -> {
                        pendingUpdateSubId = target.guid
                        showUpdateDialog = true
                    }
                    // Skips the throttle: someone tapping this wants the numbers now.
                    SubscriptionMenuAction.RefreshUsage -> viewModel.refreshUsageInfo(
                        force = true,
                        targetSubId = target.guid
                    )
                    SubscriptionMenuAction.GenerateGroup -> onGenerateGroup(target.guid)
                    SubscriptionMenuAction.Share -> {
                        shareTarget = Pair(target.guid, target.url)
                    }
                    SubscriptionMenuAction.Edit -> onEditSub(target.guid)
                    SubscriptionMenuAction.Delete -> {
                        if (confirmRemove) {
                            removeTarget = SubscriptionDeleteTarget(target.guid, target.name)
                        } else {
                            onRemoveSub(target.guid)
                        }
                    }
                }
            },
            onDismiss = { menuTarget = null }
        )
    }

    if (shareTarget != null) {
        val (_, url) = shareTarget!!
        SelectListDialog(
            options = SubscriptionShareAction.entries,
            optionText = { stringResource(it.labelRes) },
            onSelected = { action ->
                shareTarget = null
                when (action) {
                    SubscriptionShareAction.QRCode -> onShareQRCode(url)
                    SubscriptionShareAction.Clipboard -> onShareClipboard(url)
                }
            },
            onDismiss = { shareTarget = null }
        )
    }

    // QR Code Dialog
    if (qrCodeBitmap != null) {
        QRCodeDialog(
            bitmap = qrCodeBitmap,
            onDismiss = viewModel::dismissQRCode
        )
    }

    removeTarget?.let { target ->
        DeleteConfirmDialog(
            message = stringResource(R.string.confirm_delete_subscription_group),
            itemName = target.name,
            onConfirm = {
                removeTarget = null
                onRemoveSub(target.guid)
            },
            onDismiss = { removeTarget = null }
        )
    }

    if (showUpdateDialog) {
        SubscriptionUpdateDialog(
            onConfirm = {
                viewModel.updateSubscriptions(pendingUpdateSubId, forceUpdate = false)
            },
            onDismiss = { showUpdateDialog = false }
        )
    }
}

/** Side margin of a subscription card, so the list reads as cards instead of full-bleed rows. */
private val SUB_CARD_MARGIN = 12.dp

/** Half of the gap between two subscription cards; the other half comes from the neighbour. */
private val SUB_CARD_GAP = 4.dp
private val SUB_CARD_SHAPE = RoundedCornerShape(20.dp)

/** Radius of the tile that carries a profile's initial, as Bettbox's profile cards do. */
private val SUB_CARD_TILE = RoundedCornerShape(14.dp)

/** Margin of the floating add button from the screen edge. */
private val SUB_FAB_MARGIN = 16.dp

/** Room kept under the last card so the floating add button never covers it. */
private val SUB_FAB_RESERVE = 96.dp

/** The rounded square that shows a profile's initial, shared by the card and the header block. */
@Composable
private fun ProfileInitialTile(text: String) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(SUB_CARD_TILE)
            .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.take(1).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = accent
        )
    }
}

/** What the screen shows instead of the list when no subscription exists yet. */
@Composable
private fun EmptySubscriptionsState(onAddClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.title_update_subscription_no_subscription),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onAddClick) {
            Icon(
                painter = painterResource(R.drawable.ic_add_24dp),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.acc_add_subscription))
        }
    }
}

/**
 * One profile as a Bettbox-style card: an initial tile, the name, the on/off switch, an overflow
 * menu holding update/share/edit/delete, the traffic bar when the provider reports a quota, how
 * long ago it was updated, and how many days of the plan are left.
 *
 * The card is not a selector: which subscription the app uses is decided on the nodes tab's group
 * bar, where the node list it controls actually lives. This page only reports and configures.
 */
@Composable
private fun SubscriptionCard(
    remarks: String,
    subtitleText: String?,
    subtitleKind: SubscriptionSubtitleKind,
    usageRefreshing: Boolean,
    enabled: Boolean,
    usageRatio: Float?,
    updatedText: String,
    updateFailed: Boolean,
    retryEnabled: Boolean,
    onRetry: () -> Unit,
    expireText: String,
    expireLevel: ExpireLevel,
    onEnabledChange: (Boolean) -> Unit,
    onMenu: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SUB_CARD_MARGIN, vertical = SUB_CARD_GAP)
            .clip(SUB_CARD_SHAPE)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                        MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            )
            .border(
                width = 0.7.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                shape = SUB_CARD_SHAPE
            )
            .padding(start = 14.dp, top = 12.dp, end = 4.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileInitialTile(text = remarks)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = remarks,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // The line under the name carries the quota when there is one. Otherwise it says
                // what happened to the read, and only falls back to the url when nothing has been
                // tried yet: an unchanged-looking card is exactly what made this hard to read.
                if (subtitleText != null || usageRefreshing) {
                    val fromQuota = subtitleKind == SubscriptionSubtitleKind.Quota
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        subtitleText?.let { text ->
                            Text(
                                text = text,
                                style = if (fromQuota) {
                                    MaterialTheme.typography.bodyMedium
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                fontWeight = if (fromQuota) FontWeight.Medium else FontWeight.Normal,
                                color = if (subtitleKind == SubscriptionSubtitleKind.NoteError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                        if (usageRefreshing) {
                            Spacer(modifier = Modifier.width(6.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 1.5.dp
                            )
                        }
                    }
                }
            }
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                modifier = Modifier.scale(0.7f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary
                )
            )
            IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert_24dp),
                    contentDescription = stringResource(R.string.acc_more),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        if (updateFailed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.sub_update_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onRetry, enabled = retryEnabled) {
                    Text(stringResource(R.string.update_retry))
                }
            }
        }
        if (usageRatio != null) {
            val animatedUsage by animateFloatAsState(
                targetValue = usageRatio,
                animationSpec = tween(
                    durationMillis = 420,
                    easing = SubscriptionMotionEasing
                ),
                label = "subscriptionUsage"
            )
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { animatedUsage },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = accent,
                trackColor = accent.copy(alpha = 0.16f)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = updatedText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (expireText.isNotEmpty()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = expireText,
                    style = MaterialTheme.typography.bodySmall,
                    // Days left, so the colour can say what the number says: error once the plan
                    // is over or nearly over, a warning tone inside the last week, neutral after.
                    color = when (expireLevel) {
                        ExpireLevel.Urgent -> MaterialTheme.colorScheme.error
                        ExpireLevel.Soon -> MaterialTheme.colorScheme.tertiary
                        ExpireLevel.Normal, ExpireLevel.None -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1
                )
            }
        }
    }
}

/** How close a plan is to its end, only used to pick the colour of the days-left line. */
private enum class ExpireLevel { None, Normal, Soon, Urgent }

private const val SECONDS_PER_DAY = 86_400L

/**
 * Whole days from [deltaSeconds] to the expiry, rounded up: a plan that ends in an hour still reads
 * "1 day left", and an overdue one reads how many days it has been over instead of a negative count.
 */
private fun daysOf(deltaSeconds: Long): Int {
    return if (deltaSeconds >= 0L) {
        ((deltaSeconds + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY).toInt()
    } else {
        (((-deltaSeconds) + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY).toInt().coerceAtLeast(1)
    }
}

/** "just now" / "N min ago" / "N h ago" / "N d ago" for the last-update line. */
@Composable
private fun relativeTimeText(timestampMillis: Long, nowMillis: Long): String {
    val elapsed = (nowMillis - timestampMillis).coerceAtLeast(0L) / 1000L
    return when {
        elapsed < 60L -> stringResource(R.string.sub_info_just_now)
        elapsed < 3_600L -> stringResource(R.string.sub_info_minutes_ago, (elapsed / 60L).toInt())
        elapsed < SECONDS_PER_DAY -> stringResource(R.string.sub_info_hours_ago, (elapsed / 3_600L).toInt())
        else -> stringResource(R.string.sub_info_days_ago, (elapsed / SECONDS_PER_DAY).toInt())
    }
}
