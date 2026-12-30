package com.v2ray.ang.vm

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.dto.mergePartialUpdate
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.dto.DashboardGroupMember
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.comparePolicyNodeCandidates
import com.v2ray.ang.dto.sortedForPolicyGroup
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.PolicyNodeCandidate
import com.v2ray.ang.dto.RealPingResult
import com.v2ray.ang.dto.TestProgressInfo
import com.v2ray.ang.dto.TestServiceMessage
import com.v2ray.ang.dto.TrafficSample
import com.v2ray.ang.dto.entities.NodeProbe
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.SwitchLog
import com.v2ray.ang.dto.entities.ServerAffiliationInfo
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.dto.entities.SubscriptionCache
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.enums.BalancerStrategyType
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.delay
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.extension.matchesPattern
import com.v2ray.ang.extension.serializable
import com.v2ray.ang.handler.AngConfigManager
import com.v2ray.ang.handler.AutoUpdateManager
import com.v2ray.ang.handler.ManagedRegionGroups
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.PolicyGroupMembers
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.handler.SubscriptionPolicyGroups
import com.v2ray.ang.handler.SubscriptionUpdater
import com.v2ray.ang.handler.UpdateCenter
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.ui.mobile.main.ConnectionRequest
import com.v2ray.ang.ui.mobile.main.afterReport
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainServiceEvent
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.ui.mobile.main.MainTestRequests
import com.v2ray.ang.ui.mobile.main.MainUiState
import com.v2ray.ang.ui.mobile.main.TestMode
import com.v2ray.ang.ui.mobile.main.component.ServerGroupUiState
import com.v2ray.ang.ui.mobile.main.component.ServerRowUiModel
import com.v2ray.ang.ui.mobile.main.component.buildServerRowUiModel
import com.v2ray.ang.ui.mobile.main.component.filterNodeRows
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.PatternSyntaxException

/** Called under the per-group lock. Other groups can read their cache while a miss is loading. */
internal suspend fun MutableMap<String, List<ServersCache>>.loadServerGroup(
    groupId: String,
    forceRefresh: Boolean,
    cacheMutex: Mutex,
    readServers: suspend () -> List<ServersCache>,
): List<ServersCache> {
    if (!forceRefresh) {
        val cached = cacheMutex.withLock { this[groupId] }
        if (cached != null) return cached
    }
    val servers = readServers()
    currentCoroutineContext().ensureActive()
    cacheMutex.withLock { this[groupId] = servers }
    return servers
}

internal fun locateProfileGroupId(subscriptionId: String, groups: List<GroupMapItem>): String? {
    // A blank ID in an imported profile means Default; a blank UI group ID means All.
    val groupId = subscriptionId.ifEmpty { AppConfig.DEFAULT_SUBSCRIPTION_ID }
    return groupId.takeIf { id -> groups.any { it.id == id } }
}

/**
 * 按下开关时当前出口必须有一个；选不到就要把策略组提到前面来。
 *
 * 策略组本身就是「自动选节点」的入口，优先把它作为当前出口；一个成员的过滤器都命中不了时
 * 才退回第一个可用单节点。返回 null 表示确实没有可连的东西。
 */
internal fun pickDefaultSelectionGuid(profiles: List<Pair<String, ProfileItem>>): String? {
    val usableNodes = profiles.map { it.second }.filter(::isUsableNode)
    // 策略组优先：手挑一个普通节点会绕过策略组，自动切换就白做了。
    profiles.firstOrNull { (_, profile) ->
        profile.configType == EConfigType.POLICYGROUP && policyGroupHasMember(profile, usableNodes)
    }?.let { return it.first }
    return profiles.firstOrNull { (_, profile) -> isUsableNode(profile) }?.first
}

/** 能生成出站的最小条件，与 CoreConfigContextBuilder 过滤策略组成员时保持一致。 */
private fun isUsableNode(profile: ProfileItem): Boolean =
    !profile.configType.isComplexType() &&
        profile.server.isNotNullEmpty() &&
        (Utils.isPureIpAddress(profile.server!!) || Utils.isValidUrl(profile.server!!))

/** 策略组的正则过滤器能否命中至少一个成员，用的是内核生成配置时的同一套匹配。 */
private fun policyGroupHasMember(group: ProfileItem, nodes: List<ProfileItem>): Boolean {
    if (nodes.isEmpty()) return false
    val filter = group.policyGroupFilter
    if (filter.isNullOrBlank()) return true
    val regex = try {
        Regex(filter)
    } catch (_: PatternSyntaxException) {
        null
    }
    return nodes.any { node ->
        if (regex != null) regex.containsMatchIn(node.remarks)
        else node.remarks.contains(filter)
    }
}

private fun applyTestDelayResults(
    servers: List<ServersCache>,
    updates: Map<String, RealPingResult>,
    probes: Map<String, NodeProbe>,
): List<ServersCache> = servers.map { server ->
    val result = updates[server.guid]
    // A TCPing result has its own field: it must never look like a real-connection figure.
    val delayMillis = when {
        result == null -> server.testDelayMillis
        result.onlyTcp -> server.testDelayMillis
        else -> result.delayMillis
    }
    val tcpMillis = when {
        result != null && result.onlyTcp -> result.delayMillis
        else -> server.tcpDelayMillis
    }
    val probe = probes[server.guid] ?: server.probe
    if (delayMillis == server.testDelayMillis && tcpMillis == server.tcpDelayMillis && probe === server.probe) {
        server
    } else {
        server.copy(testDelayMillis = delayMillis, tcpDelayMillis = tcpMillis, probe = probe)
    }
}

private fun applyTestDelayResultsToRows(
    rows: List<ServerRowUiModel>,
    updates: Map<String, RealPingResult>,
    probes: Map<String, NodeProbe>,
): List<ServerRowUiModel> = rows.map { row ->
    val result = updates[row.guid]
    val delayMillis = when {
        result == null -> row.testDelayMillis
        result.onlyTcp -> row.testDelayMillis
        else -> result.delayMillis
    }
    val tcpMillis = when {
        result != null && result.onlyTcp -> result.delayMillis
        else -> row.tcpDelayMillis
    }
    val probe = probes[row.guid] ?: row.probe
    if (delayMillis == row.testDelayMillis && tcpMillis == row.tcpDelayMillis && probe === row.probe) {
        row
    } else {
        row.copy(testDelayMillis = delayMillis, tcpDelayMillis = tcpMillis, probe = probe)
    }
}

class MainViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : BaseViewModel(application) {

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
    private val preloadDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    // Probe results are finite and must remain lossless until the ViewModel coalesces them.
    private val mainServiceEventChannel = Channel<MainServiceEvent>(Channel.UNLIMITED)

    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val safeIntent = intent ?: return
            val requestId = safeIntent.getStringExtra(MessageHelper.EXTRA_REQUEST_ID).orEmpty()
            val event = when (safeIntent.getIntExtra("key", 0)) {
                AppConfig.MSG_STATE_RUNNING -> MainServiceEvent.StateRunning
                AppConfig.MSG_STATE_NOT_RUNNING -> MainServiceEvent.StateNotRunning
                AppConfig.MSG_STATE_START_SUCCESS -> MainServiceEvent.StateStartSuccess
                AppConfig.MSG_STATE_START_FAILURE -> MainServiceEvent.StateStartFailure(
                    safeIntent.getStringExtra("content")
                )

                AppConfig.MSG_STATE_STOP_SUCCESS -> MainServiceEvent.StateStopSuccess
                AppConfig.MSG_MEASURE_DELAY_RESULT -> safeIntent
                    .serializable<ConnectionTestResult>("content")
                    ?.let { MainServiceEvent.MeasureDelayResult(it, requestId) }

                AppConfig.MSG_MEASURE_DELAY_CANCEL -> MainServiceEvent.MeasureDelayCancelled(requestId)

                AppConfig.MSG_MEASURE_CONFIG_SUCCESS -> safeIntent
                    .serializable<RealPingResult>("content")
                    ?.let { MainServiceEvent.MeasureConfigSuccess(it, requestId) }

                AppConfig.MSG_MEASURE_CONFIG_NOTIFY -> {
                    val info = safeIntent.serializable<TestProgressInfo>("content")
                    MainServiceEvent.MeasureConfigNotify(
                        progress = info?.text ?: safeIntent.getStringExtra("content").orEmpty(),
                        requestId = requestId,
                        guid = info?.guid,
                        mbps = info?.mbps ?: 0.0,
                        samples = info?.samples.orEmpty(),
                    )
                }

                AppConfig.MSG_MEASURE_CONFIG_FINISH -> MainServiceEvent.MeasureConfigFinish(
                    requestId
                )

                AppConfig.MSG_MEASURE_CONFIG_CANCEL -> MainServiceEvent.MeasureConfigCancelled(requestId)

                AppConfig.MSG_SUB_UPDATE_COMPLETE -> MainServiceEvent.SubscriptionUpdateComplete(
                    safeIntent.getStringExtra("content")?.toIntOrNull() ?: 0
                )

                // The daemon owns the only traffic reader; this keeps the newest sample for the
                // dashboard and must not go through the UI state, which would recompose the page.
                AppConfig.MSG_TRAFFIC_STATS -> {
                    safeIntent.serializable<TrafficSample>("content")?.let { _traffic.value = it }
                    null
                }

                else -> null
            }
            event?.let { mainServiceEventChannel.trySend(it) }
        }
    }

    private fun registerServiceReceiver() {
        runCatching {
            ContextCompat.registerReceiver(
                app,
                serviceReceiver,
                IntentFilter(AppConfig.BROADCAST_ACTION_ACTIVITY),
                Utils.receiverFlags()
            )
            MessageHelper.sendMsg2Service(app, AppConfig.MSG_REGISTER_CLIENT, "")
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to register main service receiver", it)
        }
    }

    private fun unregisterServiceReceiver() {
        runCatching {
            MessageHelper.sendMsg2Service(app, AppConfig.MSG_UNREGISTER_CLIENT, "")
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to unregister service client", it)
        }
        runCatching {
            app.unregisterReceiver(serviceReceiver)
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to unregister main service receiver", it)
        }
        mainServiceEventChannel.close()
    }

    // ---------- UI state ----------
    /** Latest one-second traffic sample broadcast by the daemon; the dashboard is its only reader. */
    private val _traffic = MutableStateFlow(TrafficSample())
    val traffic: StateFlow<TrafficSample> = _traffic.asStateFlow()

    private val _uiState = MutableStateFlow(
        MainUiState(
            selectedGroupId = getSelectedSubscriptionId(),
            selectedGuid = getSelectServer(),
            confirmRemove = getConfirmRemove(),
            doubleColumnDisplay = getDoubleColumnDisplay(),
            searchQuery = savedStateHandle[SEARCH_QUERY_KEY] ?: ""
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    /** Node page layout: the group-tab pager, or a flat list that shows every group in order. */
    private val _nodesListView = MutableStateFlow(SettingsManager.isNodesListView())
    val nodesListView: StateFlow<Boolean> = _nodesListView.asStateFlow()

    /** Groups left out of the node page; their profiles and servers are untouched. */
    private val _hiddenGroupIds = MutableStateFlow(SettingsManager.hiddenGroupIds())
    val hiddenGroupIds: StateFlow<Set<String>> = _hiddenGroupIds.asStateFlow()

    /** Node page card density: loose / standard / tight. */
    private val _nodesCardDensity = MutableStateFlow(SettingsManager.nodesCardDensity())
    val nodesCardDensity: StateFlow<String> = _nodesCardDensity.asStateFlow()

    /** Whether the flat list pins the current group header while its rows scroll. */
    private val _nodesStickyHeader = MutableStateFlow(SettingsManager.isNodesStickyHeaderEnabled())
    val nodesStickyHeader: StateFlow<Boolean> = _nodesStickyHeader.asStateFlow()

    /** Node page display mode: list / grid / waterfall / tabs. */
    private val _nodesDisplayMode = MutableStateFlow(SettingsManager.nodesDisplayMode())
    val nodesDisplayMode: StateFlow<String> = _nodesDisplayMode.asStateFlow()

    /** Servers hidden from the node page; their profiles stay stored. */
    private val _hiddenServerGuids = MutableStateFlow(SettingsManager.hiddenServerGuids())
    val hiddenServerGuids: StateFlow<Set<String>> = _hiddenServerGuids.asStateFlow()

    /** Node GUIDs marked as favorites; persisted and shared by every policy-group surface. */
    private val _favoriteServerGuids = MutableStateFlow(SettingsManager.favoriteServerGuids())
    val favoriteServerGuids: StateFlow<Set<String>> = _favoriteServerGuids.asStateFlow()

    /** Reveal hidden servers without unhiding them, so they can be managed in place. */
    private val _showHiddenServers = MutableStateFlow(SettingsManager.isShowHiddenServersEnabled())
    val showHiddenServers: StateFlow<Boolean> = _showHiddenServers.asStateFlow()

    /** Groups folded on the node page's flat list; persisted so a fold survives leaving the tab. */
    private val _collapsedGroupIds = MutableStateFlow(SettingsManager.collapsedGroupIds())
    val collapsedGroupIds: StateFlow<Set<String>> = _collapsedGroupIds.asStateFlow()

    internal data class PolicyGroupNodeCard(
        val entry: DashboardGroupEntry,
        val rows: List<ServerRowUiModel>,
    ) {
        val guid: String get() = entry.id
        val remarks: String get() = entry.name
        val canTest: Boolean get() = entry.canTest
    }

    private val _policyGroupNodeCardsBase = MutableStateFlow<List<PolicyGroupNodeCard>>(emptyList())
    val dashboardGroups: StateFlow<List<DashboardGroupEntry>> = _policyGroupNodeCardsBase
        .map { cards -> cards.map { it.entry } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _searchQuery = MutableStateFlow(uiState.value.searchQuery)
    internal val policyGroupNodeCards: StateFlow<List<PolicyGroupNodeCard>> =
        combine(
            _policyGroupNodeCardsBase,
            _searchQuery,
            _hiddenServerGuids,
            _showHiddenServers,
            _favoriteServerGuids,
        ) { cards, query, hidden, showHidden, favorites ->
            val keyword = query.trim()
            val visible = cards.map { card ->
                val rows = filterNodeRows(card.rows, hidden, showHidden)
                    .map { row -> row.copy(isFavorite = row.guid in favorites) }
                    .sortedWith(Comparator { a, b ->
                        comparePolicyNodeCandidates(
                            PolicyNodeCandidate(
                                guid = a.guid,
                                purity = a.probe?.purity,
                                realDelayMillis = a.testDelayMillis,
                                downMbps = a.probe?.downMbps ?: 0.0,
                                favorite = a.isFavorite,
                            ),
                            PolicyNodeCandidate(
                                guid = b.guid,
                                purity = b.probe?.purity,
                                realDelayMillis = b.testDelayMillis,
                                downMbps = b.probe?.downMbps ?: 0.0,
                                favorite = b.isFavorite,
                            ),
                        )
                    })
                card.copy(rows = rows)
            }
            if (keyword.isEmpty()) return@combine visible
            val regex = searchPattern(keyword)
            visible.mapNotNull { card ->
                if (card.remarks.matchesPattern(regex, keyword)) {
                    card
                } else {
                    val matches = card.rows.filter { row -> matchesKeyword(row.profile, keyword, regex) }
                    if (matches.isEmpty()) null else card.copy(rows = matches)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000), emptyList())

    /**
     * Exit address read straight over the system network, used while the tunnel is off: the home
     * page then answers "what am I on right now" with the DIRECT outbound instead of a blank line.
     * Null once the tunnel is up, because the connection test owns the exit figures then.
     */
    private val _directExit = MutableStateFlow<SpeedtestManager.RemoteEndpointInfo?>(null)
    val directExit: StateFlow<SpeedtestManager.RemoteEndpointInfo?> = _directExit.asStateFlow()
    private var directExitJob: Job? = null
    private var directQualityJob: Job? = null

    /**
     * Regions the managed mode keeps as policy groups. Empty means the mode is off: the node page
     * then lists whatever regions the profiles happen to name, and nothing is generated.
     */
    private val _managedRegions = MutableStateFlow(SettingsManager.managedRegions().toEnabledPresets())
    val managedRegions: StateFlow<Set<CountryPreset>> = _managedRegions.asStateFlow()

    // ---------- Keyword filtering ----------
    private var filterJob: Job? = null

    // ---------- Groups & cache ----------
    private val cacheMutex = Mutex()
    private val groupDataCache = mutableMapOf<String, List<ServersCache>>()
    private val groupUiFlows = ConcurrentHashMap<String, MutableStateFlow<ServerGroupUiState>>()
    private val groupServerFlows = ConcurrentHashMap<String, StateFlow<List<ServersCache>>>()
    private val groupLoadMutexes = ConcurrentHashMap<String, Mutex>()
    private val serverOrderPersistenceJobs = mutableMapOf<String, Job>()

    private var setupGroupJob: Job? = null
    private var policyGroupsJob: Job? = null
    private var preloadJob: Job? = null
    private var selectedGroupLoadJob: Job? = null
    private var reloadJob: Job? = null
    private var testResultFlushJob: Job? = null
    private val pendingTestResults = linkedMapOf<String, RealPingResult>()

    /** Last node-set change this view model has already loaded; see [consumeNodesChanged]. */
    private var lastSeenNodesChangeAt = SettingsChangeManager.nodesChangedAt()

    private val testRequests = MainTestRequests()
    private var bulkTestJob: Job? = null
    private var autoDelayTestJob: Job? = null
    private var backgroundSubscriptionUpdatePending = false

    /**
     * The exit measured last for the selected outbound. Stopping and starting the tunnel does not
     * invalidate it: the same node was probed seconds ago, so the card shows these figures again
     * while the fresh probe runs instead of going back to placeholders.
     */
    private var lastExit: ExitSnapshot? = null

    private data class ExitSnapshot(
        val result: ConnectionTestResult,
        val guid: String?,
        val at: Long,
    )

    private val initialPageReady = CompletableDeferred<Unit>()

    internal suspend fun awaitInitialProfilePage() = initialPageReady.await()

    // ---------- Service events ----------
    init {
        registerServiceReceiver()
        collectServiceEvents()
        setupGroupTab()
    }

    private fun collectServiceEvents() {
        viewModelScope.launch {
            mainServiceEventChannel.receiveAsFlow().collect { event ->
                handleServiceEvent(event)
            }
        }
    }

    private fun handleServiceEvent(event: MainServiceEvent) {
        when (event) {
            MainServiceEvent.StateRunning -> updateRunningState(true, clearTestingText = false)
            MainServiceEvent.StateNotRunning -> updateRunningState(false, clearTestingText = false)
            MainServiceEvent.StateStartSuccess -> updateRunningState(true)

            is MainServiceEvent.StateStartFailure -> {
                SwitchLog.error("start failed: ${event.message.orEmpty()}")
                if (!event.message.isNullOrBlank()) {
                    toastError(event.message)
                } else {
                    toastError(R.string.toast_services_failure)
                }
                updateRunningState(false)
                setConnectionRequest(ConnectionRequest.Failed(
                    event.message?.takeIf { it.isNotBlank() } ?: getString(R.string.toast_services_failure)
                ))
            }

            MainServiceEvent.StateStopSuccess -> updateRunningState(false)
            is MainServiceEvent.MeasureDelayResult -> {
                _uiState.update { state ->
                    if (!state.isRunning) return@update state
                    val previous = (state.status as? MainStatus.ConnectionTest)?.result
                    val result = event.result.mergePartialUpdate(previous)
                    state.copy(
                        isTesting = !result.delayComplete,
                        status = MainStatus.ConnectionTest(result),
                    )
                }
                // Read back after the update rather than from inside it: the block may run more than
                // once when another writer wins the CAS, and this is the one value that has to be
                // remembered for a later restart.
                (uiState.value.status as? MainStatus.ConnectionTest)?.result?.let(::rememberExit)
            }

            is MainServiceEvent.MeasureConfigSuccess -> {
                val request = testRequests.bulk?.takeIf { it.id == event.requestId } ?: return
                queueTestResult(event.result, request)
            }

            is MainServiceEvent.MeasureConfigNotify -> {
                if (event.requestId == testRequests.bulk?.id) {
                    _uiState.update {
                        it.copy(
                            status = MainStatus.TestProgress(event.progress),
                            testingGuid = event.guid,
                            testingMbps = event.mbps,
                            testingSamples = event.samples,
                        )
                    }
                }
            }

            is MainServiceEvent.MeasureConfigFinish -> {
                val request = testRequests.bulk?.takeIf { it.id == event.requestId } ?: return
                val scheduledFlush = testResultFlushJob
                testResultFlushJob = viewModelScope.launch {
                    scheduledFlush?.cancelAndJoin()
                    if (testRequests.bulk?.id != request.id) return@launch
                    flushPendingTestResults(request)
                    onTestsFinished(request.id)
                }
            }

            is MainServiceEvent.MeasureDelayCancelled -> {
                //if (testRequests.completeCurrent(event.requestId)) resetTestStatus()
            }

            is MainServiceEvent.MeasureConfigCancelled -> {
                if (testRequests.completeBulk(event.requestId) != null) {
                    cancelPendingTestResults()
                    resetTestStatus()
                }
            }

            is MainServiceEvent.SubscriptionUpdateComplete -> {
                setupGroupTab(forceRefresh = true)
                if (event.remainingBatches <= 0 && backgroundSubscriptionUpdatePending) {
                    backgroundSubscriptionUpdatePending = false
                    setLoading(false)
                }
            }
        }
    }

    private fun queueTestResult(result: RealPingResult, request: MainTestRequests.Bulk) {
        pendingTestResults[result.guid] = result
        if (testResultFlushJob?.isActive == true) return

        testResultFlushJob = viewModelScope.launch {
            while (pendingTestResults.isNotEmpty()) {
                delay(TEST_RESULT_FLUSH_INTERVAL_MS)
                flushPendingTestResults(request)
            }
        }
    }

    private suspend fun flushPendingTestResults(request: MainTestRequests.Bulk) {
        if (pendingTestResults.isEmpty()) return
        if (testRequests.bulk?.id != request.id) return

        val updates = cacheMutex.withLock {
            val drained = pendingTestResults.toMap()
            pendingTestResults.clear()
            drained
        }
        if (updates.isEmpty()) return
        // A probe writes its measurement before it reports, so the row can pick up the speed it
        // just measured instead of waiting for the batch to end: one node measured is one node
        // shown. A plain delay batch has no probe to read, and the lookup then just returns the
        // value the row already had.
        val probes = withContext(ioDispatcher) {
            updates.keys.mapNotNull { guid ->
                MmkvManager.decodeServerProbe(guid)?.let { guid to it }
            }.toMap()
        }
        cacheMutex.withLock {
            groupDataCache[request.groupId]?.let { cached ->
                groupDataCache[request.groupId] = applyTestDelayResults(cached, updates, probes)
            }
        }
        if (testRequests.bulk?.id != request.id) return
        mutableServerGroupState(request.groupId).update { current ->
            current.copy(
                servers = applyTestDelayResults(current.servers, updates, probes),
                rows = applyTestDelayResultsToRows(current.rows, updates, probes),
            )
        }
        // Keep the fastest measured member in the strategy header in sync with the batch.
        _policyGroupNodeCardsBase.update { cards ->
            if (cards.none { it.guid == request.groupId }) return@update cards
            cards.map { card ->
                if (card.guid != request.groupId) {
                    card
                } else {
                    card.copy(rows = applyTestDelayResultsToRows(card.rows, updates, probes))
                }
            }
        }
    }

    internal fun formatStatus(status: MainStatus): String = when (status) {
        MainStatus.Disconnected -> getString(R.string.connection_not_connected)
        MainStatus.Connected -> getString(R.string.connection_connected)
        MainStatus.Testing -> getString(R.string.connection_test_testing)
        is MainStatus.TestProgress -> getString(
            R.string.connection_running_task_left,
            status.progress
        )

        is MainStatus.ConnectionTest -> formatConnectionTestResult(status.result)
    }

    private fun formatConnectionTestResult(result: ConnectionTestResult): String {
        if (!result.delayComplete) return getString(R.string.connection_test_testing)
        val status = if (result.delayMillis >= 0) {
            val delay = getString(R.string.server_test_delay_value, result.delayMillis)
            getString(R.string.connection_test_available, delay)
        } else {
            val detail = result.errorMessage.ifBlank {
                getString(R.string.connection_test_empty_message)
            }
            getString(R.string.connection_test_error, detail)
        }

        if (result.delayMillis < 0 || (result.country == null && result.ipAddress == null)) {
            return status
        }

        val unknown = getString(R.string.value_unknown)
        return "$status\n(${result.country ?: unknown}) ${result.ipAddress ?: unknown}"
    }

    // ---------- Public state accessors ----------
    fun setNodesListView(listView: Boolean) {
        if (_nodesListView.value == listView) return
        SettingsManager.setNodesListView(listView)
        _nodesListView.value = listView
    }

    fun setGroupHidden(groupId: String, hidden: Boolean) {
        SettingsManager.setGroupHidden(groupId, hidden)
        _hiddenGroupIds.value = SettingsManager.hiddenGroupIds()
    }

    fun setNodesCardDensity(value: String) {
        if (_nodesCardDensity.value == value) return
        SettingsManager.setNodesCardDensity(value)
        _nodesCardDensity.value = SettingsManager.nodesCardDensity()
    }

    fun setNodesStickyHeader(enabled: Boolean) {
        if (_nodesStickyHeader.value == enabled) return
        SettingsManager.setNodesStickyHeaderEnabled(enabled)
        _nodesStickyHeader.value = enabled
    }

    fun setNodesDisplayMode(value: String) {
        if (_nodesDisplayMode.value == value) return
        SettingsManager.setNodesDisplayMode(value)
        _nodesDisplayMode.value = SettingsManager.nodesDisplayMode()
    }

    fun setServerHidden(guid: String, hidden: Boolean) {
        SettingsManager.setServerHidden(guid, hidden)
        _hiddenServerGuids.value = SettingsManager.hiddenServerGuids()
    }

    fun toggleFavorite(guid: String) {
        if (guid.isBlank()) return
        val next = _favoriteServerGuids.value.toMutableSet()
        if (!next.add(guid)) next.remove(guid)
        SettingsManager.setServerFavorite(guid, guid in next)
        _favoriteServerGuids.value = next
        if (uiState.value.isRunning) {
            LauncherManager.restartService(getApplication<Application>())
        }
    }

    fun setGroupPinnedMember(groupGuid: String, memberGuid: String?) {
        if (groupGuid.isBlank()) return
        SettingsManager.setPinnedMemberForGroup(groupGuid, memberGuid)
        // A group can feed app-policy routes even when it is not the default proxy, so a running
        // core must rebuild the configuration after any group-specific pin changes.
        if (uiState.value.isRunning) {
            LauncherManager.restartService(getApplication<Application>())
        }
    }

    fun setShowHiddenServers(enabled: Boolean) {
        if (_showHiddenServers.value == enabled) return
        SettingsManager.setShowHiddenServersEnabled(enabled)
        _showHiddenServers.value = enabled
    }

    fun setGroupCollapsed(groupId: String, collapsed: Boolean) {
        SettingsManager.setGroupCollapsed(groupId, collapsed)
        SettingsManager.markCollapsedGroupState()
        _collapsedGroupIds.value = SettingsManager.collapsedGroupIds()
    }

    /** Fold every group currently in the tab; the effect is a single write instead of N toggles. */
    fun collapseAllGroups() {
        SettingsManager.setCollapsedGroupIds(_policyGroupNodeCardsBase.value.map { it.guid }.toSet())
        SettingsManager.markCollapsedGroupState()
        _collapsedGroupIds.value = SettingsManager.collapsedGroupIds()
    }

    /**
     * The page opens with every group folded, the way the reference client shows it, but only the
     * first time: once the user has folded or unfolded anything the stored set wins, so a fold is
     * never undone behind their back on the next launch.
     */
    fun applyDefaultGroupCollapse() {
        if (SettingsManager.hasCollapsedGroupState()) return
        val ids = _policyGroupNodeCardsBase.value.map { it.guid }.toSet()
        if (ids.isEmpty()) return
        SettingsManager.setCollapsedGroupIds(ids)
        SettingsManager.markCollapsedGroupState()
        _collapsedGroupIds.value = ids
    }

    fun expandAllGroups() {
        SettingsManager.setCollapsedGroupIds(emptySet())
        SettingsManager.markCollapsedGroupState()
        _collapsedGroupIds.value = emptySet()
    }

    fun serversForGroup(groupId: String): StateFlow<List<ServersCache>> =
        groupServerFlows.computeIfAbsent(groupId) {
            val groupState = mutableServerGroupState(groupId)
            groupState
                .map { it.servers }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
                    initialValue = groupState.value.servers,
                )
        }

    internal fun serverGroupState(groupId: String): StateFlow<ServerGroupUiState> =
        mutableServerGroupState(groupId).asStateFlow()

    private fun mutableServerGroupState(groupId: String): MutableStateFlow<ServerGroupUiState> =
        groupUiFlows.computeIfAbsent(groupId) { MutableStateFlow(ServerGroupUiState()) }

    private fun currentServers(): List<ServersCache> =
        mutableServerGroupState(uiState.value.selectedGroupId).value.servers

    // ---------- Action handler ----------
    fun onAction(action: MainAction) {
        when (action) {
            MainAction.Initialize -> initialize()
            MainAction.RefreshGroups -> setupGroupTab(forceRefresh = true)
            MainAction.TestAllServers -> testAllRealPing(true)
            MainAction.TestRealAllServers -> testAllRealPing()
            MainAction.ProbeAllServers -> probeAllServers()
            is MainAction.ProbeServer -> probeServer(action.guid)
            is MainAction.TestGuids -> testGuids(action.guids, action.mode)
            MainAction.CancelTesting -> cancelAllPing()
            MainAction.RemoveAllServers -> removeAllServerAsync()
            MainAction.RemoveDuplicateServers -> removeDuplicateServerAsync()
            MainAction.RemoveInvalidServers -> removeInvalidServerAsync()
            MainAction.SortByTestResults -> sortByTestResultsAsync()
            MainAction.UpdateSubscriptions -> updateSubscriptions()
            is MainAction.UpdateGroupSubscription -> updateSubscriptions(action.groupId)
            MainAction.ExportAll -> exportAllAsync()
            is MainAction.SelectGroup -> subscriptionIdChanged(action.groupId)
            is MainAction.SelectServer -> updateSelectedGuid(action.guid)
            is MainAction.RemoveServer -> removeServerAndRefresh(action.guid)
            is MainAction.Search -> filterConfig(action.query)
            is MainAction.ImportBatchConfig -> importBatchConfig(action.configText)
            MainAction.ImportClipboard -> importClipboardAsync()
            is MainAction.ShareClipboard -> {
                AngConfigManager.share2Clipboard(app, action.guid)
            }

            is MainAction.ShareFullContent -> shareFullContentAsync(action.guid)
            is MainAction.LocateHandled -> consumeLocateTarget(action.target)
            is MainAction.MoveServer -> moveServer(action)
            is MainAction.TestPolicyGroup -> testPolicyGroup(action.guid, action.mode)
            is MainAction.ShareQRCode -> {
                val bitmap = share2QRCode(action.guid)
                _uiState.update { it.copy(shareQRCodeBitmap = bitmap) }
            }

            MainAction.DismissQRCodeDialog -> {
                _uiState.update { it.copy(shareQRCodeBitmap = null) }
            }

            MainAction.Exit,
            MainAction.ToggleService,
            is MainAction.SetServiceRunning,
            MainAction.TestCurrentServer,
            MainAction.ImportQRcode,
            MainAction.ImportConfigLocal,
            is MainAction.ImportManually,
            MainAction.RestartService,
            MainAction.LocateSelectedServer,
            MainAction.CreatePolicyGroup,
            is MainAction.EditServer -> {
                // Handled by Activity via its onAction lambda
            }
        }
    }

    // ---------- Initialization ----------
    fun initialize() {
        viewModelScope.launch(preloadDispatcher) {
            try {
                initialPageReady.await()
                delay(32)
                initAssets()
                syncSubscriptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Main background initialization failed", error)
            }
        }
    }

    /**
     * Keeps the managed mode's region groups in step with its switches at launch: an enabled region
     * gets its least-ping group, and a region that is not enabled loses the group an older build
     * seeded for it.
     *
     * Nothing is generated while no region is enabled. The switches are the only reason a region
     * group exists, and seeding every region whenever the store was empty is what used to fill the
     * node page with groups nobody asked for while the managed mode stayed off.
     */
    private fun syncManagedRegionGroups(): Boolean {
        return try {
            val plan = ManagedRegionGroups.sync(
                enabled = _managedRegions.value,
                remarks = { region -> getString(region.labelRes) },
                subscriptionId = "",
                typeIndex = defaultPolicyGroupTypeIndex()
            )
            plan.create.isNotEmpty() || plan.remove.isNotEmpty()
        } catch (error: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to sync the managed region groups", error)
            false
        }
    }

    /** A package the auto-update downloaded and is holding until the user taps "install". */
    data class PendingAutoUpdate(val version: String, val apkFile: File)

    private val _pendingAutoUpdate = MutableStateFlow<PendingAutoUpdate?>(null)
    val pendingAutoUpdate: StateFlow<PendingAutoUpdate?> = _pendingAutoUpdate.asStateFlow()

    /**
     * 自动更新：应用在前台时轮询（见 [AutoUpdateManager]），查到的版本由 [UpdateCenter] 下载并
     * 安装，失败/暂停的语义也都在那里。
     *
     * 和上一版（启动时查一次）的区别就是「会重复问」：一直开着应用的人不该为了一个新版本而重启。
     * 开关关着、或者不是开发版通道时，[AutoUpdateManager.startPolling] 直接返回。
     */
    fun startAutoUpdatePolling() {
        observePendingConfirm()
        AutoUpdateManager.startPolling(app, viewModelScope)
    }

    /** 应用离开前台：停止轮询；回到前台会重新起一条。 */
    fun stopAutoUpdatePolling() {
        AutoUpdateManager.stopPolling()
    }

    private var pendingConfirmJob: Job? = null

    private fun observePendingConfirm() {
        if (pendingConfirmJob?.isActive == true) return
        pendingConfirmJob = viewModelScope.launch {
            UpdateCenter.pendingConfirm.collect { ready ->
                _pendingAutoUpdate.value = ready?.let {
                    PendingAutoUpdate(it.version, it.apkFile)
                }
            }
        }
    }

    /** The user tapped "install" on the auto-update confirm dialog. */
    fun confirmAutoUpdate() {
        if (_pendingAutoUpdate.value == null) return
        _pendingAutoUpdate.value = null
        viewModelScope.launch(ioDispatcher) {
            UpdateCenter.confirmPending(app, viewModelScope)
        }
    }

    /** The user dismissed the auto-update confirm dialog: this build is not installed again by itself. */
    fun dismissAutoUpdate() {
        val pending = _pendingAutoUpdate.value ?: return
        _pendingAutoUpdate.value = null
        UpdateCenter.postpone(UpdateCenter.State.ReadyToInstall(pending.version, pending.apkFile))
    }

    fun refreshUiSettings() {
        _uiState.update {
            it.copy(
                confirmRemove = getConfirmRemove(),
                doubleColumnDisplay = getDoubleColumnDisplay()
            )
        }
    }

    // ---------- Group & server loading ----------
    private suspend fun buildServersCache(guids: List<String>): List<ServersCache> =
        guids.mapNotNull { guid ->
            currentCoroutineContext().ensureActive()
            val profile = decodeServerConfig(guid) ?: return@mapNotNull null
            val affiliation = decodeAffiliationInfo(guid)
            ServersCache(
                guid = guid,
                profile = profile.copy(),
                testDelayMillis = affiliation?.testDelayMillis ?: 0L,
                tcpDelayMillis = affiliation?.tcpDelayMillis ?: 0L,
                probe = affiliation?.probe
            )
        }

    private suspend fun loadGroup(
        groupId: String,
        forceRefresh: Boolean = false
    ): List<ServersCache> {
        val loadMutex = groupLoadMutexes.computeIfAbsent(groupId) { Mutex() }
        return loadMutex.withLock {
            groupDataCache.loadServerGroup(groupId, forceRefresh, cacheMutex) {
                buildServersCache(getServerGuidList(groupId))
            }
        }
    }

    private fun applyKeywordFilter(servers: List<ServersCache>, keyword: String): List<ServersCache> {
        if (keyword.isEmpty()) return servers
        val regex = searchPattern(keyword)
        return servers.filter { cache -> matchesKeyword(cache.profile, keyword, regex) }
    }

    // Compile once per query. A partial regular expression still works as literal search text.
    private fun searchPattern(keyword: String): Regex? = try {
        Regex(keyword, RegexOption.IGNORE_CASE)
    } catch (_: PatternSyntaxException) {
        null
    }

    private fun matchesKeyword(profile: ProfileItem, keyword: String, regex: Regex?): Boolean {
        return profile.remarks.matchesPattern(regex, keyword) ||
                profile.description.orEmpty().matchesPattern(regex, keyword) ||
                profile.server.orEmpty().matchesPattern(regex, keyword) ||
                profile.configType.name.matchesPattern(regex, keyword)
    }

    private fun updateGroupUi(groupId: String, servers: List<ServersCache>) {
        val keyword = uiState.value.searchQuery.trim()
        val filteredServers = applyKeywordFilter(servers, keyword)
        mutableServerGroupState(groupId).value = ServerGroupUiState(
            servers = filteredServers,
            rows = buildServerRows(groupId, filteredServers),
            isFiltered = keyword.isNotEmpty()
        )
    }

    private fun buildServerRows(groupId: String, servers: List<ServersCache>): List<ServerRowUiModel> {
        val subscriptionRemarks = if (groupId.isEmpty()) {
            servers.asSequence()
                .map { it.profile.subscriptionId }
                .filter { it.isNotEmpty() }
                .distinct()
                .associateWith { subscriptionId ->
                    decodeSubscription(subscriptionId)?.remarks.orEmpty()
                }
        } else {
            emptyMap()
        }
        val favorites = _favoriteServerGuids.value
        return servers.map { server ->
            buildServerRowUiModel(
                server = server,
                subscriptionRemarks = subscriptionRemarks[server.profile.subscriptionId].orEmpty()
            ).copy(isFavorite = server.guid in favorites)
        }
    }

    private fun resolveSelectedGroup(groups: List<GroupMapItem>): String {
        val current = uiState.value.selectedGroupId
        val resolved = when {
            groups.isEmpty() -> ""
            groups.any { it.id == current } -> current
            else -> groups.first().id
        }
        if (resolved != current) {
            setSelectedSubscriptionId(resolved)
        }
        return resolved
    }

    private fun radialPreloadOrder(groups: List<GroupMapItem>, selectedIndex: Int): List<String> {
        if (groups.isEmpty()) return emptyList()
        val result = ArrayList<String>((groups.size - 1).coerceAtLeast(0))
        for (distance in 1 until groups.size) {
            val right = selectedIndex + distance
            val left = selectedIndex - distance
            if (right in groups.indices) result += groups[right].id
            if (left in groups.indices) result += groups[left].id
        }
        return result
    }

    fun setupGroupTab(forceRefresh: Boolean = false): Job {
        setupGroupJob?.cancel()
        preloadJob?.cancel()
        selectedGroupLoadJob?.cancel()

        return viewModelScope.launch(ioDispatcher) {
            try {
                if (forceRefresh) {
                    cacheMutex.withLock { groupDataCache.clear() }
                }
                // Every enabled subscription needs a strategy group of its own, so the home page's
                // picker and the policy-group cards can switch to an airport as a whole. Runs before
                // the groups are read, so a group created here is drawn by this same pass.
                val groupsChanged = SubscriptionPolicyGroups.sync()
                val regionsChanged = syncManagedRegionGroups()
                if (groupsChanged || regionsChanged) {
                    cacheMutex.withLock { groupDataCache.clear() }
                }
                val groups = getSubscriptions().map {
                    GroupMapItem(
                        id = it.guid,
                        remarks = it.subscription.remarks,
                    )
                }
                val selectedGroup = resolveSelectedGroup(groups)
                val validIds = groups.mapTo(HashSet()) { it.id }
                groupUiFlows.keys.removeAll { it !in validIds }
                groupServerFlows.keys.removeAll { it !in validIds }
                groupLoadMutexes.keys.removeAll { it !in validIds }

                _uiState.update {
                    it.copy(
                        groups = groups,
                        selectedGroupId = selectedGroup,
                        selectedGuid = getSelectServer(),
                    )
                }
                groups.forEach { mutableServerGroupState(it.id) }

                // Built before the early return below: a policy group is a card of its own, so the
                // strategies have to be listed even when no subscription card exists at all.
                refreshPolicyGroups()

                if (groups.isEmpty()) {
                    cacheMutex.withLock { groupDataCache.clear() }
                    return@launch
                }

                val selectedServers = loadGroup(selectedGroup, forceRefresh)
                updateGroupUi(selectedGroup, selectedServers)

                if (!initialPageReady.isCompleted) {
                    initialPageReady.complete(Unit)
                }

                val selectedIndex =
                    groups.indexOfFirst { it.id == selectedGroup }.coerceAtLeast(0)
                val preloadOrder = radialPreloadOrder(groups, selectedIndex)
                preloadJob = viewModelScope.launch(preloadDispatcher) {
                    preloadOrder.forEach { groupId ->
                        ensureActive()
                        delay(32)
                        val servers = loadGroup(groupId, forceRefresh)
                        updateGroupUi(groupId, servers)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to set up group tabs", error)
            } finally {
                if (!initialPageReady.isCompleted) {
                    initialPageReady.complete(Unit)
                }
            }
        }.also { setupGroupJob = it }
    }

    // ---------- Policy groups ----------
    private fun refreshPolicyGroups() {
        policyGroupsJob?.cancel()
        policyGroupsJob = viewModelScope.launch(ioDispatcher) {
            try {
                // Decode every profile once per refresh. The previous path re-read MMKV JSON for each
                // probe condition and each card row, which made a node-tab switch scale with the
                // number of groups multiplied by their members.
                val profiles = decodeAllProfiles()
                val nodes = profiles.filter { (_, profile) -> PolicyGroupMembers.isEligibleNode(profile) }
                val regions = CountryPreset.entries.filter { it in _managedRegions.value }.associateBy { it.filter }
                val regionOrder = regions.keys.withIndex().associate { it.value to it.index }
                val groups = profiles.filter { (_, profile) -> profile.configType == EConfigType.POLICYGROUP }
                    .sortedBy { (_, group) -> regionOrder[group.policyGroupFilter] ?: Int.MAX_VALUE }
                // Measurements are only needed when there is at least one policy group; each eligible
                // node is read once instead of once per group and again for its rendered row.
                val affiliations: Map<String, ServerAffiliationInfo?> = if (groups.isEmpty()) {
                    emptyMap()
                } else {
                    nodes.associate { (guid, _) -> guid to decodeAffiliationInfo(guid) }
                }
                val cards = groups.map { (guid, group) ->
                    ensureActive()
                    val candidates = PolicyGroupMembers.candidates(group, nodes)
                    val members = PolicyGroupMembers.resolveCandidates(group, candidates, affiliations)
                    val rows = members.map { (memberGuid, member) ->
                        val affiliation = affiliations[memberGuid]
                        buildServerRowUiModel(
                            server = ServersCache(
                                guid = memberGuid,
                                profile = member,
                                testDelayMillis = affiliation?.testDelayMillis ?: 0L,
                                tcpDelayMillis = affiliation?.tcpDelayMillis ?: 0L,
                                probe = affiliation?.probe,
                            ),
                            subscriptionRemarks = "",
                        )
                    }
                    val region = regions[group.policyGroupFilter]
                    PolicyGroupNodeCard(
                        entry = DashboardGroupEntry(
                            id = guid,
                            name = group.remarks,
                            countryCode = region?.isoCode,
                            nodeCount = rows.size,
                            memberGuids = rows.map { it.guid },
                            delayMillis = rows.asSequence().map { it.testDelayMillis }.filter { it > 0L }.minOrNull() ?: 0L,
                            downMbps = rows.maxOfOrNull { it.probe?.downMbps ?: 0.0 } ?: 0.0,
                            canTest = candidates.isNotEmpty(),
                        ),
                        rows = rows,
                    )
                }
                ensureActive()
                _policyGroupNodeCardsBase.value = cards
                // Auto-created groups can exist on a fresh install before any node is imported.
                val hasProfiles = profiles.any { it.second.configType != EConfigType.POLICYGROUP }
                _uiState.update { it.copy(hasProfiles = hasProfiles) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to refresh policy groups", error)
            }
        }
    }

    private fun decodeAllProfiles(): List<Pair<String, ProfileItem>> =
        MmkvManager.decodeAllServerList().mapNotNull { guid ->
            MmkvManager.decodeServerConfig(guid)?.let { guid to it }
        }

    /**
     * Resolves the exit address for the home page while the tunnel is off. One request per call,
     * no timer: the page asks when it becomes visible and when the badge is tapped.
     */
    fun refreshDirectExit() {
        _uiState.update { it.copy(directLookupFailed = false) }
        if (uiState.value.isRunning) {
            directExitJob?.cancel()
            directQualityJob?.cancel()
            directQualityJob = null
            _directExit.value = null
            return
        }
        directExitJob?.cancel()
        directQualityJob?.cancel()
        directQualityJob = null
        directExitJob = viewModelScope.launch(ioDispatcher) {
            val info = try {
                SpeedtestManager.getRemoteIpGeo(direct = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to read the direct exit address", error)
                null
            }
            ensureActive()
            if (uiState.value.isRunning) return@launch
            _directExit.value = info
            _uiState.update { it.copy(directLookupFailed = info?.ipAddress.isNullOrBlank()) }
            val ip = info?.ipAddress ?: return@launch
            directQualityJob = launch(ioDispatcher) {
                try {
                    val refined = try {
                        SpeedtestManager.getRemoteIpQuality(ip, 0)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        LogUtil.e(AppConfig.TAG, "Failed to refine the direct exit address", error)
                        null
                    }
                    val current = _directExit.value
                    if (!uiState.value.isRunning && current?.ipAddress == ip) {
                        _directExit.value = current.withQualityRefinement(refined)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                }
            }
        }
    }

    /** Reads fresh measurements only while the home picker is open. */
    suspend fun groupMembers(groupGuid: String): List<DashboardGroupMember> = withContext(ioDispatcher) {
        val group = _policyGroupNodeCardsBase.value.firstOrNull { it.guid == groupGuid }
            ?: return@withContext emptyList()
        val favorites = _favoriteServerGuids.value
        group.rows.map { row ->
            val affiliation = decodeAffiliationInfo(row.guid)
            DashboardGroupMember(
                guid = row.guid,
                name = row.remarks,
                delayMillis = affiliation?.testDelayMillis ?: 0L,
                downMbps = affiliation?.probe?.downMbps ?: 0.0,
                purity = affiliation?.probe?.purity,
                favorite = row.guid in favorites,
            )
        }.sortedForPolicyGroup()
    }

    /**
     * Re-reads the region switches after another screen changed them.
     *
     * The managed settings page writes [SettingsManager] directly, so the copy this page keeps for
     * its region chips has to be refreshed on the way back, or the chips keep showing the old state.
     */
    fun reloadManagedRegions() {
        _managedRegions.value = SettingsManager.managedRegions().toEnabledPresets()
    }

    /**
     * Turns one region of the managed mode on or off and reconciles what the store holds: an enabled
     * region gets its least-ping policy group, a disabled one loses it.
     *
     * Runs off the main thread because it writes profiles, then rebuilds the groups so the node page
     * shows the result. A deleted group can be the current outbound, so the selection moves first.
     */
    fun setRegionManaged(preset: CountryPreset, enabled: Boolean) {
        val next = SettingsManager.managedRegions().toMutableSet().apply {
            if (enabled) add(preset.name) else remove(preset.name)
        }
        SettingsManager.setManagedRegions(next)
        _managedRegions.value = next.toEnabledPresets()
        viewModelScope.launch {
            val plan = try {
                withContext(ioDispatcher) {
                    ManagedRegionGroups.sync(
                        enabled = _managedRegions.value,
                        remarks = { region -> getString(region.labelRes) },
                        subscriptionId = "",
                        typeIndex = defaultPolicyGroupTypeIndex()
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to sync the managed regions", error)
                toastError(R.string.toast_failure)
                return@launch
            }
            if (plan.remove.isNotEmpty() && getSelectServer() in plan.remove) {
                ensureSelectionForConnect()
            }
            setupGroupTab(forceRefresh = true)
            refreshPolicyGroups()
        }
    }

    /** The stored region names as presets; an unknown name is dropped rather than trusted. */
    private fun Set<String>.toEnabledPresets(): Set<CountryPreset> =
        mapNotNullTo(HashSet()) { name -> CountryPreset.entries.firstOrNull { it.name == name } }


    /** 新建策略组的默认负载策略：读设置页的偏好，越界或未设置则退回 leastPing。 */
    private fun defaultPolicyGroupTypeIndex(): Int =
        MmkvManager.decodeSettingsString(AppConfig.PREF_POLICY_GROUP_DEFAULT_TYPE)
            ?.toIntOrNull()
            ?.takeIf { it in BalancerStrategyType.entries.indices }
            ?: BalancerStrategyType.LEAST_PING.policyGroupTypeIndex

    /**
     * 保证按下开关时一定有一个可用的当前出口。
     *
     * 策略组本身就是「自动选节点」的入口，优先把它作为当前出口；一个策略组都不可用时才退回
     * 第一个可用节点。返回 null 表示确实没有可连的东西。已选中且配置可解析时不做任何改动。
     */
    fun ensureSelectionForConnect(): String? {
        val current = getSelectServer()
        if (!current.isNullOrBlank() && MmkvManager.decodeServerConfig(current) != null) {
            return current
        }
        val guid = pickDefaultSelection() ?: return null
        updateSelectedGuid(guid)
        return guid
    }

    private fun pickDefaultSelection(): String? =
        pickDefaultSelectionGuid(
            MmkvManager.decodeAllServerList().mapNotNull { guid ->
                MmkvManager.decodeServerConfig(guid)?.let { guid to it }
            }
        )

    // ---------- Business actions (coroutine-based) ----------
    private fun importClipboardAsync() {
        try {
            val text = Utils.getClipboard(app)
            importBatchConfig(text)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to import config from clipboard", e)
            toastError(R.string.toast_failure)
        }
    }

    private fun shareFullContentAsync(guid: String) {
        launchLoading {
            val result = withContext(ioDispatcher) {
                AngConfigManager.shareFullContent2Clipboard(app, guid)
            }
            if (result == 0) toastSuccess(R.string.toast_success)
            else toastError(R.string.toast_failure)
        }
    }

    private fun importBatchConfig(configText: String) {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val (count, countSub) = importBatchConfigFromText(
                        configText, uiState.value.selectedGroupId, true
                    )
                    when {
                        count > 0 -> {
                            toast(getString(R.string.title_import_config_count, count))
                            setupGroupTab(forceRefresh = true)
                        }

                        countSub > 0 -> {
                            toastSuccess(R.string.import_subscription_success)
                            setupGroupTab(forceRefresh = true)
                        }
                        else -> toastError(R.string.toast_failure)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Failed to import batch config", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }



    private fun updateSubscriptions(subId: String = uiState.value.selectedGroupId) {
        if (isLoading.value) return
        val backgroundUpdate = SubscriptionUpdateViewModel(app).updateSubscriptions(
            subId = subId,
            onLoadingStateChanged = { loading ->
                if (loading || !backgroundSubscriptionUpdatePending) setLoading(loading)
            },
            onUpdated = { setupGroupTab(forceRefresh = true) }
        )
        if (backgroundUpdate) backgroundSubscriptionUpdatePending = true
    }

    /**
     * Loads a just-saved subscription right away.
     *
     * Saving a profile only writes its name and URL; the nodes are stored by the update. Doing it
     * here — instead of leaving it to the periodic worker — is what makes an import show its nodes
     * on the way back. The direct path is used on purpose: it does not depend on the auto-update
     * switch and it does not start a background test the user never asked for.
     */
    fun updateSubscriptionNow(subId: String) {
        if (subId.isBlank()) return
        SubscriptionUpdateViewModel(app).updateSubscriptionsOnly(
            subId = subId,
            onLoadingStateChanged = { loading -> setLoading(loading) },
            onUpdated = { setupGroupTab(forceRefresh = true) }
        )
    }

    /**
     * True when a node-set change happened since the last call, including one written by another
     * process. The caller reloads its lists in that case.
     */
    fun consumeNodesChanged(): Boolean {
        val at = SettingsChangeManager.nodesChangedAt()
        if (at <= lastSeenNodesChangeAt) return false
        lastSeenNodesChangeAt = at
        return true
    }

    private fun exportAllAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val groupId = uiState.value.selectedGroupId
                    val list = if (groupId.isEmpty() && uiState.value.searchQuery.isEmpty()) {
                        getServerGuidList("")
                    } else {
                        currentServers().map { it.guid }
                    }
                    val ret = shareNonCustomConfigsToClipboard(list)
                    if (ret > 0) {
                        toast(getString(R.string.title_export_config_count, ret))
                    } else {
                        toastError(R.string.toast_failure)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Export failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeAllServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val count =
                        if (uiState.value.selectedGroupId.isEmpty() && uiState.value.searchQuery.isEmpty()) {
                            removeAllServer()
                        } else {
                            val guids = currentServers().map { it.guid }
                            guids.forEach { removeServer(it) }
                            guids.size
                        }
                    viewModelScope.launch(ioDispatcher) {
                        cacheMutex.withLock { groupDataCache.clear() }
                    }
                    setupGroupTab(forceRefresh = true)
                    toast(getString(R.string.title_del_config_count, count))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete all failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeDuplicateServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val seen = HashSet<ProfileItem>()
                    val duplicates = ArrayList<String>()
                    currentServers().forEach { server ->
                        val profile = server.profile
                        if (!profile.configType.isComplexType()) {
                            val identity = profile.duplicateIdentity()
                            if (!seen.add(identity)) duplicates += server.guid
                        }
                    }
                    duplicates.forEach { removeServer(it) }
                    setupGroupTab(forceRefresh = true)
                    toast(getString(R.string.title_del_duplicate_config_count, duplicates.size))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete duplicate failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeInvalidServerAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    val count = removeInvalidServerInternal()
                    viewModelScope.launch(ioDispatcher) {
                        cacheMutex.withLock { groupDataCache.clear() }
                        setupGroupTab(forceRefresh = true)
                    }
                    toast(getString(R.string.title_del_config_count, count))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Delete invalid failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun removeInvalidServerInternal(): Int {
        val visibleServersOnly =
            uiState.value.selectedGroupId.isNotEmpty() || uiState.value.searchQuery.isNotBlank()
        return if (visibleServersOnly) {
            currentServers().sumOf { server ->
                removeInvalidServer(server.guid)
            }
        } else {
            removeInvalidServersInGroup("")
        }
    }

    private fun sortByTestResultsAsync() {
        launchLoading {
            withContext(ioDispatcher) {
                try {
                    sortByTestResultsInternal()
                    cacheMutex.withLock { groupDataCache.clear() }
                    setupGroupTab(forceRefresh = true).join()
                    val selectedGroup = uiState.value.selectedGroupId
                    val firstServer = loadGroup(selectedGroup).firstOrNull()?.guid
                    if (firstServer != null) {
                        val target = LocateTarget(selectedGroup, firstServer)
                        _uiState.update { it.copy(locateTarget = target) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Sort by test results failed", e)
                    toastError(R.string.toast_failure)
                }
            }
        }
    }

    private fun sortByTestResultsInternal() {
        val subs = if (uiState.value.selectedGroupId.isEmpty()) {
            getSubsList()
        } else {
            listOf(uiState.value.selectedGroupId)
        }
        subs.forEach { sortByTestResultsForSub(it) }
    }

    fun subscriptionIdChanged(id: String) {
        if (_uiState.value.groups.none { it.id == id }) return
        mutableServerGroupState(id)
        if (uiState.value.selectedGroupId != id) {
            setSelectedSubscriptionId(id)
            _uiState.update { it.copy(selectedGroupId = id) }
        }
        selectedGroupLoadJob?.cancel()
        selectedGroupLoadJob = viewModelScope.launch(ioDispatcher) {
            try {
                updateGroupUi(id, loadGroup(id))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to load selected group: $id", error)
            }
        }
    }

    /**
     * Opens the group tab that now holds [guid] and reloads it.
     *
     * A profile is visible only inside its own group tab, and the tab the user was looking at when
     * the editor opened is not necessarily the one the saved profile belongs to. Without this the
     * save appears to do nothing: the list on screen simply does not contain the new row.
     */
    fun revealSavedProfileGroup(guid: String) {
        val profile = MmkvManager.decodeServerConfig(guid) ?: return
        // A policy group is not a row of a subscription card any more: it is a card of its own, so
        // the jump targets that card instead of a list that no longer contains the group.
        if (profile.configType == EConfigType.POLICYGROUP) {
            refreshPolicyGroups()
            _uiState.update { it.copy(locateTarget = LocateTarget(guid, guid)) }
            return
        }
        val groupId = profile.subscriptionId.ifEmpty { AppConfig.DEFAULT_SUBSCRIPTION_ID }
        val target = uiState.value.groups.firstOrNull { it.id == groupId }?.id ?: return
        subscriptionIdChanged(target)
        // The cache may predate the save, so the switch alone would show the old list.
        selectedGroupLoadJob?.cancel()
        selectedGroupLoadJob = viewModelScope.launch(ioDispatcher) {
            try {
                updateGroupUi(target, loadGroup(target, forceRefresh = true))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to reveal the saved profile group: $target", error)
            }
        }
    }

    fun reloadAllGroups(groupIds: List<String>) {        reloadJob?.cancel()
        reloadJob = viewModelScope.launch(preloadDispatcher) {
            val selected = uiState.value.selectedGroupId
            val order = buildList {
                if (selected in groupIds) add(selected)
                addAll(groupIds.filter { it != selected })
            }
            order.forEachIndexed { index, groupId ->
                ensureActive()
                if (index > 0) delay(32)
                updateGroupUi(groupId, loadGroup(groupId, forceRefresh = true))
            }
        }
    }

    fun filterConfig(keyword: String) {
        if (keyword == uiState.value.searchQuery) return
        savedStateHandle[SEARCH_QUERY_KEY] = keyword
        _uiState.update { it.copy(searchQuery = keyword) }
        // The policy-group cards filter their own rows off this flow, so the keyword is tracked here
        // instead of being re-read from the UI state when the cards are rebuilt.
        _searchQuery.value = keyword
        filterJob?.cancel()
        filterJob = viewModelScope.launch(defaultDispatcher) {
            delay(300)
            val snapshot = cacheMutex.withLock { groupDataCache.toMap() }
            ensureActive()
            snapshot.forEach { (groupId, servers) ->
                ensureActive()
                updateGroupUi(groupId, servers)
            }
        }
    }

    fun updateSelectedGuid(guid: String) {
        setSelectServer(guid)
        _uiState.update { it.copy(selectedGuid = guid) }
        // The previous exit's latency/IP no longer applies once the selection changes. Drop it now
        // so the status card and topology exit clear immediately instead of showing the old node's
        // figures until the post-restart probe lands.
        testRequests.invalidateCurrent()
        resetTestStatus()
        // Session trace: which exit the user just picked, and whether it is a plain node or a
        // balancing policy group. The remarks plus the type is enough to correlate the later switch.
        decodeServerConfig(guid)?.let { profile ->
            val kind = if (profile.configType.isComplexType()) "policy-group" else "node"
            SwitchLog.node("$kind · ${profile.remarks.ifBlank { guid }}")
        }
    }

    fun refreshSelectedGuid() {
        _uiState.update { it.copy(selectedGuid = getSelectServer()) }
    }

    fun removeServerAndRefresh(guid: String) {
        if (guid == uiState.value.selectedGuid) {
            toast(R.string.toast_action_not_allowed)
            return
        }
        viewModelScope.launch(ioDispatcher) {
            removeServer(guid)
            cacheMutex.withLock { groupDataCache.clear() }
            setupGroupTab(forceRefresh = true).join()
        }
    }

    /**
     * Deletes one policy group from the node page.
     *
     * Two things have to hold: the selection must never keep pointing at a removed profile, and a
     * group that was generated from a subscription has to stay deleted — otherwise the sync that
     * runs right after the deletion would put it back and the button would look broken.
     */
    fun removePolicyGroup(guid: String) {
        viewModelScope.launch(ioDispatcher) {
            val profile = decodeServerConfig(guid) ?: return@launch
            if (profile.configType != EConfigType.POLICYGROUP) return@launch

            // A group generated from a subscription has to stay deleted. The marker alone is not
            // enough: opening the group in the editor and saving it rewrites the profile, so the
            // marker is gone by the time the user deletes it — and the sync would then put the same
            // group straight back, which reads as "delete does nothing". Scope plus an empty filter
            // is the shape of a generated group whoever last saved it.
            val generatedScope = profile.policyGroupSubscriptionId?.takeIf { it.isNotBlank() }
            if (profile.description == SubscriptionPolicyGroups.MARKER ||
                (generatedScope != null && profile.policyGroupFilter.isNullOrBlank())
            ) {
                SubscriptionPolicyGroups.markGroupRemovedByUser(generatedScope.orEmpty())
            }
            if (getSelectServer() == guid) {
                setSelectServer(fallbackSelectedGuid(excluded = guid))
            }
            removeServer(guid)
            SettingsChangeManager.makeSetupGroupTab()
            SettingsChangeManager.markNodesChanged()
            cacheMutex.withLock { groupDataCache.clear() }
            setupGroupTab(forceRefresh = true).join()
            refreshSelectedGuid()
        }
    }

    /** The node the exit falls back to when the current one is deleted: the first plain profile. */
    private fun fallbackSelectedGuid(excluded: String): String =
        getServerGuidList(AppConfig.DEFAULT_SUBSCRIPTION_ID).firstOrNull { candidate ->
            candidate != excluded &&
                decodeServerConfig(candidate)?.let { !it.configType.isComplexType() } == true
        }.orEmpty()

    private fun moveServer(action: MainAction.MoveServer) {
        val groupId = action.groupId
        val groupFlow = groupUiFlows[groupId] ?: return
        val current = groupFlow.value
        if (!current.canReorder(groupId, uiState.value.searchQuery)) return
        groupFlow.value = current.moveServer(action.fromGuid, action.toGuid) ?: return
        // Keep immediate D-pad feedback, but apply queued moves by GUID to the stored index.
        val previousPersistenceJob = serverOrderPersistenceJobs[groupId]
        serverOrderPersistenceJobs[groupId] = viewModelScope.launch {
            previousPersistenceJob?.join()
            val saved = withContext(ioDispatcher) {
                try {
                    val order = moveServerInGroup(groupId, action.fromGuid, action.toGuid)
                    cacheMutex.withLock {
                        // The All tab also uses the stored order from this subscription.
                        groupDataCache.remove("")
                        val cached = groupDataCache.remove(groupId)?.associateBy { it.guid }
                        if (order != null && cached != null && order.size == cached.size && order.all(cached::containsKey)) {
                            groupDataCache[groupId] = order.map(cached::getValue)
                        }
                    }
                    order != null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    LogUtil.e(AppConfig.TAG, "Failed to save profile order for group: $groupId", error)
                    false
                }
            }
            if (serverOrderPersistenceJobs[groupId] == coroutineContext[Job]) {
                serverOrderPersistenceJobs.remove(groupId)
                if (!saved) setupGroupTab(forceRefresh = true)
            }
        }
    }

    // ---------- Testing ----------
    fun cancelAllPing() {
        bulkTestJob?.cancel()
        bulkTestJob = null
        testRequests.cancelBulk()
        testRequests.invalidateCurrent()
        cancelPendingTestResults()
        resetTestStatus()
        cancelAllPingService()
    }

    private fun resetTestStatus() {
        val restored = if (uiState.value.isRunning) restoreLastExit() else null
        _uiState.update {
            it.copy(
                isTesting = testRequests.isTesting,
                status = if (testRequests.isTesting) MainStatus.Testing
                else if (it.isRunning) restored ?: MainStatus.Connected
                else MainStatus.Disconnected,
                testingGuid = null,
                testingMbps = 0.0,
                testingSamples = emptyList(),
            )
        }
    }

    fun testAllRealPing(onlyTcp: Boolean = false) {
        cancelAllPing()
        val groupId = uiState.value.selectedGroupId
        val servers = currentServers()
        if (servers.isEmpty()) {
            return
        }
        // A strategy group, proxy chain, or custom outbound has no endpoint to measure. Testing it
        // would mark it with a failed delay, and the "delete invalid nodes" step after a test would
        // then remove the strategy itself. Only real nodes are measured.
        val serverGuids = servers
            .filter { server -> !server.profile.configType.isComplexType() }
            .map { it.guid }
        if (serverGuids.isEmpty()) {
            return
        }
        mutableServerGroupState(groupId).update { current ->
            current.copy(
                servers = current.servers.map { server ->
                    if (server.testDelayMillis == 0L) server
                    else server.copy(testDelayMillis = 0L)
                },
                rows = current.rows.map { row ->
                    if (row.testDelayMillis == 0L) row
                    else row.copy(testDelayMillis = 0L)
                }
            )
        }
        val request = testRequests.beginBulk(groupId)
        val message = TestServiceMessage(
            key = AppConfig.MSG_MEASURE_CONFIG_START,
            subscriptionId = groupId,
            serverGuids = if (uiState.value.searchQuery.isNotEmpty()) serverGuids else emptyList(),
            onlyTcp = onlyTcp
        )
        _uiState.update {
            it.copy(
                isTesting = true,
                status = MainStatus.Testing
            )
        }
        bulkTestJob = viewModelScope.launch {
            withContext(ioDispatcher) {
                clearAllTestDelayResults(serverGuids)
                val resetGuids = serverGuids.toHashSet()
                cacheMutex.withLock {
                    groupDataCache[groupId]?.let { cached ->
                        groupDataCache[groupId] = cached.map { server ->
                            if (server.guid !in resetGuids || server.testDelayMillis == 0L) server
                            else server.copy(testDelayMillis = 0L)
                        }
                    }
                }
            }
            sendMsg2TestService(message, request.id)
        }
    }

    fun testPolicyGroup(groupGuid: String, mode: TestMode) = testPolicyGroups(groupGuid, mode)

    fun testAllPolicyGroups(mode: TestMode) = testPolicyGroups(null, mode)

    /** Tests all eligible candidates, including nodes excluded by earlier measurements. */
    private fun testPolicyGroups(groupGuid: String?, mode: TestMode) {
        cancelAllPing()
        bulkTestJob = viewModelScope.launch {
            val guids = withContext(ioDispatcher) {
                val profiles = decodeAllProfiles()
                val nodes = profiles.filter { (_, profile) -> PolicyGroupMembers.isEligibleNode(profile) }
                buildSet {
                    for ((guid, group) in profiles) {
                        ensureActive()
                        if (group.configType != EConfigType.POLICYGROUP || (groupGuid != null && groupGuid != guid)) continue
                        PolicyGroupMembers.candidates(group, nodes).forEach { (nodeGuid, _) -> add(nodeGuid) }
                    }
                }.toList()
            }
            if (guids.isEmpty()) {
                toastError(R.string.toast_failure)
                return@launch
            }
            startExplicitTest(guids, mode, groupGuid ?: uiState.value.selectedGroupId)
        }
    }

    /**
     * Probes every node of the current group once.
     *
     * The probe answers what a policy group filters on — exit country, residential vs datacenter,
     * and the line's actual downstream — which no remark and no delay test can supply. It is an
     * explicit, cancellable, foreground batch because each node costs a real connection and a
     * bounded download; nothing here runs in the background afterwards.
     *
     * Old delays stay visible while the batch runs: a probe replaces them one node at a time, so
     * clearing them first would only blank the list for minutes.
     */
    /**
     * Probes a single node, so one slow or suspicious entry can be re-measured without paying for
     * the whole group.
     *
     * The batch id stays the selected group's (the list to refresh), while the message carries no
     * subscription id: a one-node probe must never trigger the post-batch cleanup that deletes
     * "invalid" nodes or re-sorts a subscription on the strength of a single measurement.
     */
    fun probeServer(guid: String) {
        if (guid.isBlank()) return
        cancelAllPing()
        val groupId = uiState.value.selectedGroupId
        val request = testRequests.beginBulk(groupId)
        val message = TestServiceMessage(
            key = AppConfig.MSG_MEASURE_CONFIG_START,
            subscriptionId = "",
            serverGuids = listOf(guid),
            probe = true,
        )
        _uiState.update {
            it.copy(
                isTesting = true,
                status = MainStatus.Testing
            )
        }
        viewModelScope.launch(ioDispatcher) {
            sendMsg2TestService(message, request.id)
        }
    }

    /**
     * Runs one measurement over an explicit node set.
     *
     * A region card and a strategy's member list are not subscription buckets, so the batch cannot
     * take its nodes from the selected group: the rows are named directly, and the batch reports
     * back under the selected group's key so the list still refreshes when it ends.
     */
    fun testGuids(guids: List<String>, mode: TestMode) {
        if (guids.isEmpty()) return
        cancelAllPing()
        startExplicitTest(guids, mode, uiState.value.selectedGroupId)
    }

    private fun startExplicitTest(guids: List<String>, mode: TestMode, groupId: String) {
        val request = testRequests.beginBulk(groupId)
        val message = TestServiceMessage(
            key = AppConfig.MSG_MEASURE_CONFIG_START,
            subscriptionId = "",
            serverGuids = guids,
            onlyTcp = mode == TestMode.TCP,
            probe = mode == TestMode.PROBE,
        )
        _uiState.update {
            it.copy(
                isTesting = true,
                status = MainStatus.Testing
            )
        }
        sendMsg2TestService(message, request.id)
    }

    fun probeAllServers() {
        cancelAllPing()
        val groupId = uiState.value.selectedGroupId
        val servers = currentServers()
        if (servers.isEmpty()) return
        val request = testRequests.beginBulk(groupId)
        val message = TestServiceMessage(
            key = AppConfig.MSG_MEASURE_CONFIG_START,
            subscriptionId = groupId,
            serverGuids = servers.map { it.guid },
            probe = true,
        )
        _uiState.update {
            it.copy(
                isTesting = true,
                status = MainStatus.Testing
            )
        }
        viewModelScope.launch(ioDispatcher) {
            sendMsg2TestService(message, request.id)
        }
    }

    private fun cancelPendingTestResults() {        testResultFlushJob?.cancel()
        testResultFlushJob = null
        pendingTestResults.clear()
    }

    fun testCurrentServerRealPing() {
        if (!uiState.value.isRunning) return
        // A re-probe keeps whatever the card already shows: the delay label turns into a probe mark,
        // but the address and country stay, because they describe the same running outbound.
        val restored = restoreLastExit()
        _uiState.update {
            it.copy(
                isTesting = true,
                status = (it.status as? MainStatus.ConnectionTest)
                    ?: restored
                    ?: MainStatus.Testing,
            )
        }
        testCurrentServerRealPingService("")
    }

    private fun onTestsFinished(requestId: String) {
        if (testRequests.completeBulk(requestId) == null) return
        resetTestStatus()
        refreshPolicyGroups()
        viewModelScope.launch(ioDispatcher) {
            cacheMutex.withLock { groupDataCache.clear() }
            reloadAllGroups(_uiState.value.groups.map { it.id })
        }
    }

    fun triggerLocateSelectedServer() {
        viewModelScope.launch(ioDispatcher) {
            val selected = getSelectServer() ?: return@launch
            val profile = decodeServerConfig(selected) ?: return@launch
            if (profile.configType == EConfigType.POLICYGROUP) {
                _uiState.update { it.copy(locateTarget = LocateTarget(selected, selected)) }
                return@launch
            }
            val groupId = locateProfileGroupId(profile.subscriptionId, uiState.value.groups) ?: return@launch
            updateGroupUi(groupId, loadGroup(groupId))
            if (_uiState.value.selectedGroupId != groupId) {
                setSelectedSubscriptionId(groupId)
            }
            val target = LocateTarget(groupId, selected)
            _uiState.update {
                it.copy(selectedGroupId = groupId, locateTarget = target)
            }
        }
    }

    private fun consumeLocateTarget(target: LocateTarget) {
        _uiState.update { state ->
            if (state.locateTarget == target) state.copy(locateTarget = null) else state
        }
    }

    // ---------- Running state ----------
    private var requestTimeout: Job? = null

    fun setConnectionRequest(request: ConnectionRequest?) {
        requestTimeout?.cancel()
        _uiState.update { it.copy(connectionRequest = request) }
        // Waiting in Android's permission dialog has no deadline. Only a dispatched command can time out.
        if (request != ConnectionRequest.Starting && request != ConnectionRequest.Stopping) return
        requestTimeout = viewModelScope.launch {
            delay(15_000L)
            _uiState.update { state ->
                if (state.connectionRequest != request) state
                else state.copy(connectionRequest = ConnectionRequest.Failed(getString(R.string.dashboard_timeout)))
            }
        }
    }

    private fun updateRunningState(running: Boolean, clearTestingText: Boolean = true) {
        if (!running || clearTestingText) testRequests.invalidateCurrent()
        if (!running) autoDelayTestJob?.cancel()
        val wasRunning = uiState.value.isRunning
        val becameRunning = running && !wasRunning
        val restored = if (running) restoreLastExit() else null
        _uiState.update { state ->
            state.copy(
                isRunning = running,
                connectionRequest = state.connectionRequest.afterReport(running, stopConfirmed = !running && clearTestingText),
                isTesting = testRequests.isTesting,
                status = if (!clearTestingText && state.isRunning == running) state.status
                else if (running) restored ?: MainStatus.Connected
                else MainStatus.Disconnected
            )
        }
        if (uiState.value.connectionRequest == null) requestTimeout?.cancel()
        if (becameRunning) {
            scheduleDelayTestAfterConnect()
            SwitchLog.power(true, currentProfileName())
        } else if (!running && wasRunning) {
            SwitchLog.power(false)
        }
    }

    /** Keeps the exit that was just measured, so a restart of the same outbound can reuse it. */
    private fun rememberExit(result: ConnectionTestResult) {
        if (result.ipAddress.isNullOrBlank()) return
        lastExit = ExitSnapshot(
            result = result,
            guid = getSelectServer(),
            at = SystemClock.elapsedRealtime(),
        )
    }

    /**
     * The exit to show before a fresh measurement lands: the last one, while it still describes the
     * outbound that is selected right now. Stopping and starting the tunnel therefore keeps the
     * country, address and delay on screen instead of emptying the card for a probe that measured
     * the very same node seconds ago. A different node, or an old record, gets no reuse.
     */
    private fun restoreLastExit(): MainStatus.ConnectionTest? =
        usableExit(EXIT_SNAPSHOT_TTL_MS)?.let { MainStatus.ConnectionTest(it.result) }

    /** One snapshot may only be reused while it still describes the selected outbound. */
    private fun usableExit(maxAgeMs: Long): ExitSnapshot? {
        val snapshot = lastExit ?: return null
        val usable = isExitSnapshotReusable(
            snapshotGuid = snapshot.guid,
            selectedGuid = getSelectServer(),
            ageMs = SystemClock.elapsedRealtime() - snapshot.at,
            maxAgeMs = maxAgeMs,
        )
        return snapshot.takeIf { usable }
    }

    private fun currentProfileName(): String =
        getSelectServer()?.let { decodeServerConfig(it)?.remarks }.orEmpty()

    /**
     * Probes the current node once on its own right after the tunnel comes up, so the home dashboard
     * shows a delay without a tap. One finite job: it never repeats and it is dropped as soon as the
     * service stops or the ViewModel is cleared.
     *
     * A tunnel restarted moments after the same node was measured skips the probe: the card already
     * shows that measurement, and repeating it would only spend another round trip to print the
     * same number. Anything older than [EXIT_SNAPSHOT_FRESH_MS] is measured again.
     */
    private fun scheduleDelayTestAfterConnect() {
        autoDelayTestJob?.cancel()
        autoDelayTestJob = viewModelScope.launch {
            val isPolicyGroup = getSelectServer()
                ?.let { decodeServerConfig(it)?.configType == EConfigType.POLICYGROUP }
                ?: false
            delay(connectProbeDelayMs(isPolicyGroup))
            if (!uiState.value.isRunning || uiState.value.isTesting) return@launch
            if (usableExit(EXIT_SNAPSHOT_FRESH_MS) != null) return@launch
            testCurrentServerRealPing()
        }
    }

    override fun onCleared() {
        setupGroupJob?.cancel()
        preloadJob?.cancel()
        selectedGroupLoadJob?.cancel()
        reloadJob?.cancel()
        filterJob?.cancel()
        autoDelayTestJob?.cancel()
        autoDelayTestJob = null
        cancelAllPing()
        unregisterServiceReceiver()
        super.onCleared()
    }

    // ---------- Encapsulated Storage Helpers ----------
    private fun getSelectedSubscriptionId(): String =
        MmkvManager.decodeSettingsString(AppConfig.CACHE_SUBSCRIPTION_ID, "").orEmpty()

    private fun setSelectedSubscriptionId(id: String) {
        MmkvManager.encodeSettings(AppConfig.CACHE_SUBSCRIPTION_ID, id)
    }

    private fun getSelectServer(): String? =
        MmkvManager.getSelectServer()

    private fun setSelectServer(guid: String) {
        MmkvManager.setSelectServer(guid)
    }

    private fun getConfirmRemove(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_CONFIRM_REMOVE, false)

    private fun getDoubleColumnDisplay(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_DOUBLE_COLUMN_DISPLAY, false)

    private fun decodeServerConfig(guid: String): ProfileItem? =
        MmkvManager.decodeServerConfig(guid)

    private fun decodeAffiliationInfo(guid: String): ServerAffiliationInfo? =
        MmkvManager.decodeServerAffiliationInfo(guid)

    private fun decodeSubscription(id: String) =
        MmkvManager.decodeSubscription(id)

    private fun removeServer(guid: String) =
        MmkvManager.removeServer(guid)

    private fun removeAllServer(): Int =
        MmkvManager.removeAllServer()

    private fun removeInvalidServer(guid: String): Int =
        MmkvManager.removeInvalidServer(guid)

    private fun moveServerInGroup(groupId: String, fromGuid: String, toGuid: String) =
        MmkvManager.moveServerInGroup(groupId, fromGuid, toGuid)

    private fun clearAllTestDelayResults(guids: List<String>) =
        MmkvManager.clearAllTestDelayResults(guids)

    private fun getSubsList(): List<String> =
        MmkvManager.decodeSubsList()

    private fun initAssets() {
        SettingsManager.initAssets(app, app.assets)
    }

    private fun syncSubscriptions() {
        SubscriptionUpdater.sync(app)
    }

    private fun getSubscriptions(): List<SubscriptionCache> {
        val result = mutableListOf<SubscriptionCache>()
        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_GROUP_ALL_DISPLAY)) {
            result += SubscriptionCache(
                guid = "",
                subscription = SubscriptionItem().apply {
                    remarks = getString(R.string.filter_config_all)
                }
            )
        }
        // A disabled subscription keeps its imported profiles in storage but stops showing as a
        // group, so the nodes tab reflects the on/off switch on the subscriptions page.
        result += MmkvManager.decodeSubscriptions().filter { it.subscription.enabled }
        return result
    }

    private fun getServerGuidList(groupId: String): List<String> =
        if (groupId.isEmpty()) {
            // The "all" group mirrors the enabled subscriptions only: a disabled subscription's
            // nodes stay in storage but are hidden until the switch is turned back on.
            val enabledIds = MmkvManager.decodeSubscriptions()
                .filter { it.subscription.enabled }
                .mapTo(HashSet()) { it.guid }
            val all = mutableListOf<String>()
            all += MmkvManager.decodeServerList(AppConfig.DEFAULT_SUBSCRIPTION_ID)
            enabledIds.forEach { all += MmkvManager.decodeServerList(it) }
            all
        } else {
            MmkvManager.decodeServerList(groupId)
        }

    private fun removeInvalidServersInGroup(groupId: String): Int =
        if (groupId.isEmpty()) {
            MmkvManager.removeInvalidServer("")
        } else {
            getServerGuidList(groupId).sumOf { MmkvManager.removeInvalidServer(it) }
        }

    private fun sortByTestResultsForSub(subId: String) {
        AngConfigManager.sortByTestResultsForSub(subId)
    }

    private fun importBatchConfigFromText(
        server: String?,
        subscriptionId: String,
        updateUI: Boolean
    ): Pair<Int, Int> = AngConfigManager.importBatchConfig(server, subscriptionId, updateUI)



    private fun shareNonCustomConfigsToClipboard(guids: List<String>): Int =
        AngConfigManager.shareNonCustomConfigsToClipboard(app, guids)

    private fun share2QRCode(guid: String): Bitmap? =
        AngConfigManager.share2QRCode(guid)

    private fun sendMsg2TestService(msg: TestServiceMessage, requestId: String? = null) {
        MessageHelper.sendMsg2TestService(app, msg, requestId)
    }

    private fun cancelAllPingService() {
        sendMsg2TestService(
            TestServiceMessage(key = AppConfig.MSG_MEASURE_CONFIG_CANCEL)
        )
    }

    private fun testCurrentServerRealPingService(requestId: String) {
        MessageHelper.sendMsg2ServiceForResult(app, AppConfig.MSG_MEASURE_DELAY, requestId) { handled ->
            if (!handled) {
                viewModelScope.launch {
                    _uiState.update { it.copy(isTesting = false) }
                }
            }
        }
    }

    // ---------- Factory ----------
    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(application, extras.createSavedStateHandle()) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    private companion object {
        const val SEARCH_QUERY_KEY = "main_search_query"
        const val TEST_RESULT_FLUSH_INTERVAL_MS = 500L

        /**
         * How long a measured exit stays reusable after a stop/start. Long enough that a pause and
         * resume shows the figures again, short enough that a genuinely different line is re-probed
         * instead of trusting a stale address.
         */
        const val EXIT_SNAPSHOT_TTL_MS = 10 * 60 * 1000L

        /**
         * A restart within this window reuses the measurement instead of probing again: the tunnel
         * only restarting does not change what the node measures a few seconds later.
         */
        const val EXIT_SNAPSHOT_FRESH_MS = 60 * 1000L
    }
}
