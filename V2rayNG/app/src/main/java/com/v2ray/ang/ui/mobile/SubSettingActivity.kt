package com.v2ray.ang.ui.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.MmkvManager.rememberMmkvBool
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.NavigationBarsBottomPadding
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.ReorderableListItem
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.util.Utils
import com.v2ray.ang.vm.SubscriptionsViewModel
import com.v2ray.ang.vm.UsageOutcome
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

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

    /**
     * Group id of the subscription the app is currently using. The subscriptions screen only reads
     * and rewrites the cache entry the nodes tab keeps in `AppConfig.CACHE_SUBSCRIPTION_ID`, then
     * asks the host to rebuild its group tabs.
     */
    private val activeGroupId = mutableStateOf("")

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
            onShareQRCode = viewModel::shareQRCode,
            onShareClipboard = { url -> viewModel.shareClipboard(url) },
            selectedGroupId = activeGroupId.value,
            onApplyGroup = { groupId -> applyGroup(groupId) }
        )
    }

    override fun onResume() {
        super.onResume()
        viewModel.reload()
        activeGroupId.value = MmkvManager
            .decodeSettingsString(AppConfig.CACHE_SUBSCRIPTION_ID, "")
            .orEmpty()
    }

    private fun applyGroup(groupId: String) {
        if (groupId.isEmpty()) return
        activeGroupId.value = groupId
        MmkvManager.encodeSettings(AppConfig.CACHE_SUBSCRIPTION_ID, groupId)
        SettingsChangeManager.makeSetupGroupTab()
    }

    private fun removeSub(subId: String) {
        viewModel.remove(subId)
    }
}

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
    onShareQRCode: (String) -> Unit,
    onShareClipboard: (String) -> Unit,
    /** Group id of the profile the app is currently using, marked as the active card. */
    selectedGroupId: String = "",
    /** Applies a profile, the same switch the proxy tab's group tabs perform. */
    onApplyGroup: (String) -> Unit = {},
    /**
     * Height of the floating bars the host draws over this screen. As a tab, the add button has to
     * clear them; as its own activity there is nothing underneath it.
     */
    fabBottomInset: Dp = 0.dp,
    embedded: Boolean = false
) {
    val subscriptions by viewModel.subsFlow.collectAsStateWithLifecycle()
    val usageOutcomes by viewModel.usageOutcomes.collectAsStateWithLifecycle()
    // The traffic and expiry on a card ride in the subscription's response headers, which used to
    // arrive only on a full update. The list asks for those headers when it opens instead, so a
    // card never sits on a quota from days ago — the view model throttles the repeated calls.
    LaunchedEffect(Unit) { viewModel.refreshUsageInfo() }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var pendingUpdateSubId by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<SubscriptionDeleteTarget?>(null) }
    val confirmRemove by rememberMmkvBool(AppConfig.PREF_CONFIRM_REMOVE, false)

    var shareTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Profile whose overflow menu is open; Bettbox-style actions live behind the card's menu. */
    var menuTarget by remember { mutableStateOf<SubscriptionMenuTarget?>(null) }
    val qrCodeBitmap by viewModel.qrCode.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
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
                    IconButton(onClick = {
                        pendingUpdateSubId = null
                        showUpdateDialog = true
                    }) {
                        Icon(painterResource(R.drawable.ic_restore_24dp), contentDescription = stringResource(R.string.acc_update_subscriptions))
                    }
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
        val activeName = subscriptions
            .firstOrNull { it.guid == selectedGroupId }
            ?.subscription
            ?.remarks
            .orEmpty()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (activeName.isNotEmpty()) {
                CurrentProfileHeader(
                    name = activeName,
                    onSelect = { onApplyGroup(selectedGroupId) }
                )
            }
            if (subscriptions.isEmpty()) {
                EmptySubscriptionsState(
                    onAddClick = onAddClick,
                    modifier = Modifier.weight(1f)
                )
            } else {
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScrollbar(lazyListState),
                    // The floating add button reserves 96dp, so the last card stays reachable.
                    contentPadding = PaddingValues(
                        bottom = NavigationBarsBottomPadding().calculateBottomPadding() + SUB_FAB_RESERVE
                    )
                ) {
                    itemsIndexed(
                        items = subscriptions,
                        key = { _, item -> item.guid }
                    ) { _, subCache ->
                        val usageInfo = subCache.subscription.usageInfo
                        val usageText = usageInfo?.let { info ->
                            val totalText = if (info.total > 0L) {
                                info.total.toTrafficString()
                            } else {
                                stringResource(R.string.sub_info_unlimited)
                            }
                            stringResource(
                                R.string.sub_info_traffic,
                                info.used.toTrafficString(),
                                totalText
                            )
                        }
                        val usageRatio = usageInfo
                            ?.takeIf { it.total > 0L }
                            ?.let { (it.used.toFloat() / it.total.toFloat()).coerceIn(0f, 1f) }
                        // The panel decides all three lines: a missing header leaves the traffic line
                        // and the expiry date off, while a zero expiry is its way of saying "no end".
                        val nowSeconds = System.currentTimeMillis() / 1000L
                        val expireSeconds = usageInfo?.expire ?: 0L
                        val expired = expireSeconds > 0L && expireSeconds < nowSeconds
                        val expireText = usageInfo?.let { info ->
                            when {
                                info.expire <= 0L -> stringResource(R.string.sub_info_no_expire)
                                else -> {
                                    val day = Utils.formatTimestamp(info.expire * 1000L, "yyyy-MM-dd")
                                    stringResource(
                                        if (expired) R.string.sub_info_expired else R.string.sub_info_expire,
                                        day
                                    )
                                }
                            }
                        }.orEmpty()
                        val updatedAt = Utils.formatTimestamp(subCache.subscription.lastUpdated)
                        val updatedText = if (updatedAt.isEmpty()) {
                            ""
                        } else {
                            stringResource(R.string.sub_info_updated, updatedAt)
                        }
                        val outcome = usageOutcomes[subCache.guid]
                        val subtitleText: String?
                        val subtitleKind: SubscriptionSubtitleKind
                        when {
                            !usageText.isNullOrEmpty() -> {
                                subtitleText = usageText
                                subtitleKind = SubscriptionSubtitleKind.Quota
                            }

                            outcome == UsageOutcome.Reading -> {
                                subtitleText = stringResource(R.string.sub_info_reading)
                                subtitleKind = SubscriptionSubtitleKind.Note
                            }

                            outcome == UsageOutcome.NoAccountHeaders -> {
                                subtitleText = stringResource(R.string.sub_info_no_headers)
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
                        ReorderableItem(reorderableState, key = subCache.guid) { isDragging ->
                            ReorderableListItem(
                                scope = this,
                                isDragging = isDragging
                            ) {
                                SubscriptionCard(
                                    remarks = subCache.subscription.remarks,
                                    subtitleText = subtitleText,
                                    subtitleKind = subtitleKind,
                                    enabled = subCache.subscription.enabled,
                                    usageRatio = usageRatio,
                                    updatedText = updatedText,
                                    expireText = expireText,
                                    expired = expired,
                                    isActive = subCache.guid == selectedGroupId,
                                    onSelect = { onApplyGroup(subCache.guid) },
                                    onEnabledChange = { checked ->
                                        val updated = subCache.subscription.copy()
                                        updated.enabled = checked
                                        viewModel.update(subCache.guid, updated)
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
                    SubscriptionMenuAction.RefreshUsage -> viewModel.refreshUsageInfo(force = true)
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
            subId = pendingUpdateSubId,
            onLoadingStateChanged = { loading -> viewModel.setLoading(loading) },
            onUpdated = { viewModel.reload() },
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

/**
 * The block above the list that names the profile currently in use. Hidden by the caller when no
 * profile is selected, so an empty selection never leaves an empty strip behind the top bar.
 */
@Composable
private fun CurrentProfileHeader(name: String, onSelect: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SUB_CARD_MARGIN, vertical = SUB_CARD_MARGIN)
            .clip(SUB_CARD_SHAPE)
            .background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent.copy(alpha = 0.55f), SUB_CARD_SHAPE)
            .clickable(onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.dashboard_current_node),
            style = MaterialTheme.typography.labelMedium,
            color = accent
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileInitialTile(text = name)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
 * One profile as a Bettbox-style card: an initial tile, the name and source url, the on/off switch,
 * an overflow menu holding update/share/edit/delete, the traffic bar when the provider reports a
 * quota, and the last update time. Tapping the card applies it, which is why the active profile is
 * the only one tinted and outlined.
 */
@Composable
private fun SubscriptionCard(
    remarks: String,
    subtitleText: String?,
    subtitleKind: SubscriptionSubtitleKind,
    enabled: Boolean,
    usageRatio: Float?,
    updatedText: String,
    expireText: String,
    expired: Boolean,
    isActive: Boolean,
    onSelect: () -> Unit,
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
                if (isActive) {
                    accent.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                }
            )
            .then(
                if (isActive) {
                    Modifier.border(1.dp, accent.copy(alpha = 0.55f), SUB_CARD_SHAPE)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onSelect)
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
                if (subtitleText != null) {
                    val fromQuota = subtitleKind == SubscriptionSubtitleKind.Quota
                    Text(
                        text = subtitleText,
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
                        overflow = TextOverflow.Ellipsis
                    )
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
        if (usageRatio != null) {
            Spacer(modifier = Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { usageRatio },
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
                    // An expiration the panel has already passed is the one line worth a colour.
                    color = if (expired) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1
                )
            }
        }
    }
}
