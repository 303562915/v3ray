package com.v2ray.ang.vm

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.PolicyNodeCandidate
import com.v2ray.ang.dto.RouteTargetStatus
import com.v2ray.ang.dto.preferredPolicyNodeGuid
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.PolicyGroupMembers
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * ViewModel for the app policy list.
 *
 * Every mutation reloads from storage, so the list the UI shows is always the stored priority
 * order instead of a second in-memory copy that could drift.
 */
class AppPolicyViewModel(application: Application) : BaseViewModel(application) {

    private val _policies = MutableStateFlow<List<AppPolicyItem>>(emptyList())
    val policies: StateFlow<List<AppPolicyItem>> = _policies.asStateFlow()

    private val _runtimeReady = MutableStateFlow(false)
    val runtimeReady: StateFlow<Boolean> = _runtimeReady.asStateFlow()

    /** Outbound tags that resolve to something the core can build; everything else falls back. */
    private val _knownOutboundTags = MutableStateFlow<Set<String>>(emptySet())
    val knownOutboundTags: StateFlow<Set<String>> = _knownOutboundTags.asStateFlow()

    /** App icons of the policies shown on the route map, keyed by package name. */
    private val _appIcons = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val appIcons: StateFlow<Map<String, ImageBitmap>> = _appIcons.asStateFlow()

    /** Bounded so the map can never grow into an unbounded icon cache. */
    private val iconCache = LinkedHashMap<String, ImageBitmap>()
    private var iconJob: Job? = null

    /**
     * Loads the icons the route map shows. Only the packages passed in are touched, the result is
     * merged into a bounded cache, and the whole load is cancelled by the next request.
     */
    fun loadAppIcons(packageNames: Collection<String>) {
        val wanted = packageNames.filter { it.isNotBlank() }.distinct().take(MAX_ICONS_PER_LOAD)
        val missing = wanted.filter { it !in iconCache }
        if (missing.isEmpty()) return

        iconJob?.cancel()
        iconJob = viewModelScope.launch {
            val density = app.resources.displayMetrics.density
            val sizePx = (ICON_SIZE_DP * density).roundToInt().coerceAtLeast(MIN_ICON_PX)
            val loaded = withContext(Dispatchers.IO) {
                missing.mapNotNull { packageName ->
                    loadIcon(packageName, sizePx)?.let { packageName to it }
                }
            }
            if (loaded.isEmpty()) return@launch

            loaded.forEach { (packageName, icon) ->
                iconCache[packageName] = icon
                if (iconCache.size > MAX_ICON_CACHE) {
                    iconCache.keys.firstOrNull()?.let { iconCache.remove(it) }
                }
            }
            _appIcons.value = iconCache.toMap()
        }
    }

    private fun loadIcon(packageName: String, sizePx: Int): ImageBitmap? {
        if (packageName == AppConfig.UNIDENTIFIED_PACKAGE) return null
        return try {
            app.packageManager.getApplicationIcon(packageName)
                .toBitmap(sizePx, sizePx)
                .asImageBitmap()
        } catch (e: Exception) {
            // A package can be uninstalled between the policy being saved and the map opening.
            LogUtil.e("AppPolicyViewModel", "Failed to load an app icon for the route map", e)
            null
        }
    }

    fun reload() {
        _policies.value = SettingsManager.getAppPolicies().toList()
        _runtimeReady.value = SettingsManager.canConfigureAppPolicies() && SettingsManager.canUseAppPolicies()
        _knownOutboundTags.value =
            (SettingsManager.getProfileRemarks() + AppConfig.BUILTIN_OUTBOUND_TAGS).toSet()
    }

    /** What each outbound of the route map resolves to right now. */
    private val _targetStatus = MutableStateFlow<Map<String, RouteTargetStatus>>(emptyMap())
    val targetStatus: StateFlow<Map<String, RouteTargetStatus>> = _targetStatus.asStateFlow()

    private var statusJob: Job? = null

    /**
     * Resolves the node behind every outbound shown on the map, so a group can display the member
     * the balancer would pick and that member's last measured delay.
     *
     * A policy group stores no selected member — the core picks at runtime — so the fastest member
     * with a measured delay stands in for it. Work runs on IO and the previous pass is cancelled.
     */
    fun refreshTargetStatus(tags: Collection<String>) {
        val wanted = tags.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) {
            _targetStatus.value = emptyMap()
            return
        }

        statusJob?.cancel()
        statusJob = viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                val profiles = MmkvManager.decodeAllServerList().mapNotNull { guid ->
                    MmkvManager.decodeServerConfig(guid)?.let { guid to it }
                }
                val byRemarks = profiles.associateBy({ it.second.remarks }, { it })
                wanted.associateWith { tag -> resolveTarget(tag, profiles, byRemarks) }
            }
            _targetStatus.value = resolved
        }
    }

    private fun resolveTarget(
        tag: String,
        profiles: List<Pair<String, ProfileItem>>,
        byRemarks: Map<String, Pair<String, ProfileItem>>,
    ): RouteTargetStatus {
        if (tag in AppConfig.BUILTIN_OUTBOUND_TAGS) return RouteTargetStatus()
        val entry = byRemarks[tag] ?: return RouteTargetStatus()
        val (guid, profile) = entry
        if (profile.configType != EConfigType.POLICYGROUP) {
            return RouteTargetStatus(
                nodeName = tag,
                delayMillis = MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis,
            )
        }
        // Same member resolution the generated config uses: subscription scope, remarks regex and
        // the probe conditions. A member the group would not accept must not be shown as its exit.
        val favorites = SettingsManager.favoriteServerGuids()
        val members = PolicyGroupMembers.resolve(profile, profiles)
            .filter { (_, member) -> !member.configType.isComplexType() && !member.server.isNullOrEmpty() }
            .map { (memberGuid, member) ->
                val affiliation = MmkvManager.decodeServerAffiliationInfo(memberGuid)
                memberGuid to Triple(
                    member,
                    affiliation?.testDelayMillis ?: 0L,
                    affiliation?.probe,
                )
            }
        val selectedGuid = preferredPolicyNodeGuid(
            candidates = members.asSequence().map { (memberGuid, data) ->
                PolicyNodeCandidate(
                    guid = memberGuid,
                    purity = data.third?.purity,
                    realDelayMillis = data.second,
                    downMbps = data.third?.downMbps ?: 0.0,
                    favorite = memberGuid in favorites,
                )
            },
            pinnedGuid = SettingsManager.pinnedMemberForGroup(guid),
        ) ?: return RouteTargetStatus()
        val selected = members.firstOrNull { it.first == selectedGuid } ?: return RouteTargetStatus()
        val member = selected.second.first
        val delayMillis = selected.second.second
        return RouteTargetStatus(nodeName = member.remarks, delayMillis = delayMillis)
    }

    fun setEnabled(position: Int, enabled: Boolean) {
        val policy = SettingsManager.getAppPolicy(position) ?: return
        if (policy.enabled == enabled) return

        SettingsManager.saveAppPolicy(position, policy.copy(enabled = enabled))
        reload()
        if (_runtimeReady.value) restartRunningCore()
    }

    /**
     * Re-target a policy from the route map. Kept separate from the editor so the map can rewire
     * one edge without opening a second screen.
     */
    fun setOutboundTag(position: Int, tag: String) {
        val policy = SettingsManager.getAppPolicy(position) ?: return
        if (policy.outboundTag == tag) return

        SettingsManager.saveAppPolicy(position, policy.copy(outboundTag = tag))
        reload()
        restartRunningCore()
    }

    fun move(fromPosition: Int, toPosition: Int) {
        if (fromPosition < 0 || toPosition < 0 || fromPosition == toPosition) return
        SettingsManager.moveAppPolicy(fromPosition, toPosition)
        reload()
        restartRunningCore()
    }

    /**
     * Switch to the run mode app policies need, then restart the running core once.
     */
    fun applyRuntimeMode() {
        val changed = SettingsManager.ensureAppPolicyRuntimeMode()
        _runtimeReady.value = SettingsManager.canConfigureAppPolicies() && SettingsManager.canUseAppPolicies()
        when {
            !_runtimeReady.value -> toast(R.string.app_policy_runtime_missing)
            changed -> {
                toastSuccess(R.string.app_policy_runtime_switched)
                restartRunningCore()
            }
            else -> toast(R.string.app_policy_runtime_ok)
        }
    }

    /**
     * Restart the daemon right away instead of leaving a flag for the main screen to consume:
     * the user reaches this screen from the main screen, so a pending restart would only happen
     * on the next resume — after the policy was supposed to be live.
     */
    private fun restartRunningCore() {
        LauncherManager.restartService(app)
    }

    private companion object {
        const val ICON_SIZE_DP = 24f
        const val MIN_ICON_PX = 48
        const val MAX_ICONS_PER_LOAD = 30
        const val MAX_ICON_CACHE = 60
    }
}
