package com.v2ray.ang.vm

import android.app.Application
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.handler.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ViewModel for the app policy list.
 *
 * Every mutation reloads from storage, so the list the UI shows is always the stored priority
 * order instead of a second in-memory copy that could drift.
 */
class AppPolicyViewModel(application: Application) : BaseViewModel(application) {

    private val _policies = MutableStateFlow<List<AppPolicyItem>>(emptyList())
    val policies: StateFlow<List<AppPolicyItem>> = _policies.asStateFlow()

    private val _runtimeReady = MutableStateFlow(SettingsManager.canUseAppPolicies())
    val runtimeReady: StateFlow<Boolean> = _runtimeReady.asStateFlow()

    /** Outbound tags that resolve to something the core can build; everything else falls back. */
    private val _knownOutboundTags = MutableStateFlow<Set<String>>(emptySet())
    val knownOutboundTags: StateFlow<Set<String>> = _knownOutboundTags.asStateFlow()

    fun reload() {
        _policies.value = SettingsManager.getAppPolicies().toList()
        _runtimeReady.value = SettingsManager.canUseAppPolicies()
        _knownOutboundTags.value =
            (SettingsManager.getProfileRemarks() + AppConfig.BUILTIN_OUTBOUND_TAGS).toSet()
    }

    fun setEnabled(position: Int, enabled: Boolean) {
        val policy = SettingsManager.getAppPolicy(position) ?: return
        if (policy.enabled == enabled) return

        SettingsManager.saveAppPolicy(position, policy.copy(enabled = enabled))
        if (enabled) {
            SettingsManager.ensureAppPolicyRuntimeMode()
        }
        reload()
        restartRunningCore()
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
        _runtimeReady.value = SettingsManager.canUseAppPolicies()
        when {
            changed -> {
                toastSuccess(R.string.app_policy_runtime_switched)
                restartRunningCore()
            }
            _runtimeReady.value -> toast(R.string.app_policy_runtime_ok)
            // Root mode, proxy-only mode and Android 9 or lower cannot be fixed by settings.
            else -> toast(R.string.app_policy_runtime_missing)
        }
    }

    /**
     * Restart the daemon right away instead of leaving a flag for the main screen to consume:
     * the user reaches this screen from the main screen, so a pending restart would only happen
     * on the next resume — after the policy was supposed to be live.
     */
    private fun restartRunningCore() {
        LauncherManager.restartServiceOrStart(app) { }
    }
}
