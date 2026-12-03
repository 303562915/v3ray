package com.v2ray.ang.vm

import android.app.Application
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.handler.SettingsChangeManager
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

    fun reload() {
        _policies.value = SettingsManager.getAppPolicies().toList()
        _runtimeReady.value = SettingsManager.canUseAppPolicies()
    }

    fun setEnabled(position: Int, enabled: Boolean) {
        val policy = SettingsManager.getAppPolicy(position) ?: return
        if (policy.enabled == enabled) return

        SettingsManager.saveAppPolicy(position, policy.copy(enabled = enabled))
        if (enabled) {
            SettingsManager.ensureAppPolicyRuntimeMode()
        }
        SettingsChangeManager.makeRestartService()
        reload()
    }

    fun move(fromPosition: Int, toPosition: Int) {
        if (fromPosition < 0 || toPosition < 0 || fromPosition == toPosition) return
        SettingsManager.moveAppPolicy(fromPosition, toPosition)
        reload()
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
                LauncherManager.restartService(app)
            }
            _runtimeReady.value -> toast(R.string.app_policy_runtime_ok)
            // Root mode, proxy-only mode and Android 9 or lower cannot be fixed by settings.
            else -> toast(R.string.app_policy_runtime_missing)
        }
    }
}
