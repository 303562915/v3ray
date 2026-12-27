package com.v2ray.ang.ui.mobile.main

import android.graphics.Bitmap
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.dto.GroupMapItem
import com.v2ray.ang.dto.LocateTarget
import com.v2ray.ang.dto.RealPingResult
import com.v2ray.ang.dto.entities.ProfileItem
import java.util.UUID

/** Locale-neutral state formatted only when it reaches the main UI. */
sealed interface MainStatus {
    data object Disconnected : MainStatus
    data object Connected : MainStatus
    data object Testing : MainStatus
    data class TestProgress(val progress: String) : MainStatus
    data class ConnectionTest(val result: ConnectionTestResult) : MainStatus
}

/**
 * The three measurements the node page and the home sheet can start on a set of nodes.
 */
enum class TestMode {
    /** TCP handshake only. */
    TCP,

    /** A real connection through the node, delay only. */
    REAL_PING,

    /** The probe: exit country, line type and the actual downstream. */
    PROBE,
}

/** The pending UI action is separate from the last state reported by the daemon. */
sealed interface ConnectionRequest {
    data object AwaitingPermission : ConnectionRequest
    data object Starting : ConnectionRequest
    data object Stopping : ConnectionRequest
    data class Failed(val reason: String) : ConnectionRequest
}

internal fun ConnectionRequest?.afterReport(running: Boolean, stopConfirmed: Boolean): ConnectionRequest? =
    when (this) {
        ConnectionRequest.AwaitingPermission, ConnectionRequest.Starting ->
            if (running || stopConfirmed) null else this
        ConnectionRequest.Stopping -> if (running) this else null
        is ConnectionRequest.Failed -> if (running) null else this
        null -> null
    }

/**
 * Main UI state
 */
data class MainUiState(
    val groups: List<GroupMapItem> = emptyList(),
    val selectedGroupId: String = "",
    val selectedGuid: String? = null,
    val isRunning: Boolean = false,
    val connectionRequest: ConnectionRequest? = null,
    val hasProfiles: Boolean? = null,
    val directLookupFailed: Boolean = false,
    val isTesting: Boolean = false,
    val status: MainStatus = MainStatus.Disconnected,
    val searchQuery: String = "",
    val locateTarget: LocateTarget? = null,
    val confirmRemove: Boolean = false,
    val doubleColumnDisplay: Boolean = false,
    val shareQRCodeBitmap: Bitmap? = null,
    /** Node the running probe is measuring right now; null when nothing is being probed. */
    val testingGuid: String? = null,
    /** Live downstream of that probe in Mbit/s; 0 until the first sample lands. */
    val testingMbps: Double = 0.0,
    /** The measured points of that probe so far, exactly what the chart draws. */
    val testingSamples: List<Double> = emptyList()
)

/**
 * All possible user interaction intents
 */
sealed interface MainAction {
    data object Initialize : MainAction
    data object RefreshGroups : MainAction
    data object ToggleService : MainAction
    /**
     * Brings the tunnel to [running] rather than flipping whatever the service reports.
     *
     * A tap that only flips reads the service state, so two fast taps both see "not running" and
     * both ask to start: the second one cannot undo the first, and the button ends up showing a
     * state the user never asked for. Sending the target instead makes a second tap mean "stop",
     * whatever the first one is still doing.
     */
    data class SetServiceRunning(val running: Boolean) : MainAction
    data object TestCurrentServer : MainAction
    data object TestAllServers : MainAction
    data object TestRealAllServers : MainAction
    /** Probes every node of the current group once: exit country, line type, downstream speed. */
    data object ProbeAllServers : MainAction
    /** Probes one node: the same measurement as the batch, scoped to a single row. */
    data class ProbeServer(val guid: String) : MainAction
    /** Runs one measurement over an explicit node set: a region card or a strategy's members. */
    data class TestGuids(val guids: List<String>, val mode: TestMode) : MainAction
    data object CancelTesting : MainAction
    data object RemoveAllServers : MainAction
    data object RemoveDuplicateServers : MainAction
    data object RemoveInvalidServers : MainAction
    data object SortByTestResults : MainAction
    data object UpdateSubscriptions : MainAction
    data class UpdateGroupSubscription(val groupId: String) : MainAction
    data object ExportAll : MainAction

    data object ImportQRcode : MainAction
    data object ImportClipboard : MainAction
    data object ImportConfigLocal : MainAction
    data class ImportManually(val type: Int) : MainAction
    data object RestartService : MainAction
    data object LocateSelectedServer : MainAction

    data class SelectGroup(val groupId: String) : MainAction
    data class SelectServer(val guid: String) : MainAction
    data class RemoveServer(val guid: String) : MainAction
    data class EditServer(val guid: String, val profile: ProfileItem) : MainAction
    data class Search(val query: String) : MainAction
    data class ShareQRCode(val guid: String) : MainAction
    data class ShareClipboard(val guid: String) : MainAction
    data class ShareFullContent(val guid: String) : MainAction
    data object DismissQRCodeDialog : MainAction

    data class ImportBatchConfig(val configText: String) : MainAction

    data class LocateHandled(val target: LocateTarget) : MainAction
    data class MoveServer(val groupId: String, val fromGuid: String, val toGuid: String) : MainAction
    data class TestPolicyGroup(val guid: String, val mode: TestMode) : MainAction

    /**
     * Opens the policy-group editor on a blank group.
     *
     * Lives on the node page because that is where a group is used: the profiles tab is the import
     * surface, and reaching "new group" through "import" was the only way before.
     */
    data object CreatePolicyGroup : MainAction
    data object Exit : MainAction
}

/**
 * Events received from background V2Ray Core and Test services
 */
sealed class MainServiceEvent {
    data object StateRunning : MainServiceEvent()
    data object StateNotRunning : MainServiceEvent()
    data object StateStartSuccess : MainServiceEvent()
    data class StateStartFailure(val message: String? = null) : MainServiceEvent()
    data object StateStopSuccess : MainServiceEvent()
    data class MeasureDelayResult(val result: ConnectionTestResult, val requestId: String) : MainServiceEvent()
    data class MeasureDelayCancelled(val requestId: String) : MainServiceEvent()
    data class MeasureConfigSuccess(val result: RealPingResult, val requestId: String) : MainServiceEvent()
    data class MeasureConfigNotify(
        val progress: String,
        val requestId: String,
        val guid: String? = null,
        val mbps: Double = 0.0,
        val samples: List<Double> = emptyList(),
    ) : MainServiceEvent()
    data class MeasureConfigFinish(val requestId: String) : MainServiceEvent()
    data class MeasureConfigCancelled(val requestId: String) : MainServiceEvent()
    data class SubscriptionUpdateComplete(val remainingBatches: Int) : MainServiceEvent()
}

/** Main-thread request ownership; a late reply must not complete a newer test. */
internal class MainTestRequests {
    data class Bulk(val id: String, val groupId: String)

    private var current: String? = null
    var bulk: Bulk? = null
        private set
    val isTesting: Boolean get() = current != null || bulk != null

    fun beginCurrent(): String = UUID.randomUUID().toString().also { current = it }

    fun completeCurrent(id: String): Boolean {
        if (id != current) return false
        current = null
        return true
    }

    fun invalidateCurrent() {
        current = null
    }

    fun beginBulk(groupId: String): Bulk = Bulk(UUID.randomUUID().toString(), groupId).also { bulk = it }

    fun completeBulk(id: String): Bulk? {
        val request = bulk?.takeIf { it.id == id } ?: return null
        bulk = null
        return request
    }

    fun cancelBulk() {
        bulk = null
    }
}
