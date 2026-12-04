package com.v2ray.ang.ui.mobile.dashboard

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.CoreServiceManager
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.colorFabActive
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveDark
import com.v2ray.ang.ui.mobile.compose.colorFabInactiveLight
import com.v2ray.ang.ui.mobile.compose.colorPing
import com.v2ray.ang.ui.mobile.compose.colorPingRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max

/** Card metrics shared by every dashboard tile, taken from FlClash/Bettbox. */
private val CARD_RADIUS = RoundedCornerShape(24.dp)
private val CARD_PADDING = 16.dp
private val CARD_GAP = 12.dp

/** How often the memory card re-reads the system memory info while it is on screen. */
private const val MEMORY_SAMPLE_INTERVAL_MS = 2_000L

/**
 * Home dashboard: connection state, outbound identity, live throughput and shortcuts.
 *
 * Mirrors the card stack FlClash and Bettbox open on. Everything is sampled on one 1 s loop; the
 * traffic counters are read from the core, which resets them on every read, so the delta over the
 * elapsed interval is the current rate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    isRunning: Boolean,
    status: MainStatus,
    displayText: String,
    selectedGuid: String?,
    onAction: (MainAction) -> Unit,
    modifier: Modifier = Modifier,
    contentPaddingBottom: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val context = LocalContext.current
    val traffic = rememberTraffic(isRunning)
    val uptimeMillis = rememberUptime(isRunning)
    val profile = remember(selectedGuid) {
        selectedGuid?.let { MmkvManager.decodeServerConfig(it) }
    }
    val test = (status as? MainStatus.ConnectionTest)?.result
    val testing = status is MainStatus.Testing

    // Bettbox lets the dashboard be rearranged; here that becomes choosing which cards are shown
    // and in what order. Both choices are short comma-joined lists in the settings store, so the
    // layout costs no memory and survives restarts.
    var editing by rememberSaveable { mutableStateOf(false) }
    var hiddenCards by remember { mutableStateOf(readHiddenCards()) }
    var cardOrder by remember { mutableStateOf(readCardOrder()) }
    val setCardVisible: (DashboardSection, Boolean) -> Unit = { card, visible ->
        hiddenCards = if (visible) hiddenCards - card else hiddenCards + card
        writeHiddenCards(hiddenCards)
    }
    val moveCard: (DashboardSection, Int) -> Unit = { card, delta ->
        val from = cardOrder.indexOf(card)
        val to = from + delta
        if (from >= 0 && to in cardOrder.indices) {
            cardOrder = cardOrder.toMutableList().apply { add(to, removeAt(from)) }
            writeCardOrder(cardOrder)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.menu_home)) },
                actions = {
                    TextButton(onClick = { editing = !editing }) {
                        Text(
                            text = stringResource(
                                if (editing) R.string.acc_save else R.string.action_edit
                            )
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 16.dp + contentPaddingBottom
            ),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP)
        ) {
            if (editing && hiddenCards.isNotEmpty()) {
                item(key = "hidden-cards") {
                    HiddenCardsCard(
                        hiddenCards = hiddenCards,
                        onRestore = { card -> setCardVisible(card, true) }
                    )
                }
            }
            val visibleCards = cardOrder.filter { it !in hiddenCards }
            visibleCards.forEachIndexed { index, section ->
                // While editing, every card gets a small strip above it with the move controls, so
                // the order can be changed without a drag gesture that fights the list scroll.
                if (editing) {
                    item(key = "${section.key}-order") {
                        CardOrderBar(
                            title = stringResource(section.titleRes),
                            canMoveUp = index > 0,
                            canMoveDown = index < visibleCards.lastIndex,
                            onMoveUp = { moveCard(section, -1) },
                            onMoveDown = { moveCard(section, 1) }
                        )
                    }
                }
                item(key = section.key) {
                    when (section) {
                        DashboardSection.Connection -> ConnectionCard(
                            isRunning = isRunning,
                            uptimeMillis = uptimeMillis,
                            profileName = profile?.remarks.orEmpty(),
                            profileServer = profile?.server.orEmpty(),
                            displayText = displayText,
                            delay = test?.delayMillis,
                            testing = testing,
                            onToggle = { onAction(MainAction.ToggleService) },
                            onTest = { onAction(MainAction.TestCurrentServer) },
                            onHide = if (editing) ({ setCardVisible(DashboardSection.Connection, false) }) else null
                        )

                        DashboardSection.Exit -> ExitCard(
                            result = test,
                            testing = testing,
                            onTest = { onAction(MainAction.TestCurrentServer) },
                            onHide = if (editing) ({ setCardVisible(DashboardSection.Exit, false) }) else null
                        )

                        DashboardSection.Speed -> SpeedCard(
                            traffic = traffic,
                            onHide = if (editing) ({ setCardVisible(DashboardSection.Speed, false) }) else null
                        )

                        DashboardSection.Memory -> MemoryCard(
                            onHide = if (editing) ({ setCardVisible(DashboardSection.Memory, false) }) else null
                        )

                        DashboardSection.Shortcuts -> ShortcutCard(
                            onTest = { onAction(MainAction.TestCurrentServer) },
                            onTestAll = { onAction(MainAction.TestAllServers) },
                            onUpdateSubscriptions = { onAction(MainAction.UpdateSubscriptions) },
                            onOpenPerApp = {
                                context.startActivity(
                                    android.content.Intent(
                                        context,
                                        com.v2ray.ang.ui.mobile.PerAppProxyActivity::class.java
                                    )
                                )
                            },
                            onHide = if (editing) ({ setCardVisible(DashboardSection.Shortcuts, false) }) else null
                        )
                    }
                }
            }
        }
    }
}

/**
 * Cards the home dashboard can show, hide and reorder, following Bettbox's dashboard widgets in a
 * smaller set. The [key] doubles as the stored id; [defaultVisible] decides what a fresh install
 * opens with, so a card that costs a sample loop stays behind the edit screen until it is asked for.
 */
private enum class DashboardSection(
    val key: String,
    val titleRes: Int,
    val defaultVisible: Boolean = true,
) {
    Connection("connection", R.string.dashboard_current_node),
    Exit("exit", R.string.dashboard_exit_title),
    Speed("speed", R.string.dashboard_speed_title),
    Memory("memory", R.string.dashboard_memory_title, defaultVisible = false),
    Shortcuts("shortcuts", R.string.dashboard_shortcuts);

    companion object {
        fun fromKey(key: String): DashboardSection? = entries.firstOrNull { it.key == key }
    }
}

private fun readHiddenCards(): Set<DashboardSection> {
    val visibleRaw = MmkvManager.decodeSettingsString(AppConfig.PREF_DASHBOARD_VISIBLE_CARDS)
    val hidden = if (visibleRaw == null) {
        // Older builds stored the hidden ids instead; translate once so nothing jumps on upgrade.
        val hiddenRaw = MmkvManager.decodeSettingsString(AppConfig.PREF_DASHBOARD_HIDDEN_CARDS).orEmpty()
        if (hiddenRaw.isEmpty()) {
            DashboardSection.entries.filter { !it.defaultVisible }.toSet()
        } else {
            hiddenRaw.split(',').mapNotNull { DashboardSection.fromKey(it.trim()) }.toSet()
        }
    } else {
        val visible = visibleRaw.split(',').mapNotNull { DashboardSection.fromKey(it.trim()) }.toSet()
        DashboardSection.entries.filter { it !in visible }.toSet()
    }
    return hidden
}

private fun writeHiddenCards(cards: Set<DashboardSection>) {
    // Stored in declaration order so the value is stable and diffable.
    MmkvManager.encodeSettings(
        AppConfig.PREF_DASHBOARD_VISIBLE_CARDS,
        DashboardSection.entries.filter { it !in cards }.joinToString(",") { it.key }
    )
}

private fun readCardOrder(): List<DashboardSection> {
    val raw = MmkvManager.decodeSettingsString(AppConfig.PREF_DASHBOARD_CARD_ORDER).orEmpty()
    val stored = raw.split(',').mapNotNull { DashboardSection.fromKey(it.trim()) }.distinct()
    // Ids added by a newer build are appended in declaration order, so an upgrade never loses a card.
    return stored + DashboardSection.entries.filter { it !in stored }
}

private fun writeCardOrder(order: List<DashboardSection>) {
    MmkvManager.encodeSettings(
        AppConfig.PREF_DASHBOARD_CARD_ORDER,
        order.joinToString(",") { it.key }
    )
}

//region sampling

private data class DashboardTraffic(
    val downBps: Long = 0,
    val upBps: Long = 0,
    val totalDown: Long = 0,
    val totalUp: Long = 0,
)

@Composable
private fun rememberTraffic(isRunning: Boolean): DashboardTraffic {
    var state by remember { mutableStateOf(DashboardTraffic()) }

    LaunchedEffect(isRunning) {
        if (!isRunning) {
            state = DashboardTraffic()
            return@LaunchedEffect
        }
        var lastAt = SystemClock.elapsedRealtime()
        var totalDown = 0L
        var totalUp = 0L


        while (isActive) {
            val now = SystemClock.elapsedRealtime()
            val seconds = max(1L, now - lastAt) / 1000.0
            lastAt = now

            val sample = withContext(Dispatchers.IO) {
                var down = 0L
                var up = 0L
                CoreServiceManager.queryAllOutboundTrafficStats().forEach { stat ->
                    when (stat.direction) {
                        AppConfig.DOWNLINK -> down += stat.value
                        AppConfig.UPLINK -> up += stat.value
                    }
                }
                down to up
            }
            totalDown += sample.first
            totalUp += sample.second

            val downBps = (sample.first / seconds).toLong()



            state = DashboardTraffic(
                downBps = downBps,
                upBps = (sample.second / seconds).toLong(),
                totalDown = totalDown,
                totalUp = totalUp
            )
            delay(1000)
        }
    }
    return state
}

@Composable
private fun rememberUptime(isRunning: Boolean): Long {
    var uptime by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isRunning) {
        if (!isRunning) {
            uptime = 0L
            return@LaunchedEffect
        }
        val startedAt = SystemClock.elapsedRealtime()
        while (isActive) {
            uptime = SystemClock.elapsedRealtime() - startedAt
            delay(1000)
        }
    }
    return uptime
}

private data class MemoryUsage(val usedBytes: Long = 0L, val totalBytes: Long = 0L) {
    val fraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/** System memory, sampled only while the memory card is on screen. */
@Composable
private fun rememberMemoryUsage(): MemoryUsage {
    val context = LocalContext.current
    var usage by remember { mutableStateOf(MemoryUsage()) }
    LaunchedEffect(Unit) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return@LaunchedEffect
        val info = ActivityManager.MemoryInfo()
        while (isActive) {
            withContext(Dispatchers.Default) { manager.getMemoryInfo(info) }
            usage = MemoryUsage(
                usedBytes = info.totalMem - info.availMem,
                totalBytes = info.totalMem
            )
            delay(MEMORY_SAMPLE_INTERVAL_MS)
        }
    }
    return usage
}

//endregion

//region cards

@Composable
private fun ConnectionCard(
    isRunning: Boolean,
    uptimeMillis: Long,
    profileName: String,
    profileServer: String,
    displayText: String,
    delay: Long?,
    testing: Boolean,
    onToggle: () -> Unit,
    onTest: () -> Unit,
    onHide: (() -> Unit)? = null,
) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_qu_switch_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_current_node),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            StatusChip(isRunning = isRunning)
            if (onHide != null) {
                Spacer(Modifier.width(4.dp))
                HideCardButton(onHide)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = profileName.ifEmpty { stringResource(R.string.dashboard_no_profile) },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (profileServer.isNotEmpty()) profileServer else displayText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (isRunning) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "${stringResource(R.string.dashboard_uptime)} ${formatUptime(uptimeMillis)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            ConnectKnob(isRunning = isRunning, onToggle = onToggle)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            DelayBadge(delay = delay, testing = testing, onClick = onTest)
        }
    }
}

/**
 * Outbound identity: where the current node exits and which address the probe saw. Tapping the card
 * re-runs the probe, the same way Bettbox's network detection tile refreshes.
 */
@Composable
private fun ExitCard(
    result: ConnectionTestResult?,
    testing: Boolean,
    onTest: () -> Unit,
    onHide: (() -> Unit)? = null,
) {
    DashboardCard(onClick = onTest) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_explore_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_exit_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (onHide != null) {
                Spacer(Modifier.width(4.dp))
                HideCardButton(onHide)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = result?.country?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.dashboard_no_country),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = result?.ipAddress?.takeIf { it.isNotBlank() }
                        ?: if (testing) "…" else "—",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = stringResource(R.string.dashboard_exit_ip),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Process-free system memory readout; BETTbox keeps the same tile next to its speed widget. */
@Composable
private fun MemoryCard(onHide: (() -> Unit)? = null) {
    val usage = rememberMemoryUsage()
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_source_code_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_memory_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(
                    R.string.dashboard_memory_usage,
                    formatBytes(usage.usedBytes),
                    formatBytes(usage.totalBytes)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onHide != null) {
                Spacer(Modifier.width(4.dp))
                HideCardButton(onHide)
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(usage.fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun SpeedCard(traffic: DashboardTraffic, onHide: (() -> Unit)? = null) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_promotion_24dp),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.dashboard_speed_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(
                    R.string.dashboard_total_traffic,
                    formatBytes(traffic.totalDown + traffic.totalUp)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onHide != null) {
                Spacer(Modifier.width(4.dp))
                HideCardButton(onHide)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                SpeedValue(label = stringResource(R.string.dashboard_download), bps = traffic.downBps)
                Spacer(Modifier.height(6.dp))
                SpeedValue(
                    label = stringResource(R.string.dashboard_upload),
                    bps = traffic.upBps,
                    secondary = true
                )
            }
        }
    }
}

@Composable
private fun ShortcutCard(
    onTest: () -> Unit,
    onTestAll: () -> Unit,
    onUpdateSubscriptions: () -> Unit,
    onOpenPerApp: () -> Unit,
    onHide: (() -> Unit)? = null,
) {
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.dashboard_shortcuts),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (onHide != null) {
                HideCardButton(onHide)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortcutChip(
                iconRes = R.drawable.ic_stopwatch_24dp,
                label = stringResource(R.string.dashboard_test_current),
                onClick = onTest,
                modifier = Modifier.weight(1f)
            )
            ShortcutChip(
                iconRes = R.drawable.ic_refresh_24dp,
                label = stringResource(R.string.dashboard_test_all),
                onClick = onTestAll,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortcutChip(
                iconRes = R.drawable.ic_cloud_download_24dp,
                label = stringResource(R.string.dashboard_update_subscriptions),
                onClick = onUpdateSubscriptions,
                modifier = Modifier.weight(1f)
            )
            ShortcutChip(
                iconRes = R.drawable.ic_per_apps_24dp,
                label = stringResource(R.string.per_app_proxy_settings),
                onClick = onOpenPerApp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Hidden cards stay reachable while the dashboard is being edited, so nothing can be lost. */
@Composable
private fun HiddenCardsCard(
    hiddenCards: Set<DashboardSection>,
    onRestore: (DashboardSection) -> Unit,
) {
    DashboardCard {
        Text(
            text = stringResource(R.string.dashboard_hidden_cards),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            hiddenCards.forEach { card ->
                ShortcutChip(
                    iconRes = R.drawable.ic_add_24dp,
                    label = stringResource(card.titleRes),
                    onClick = { onRestore(card) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Small trailing button that hides its card; only composed while the dashboard is edited. */
@Composable
private fun HideCardButton(onHide: () -> Unit) {
    IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_delete_24dp),
            contentDescription = stringResource(R.string.dashboard_hide_card),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

/** Edit-mode strip above a card: its name plus the two buttons that move it up or down. */
@Composable
private fun CardOrderBar(
    title: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(32.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = stringResource(R.string.dashboard_move_up),
                tint = if (canMoveUp) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = 180f }
            )
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(32.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_expand_more_24dp),
                contentDescription = stringResource(R.string.dashboard_move_down),
                tint = if (canMoveDown) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

//endregion

//region pieces

@Composable
private fun DashboardCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val shape = CARD_RADIUS
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(CARD_PADDING),
        content = content
    )
}

@Composable
private fun StatusChip(isRunning: Boolean) {
    val color = if (isRunning) colorPing else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = stringResource(
                if (isRunning) R.string.dashboard_status_running else R.string.dashboard_status_stopped
            ),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun ConnectKnob(isRunning: Boolean, onToggle: () -> Unit) {
    val actionLabel = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)
    val isDarkTheme = LocalDarkTheme.current
    val scope = rememberCoroutineScope()
    // The spin that used to sit on the node tab's connect bar: press to start winds the icon a
    // little over two turns while the service comes up, and stopping snaps it back to zero.
    val spin = remember { Animatable(0f) }
    LaunchedEffect(isRunning) {
        if (!isRunning) spin.snapTo(0f)
    }
    Box(
        modifier = Modifier
            .size(56.dp)
            // Same knob the node tab's bar carried: the state colour when connected, the neutral
            // inactive colour otherwise, and no glow — the card is flat like the rest of the page.
            .clip(CircleShape)
            .background(
                if (isRunning) {
                    colorFabActive
                } else if (isDarkTheme) {
                    colorFabInactiveDark
                } else {
                    colorFabInactiveLight
                }
            )
            .clickable {
                if (!isRunning) {
                    scope.launch {
                        spin.animateTo(
                            targetValue = 720f,
                            animationSpec = tween(durationMillis = 3000)
                        )
                    }
                }
                onToggle()
            }
            .semantics {
                contentDescription = actionLabel
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(
                if (isRunning) R.drawable.ic_stop_24dp else R.drawable.ic_play_24dp
            ),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer { rotationZ = spin.value }
        )
    }
}

@Composable
private fun SpeedValue(label: String, bps: Long, secondary: Boolean = false) {
    Row(verticalAlignment = Alignment.Bottom) {
        Icon(
            painter = painterResource(
                if (secondary) R.drawable.ic_promotion_24dp else R.drawable.ic_cloud_download_24dp
            ),
            contentDescription = null,
            tint = if (secondary) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatRate(bps),
                style = if (secondary) {
                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                } else {
                    MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                },
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun DelayBadge(delay: Long?, testing: Boolean, onClick: () -> Unit) {
    val (text, color) = when {
        // The first probe after connect runs by itself, so the badge has to show it is working
        // rather than sit on a dash the user has to interpret.
        delay == null && testing -> "…" to MaterialTheme.colorScheme.primary
        delay == null -> "—" to MaterialTheme.colorScheme.onSurfaceVariant
        delay < 0 -> stringResource(R.string.dashboard_timeout) to colorPingRed
        delay < 600 -> "$delay ms" to colorPing
        else -> "$delay ms" to colorFabActive
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = "${stringResource(R.string.dashboard_delay)} $text",
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
private fun ShortcutChip(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

//endregion

//region formatting

private fun formatRate(bps: Long): String = when {
    bps >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
    bps >= 1024L -> String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatUptime(millis: Long): String {
    val totalSeconds = millis / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

//endregion
