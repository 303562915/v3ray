package com.v2ray.ang.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.R
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.handler.SettingsManager
import kotlinx.coroutines.launch
import java.util.UUID

class AppPolicyEditViewModel(application: Application) : BaseViewModel(application) {

    sealed interface AppPolicyEditViewModelEvent : ViewModelEvent {
        object SaveSuccess : AppPolicyEditViewModelEvent
        object DeleteSuccess : AppPolicyEditViewModelEvent
    }

    fun getPolicy(position: Int): AppPolicyItem? {
        return SettingsManager.getAppPolicy(position)
    }

    /** Policies another policy may include: everything except itself. */
    fun getSelectablePolicies(excludedId: String?): List<AppPolicyItem> {
        return SettingsManager.getAppPolicies().filter { it.id != excludedId }
    }

    fun getOutboundSuggestions(): List<String> {
        return SettingsManager.getProfileRemarks()
    }

    fun savePolicy(position: Int, policy: AppPolicyItem) {
        if (policy.remarks.isNullOrBlank()) {
            return
        }
        if (policy.id.isBlank()) {
            policy.id = UUID.randomUUID().toString()
        }
        SettingsManager.saveAppPolicy(position, policy)
        if (policy.enabled && SettingsManager.ensureAppPolicyRuntimeMode()) {
            // The run mode changed; restart the running core now so the policy is live without
            // waiting for the main screen to resume.
            LauncherManager.restartServiceOrStart(app) { }
        }
        toastSuccess(R.string.toast_success)
        viewModelScope.launch {
            _viewModelEvent.send(AppPolicyEditViewModelEvent.SaveSuccess)
        }
    }

    fun deletePolicy(position: Int) {
        if (position < 0) return
        SettingsManager.removeAppPolicy(position)
        viewModelScope.launch {
            _viewModelEvent.send(AppPolicyEditViewModelEvent.DeleteSuccess)
        }
    }
}
