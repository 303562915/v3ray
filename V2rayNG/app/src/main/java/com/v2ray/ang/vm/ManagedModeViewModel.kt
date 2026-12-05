package com.v2ray.ang.vm

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.handler.ManagedRegionGroups
import com.v2ray.ang.handler.ManagedServiceRules
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.SettingsManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State behind the managed-mode screen: which services are routed, which regions own a policy group,
 * where the service rules point, and whether QUIC is refused.
 *
 * Writing anything here changes what the core does, so every switch applies immediately and the
 * running service is restarted to pick the new configuration up. All writes happen off the main
 * thread; the page only ever reads the flows.
 */
class ManagedModeViewModel(application: Application) : BaseViewModel(application) {

    private val io: CoroutineDispatcher = Dispatchers.IO

    private val _services = MutableStateFlow(SettingsManager.managedServices())
    val services: StateFlow<Set<String>> = _services.asStateFlow()

    private val _regions = MutableStateFlow(SettingsManager.managedRegions().asPresets())
    val regions: StateFlow<Set<CountryPreset>> = _regions.asStateFlow()

    private val _target = MutableStateFlow(SettingsManager.managedServiceTarget())
    val target: StateFlow<String> = _target.asStateFlow()

    private val _quicBlock = MutableStateFlow(SettingsManager.isManagedQuicBlockEnabled())
    val quicBlock: StateFlow<Boolean> = _quicBlock.asStateFlow()

    /** Everything a service rule may point at: the built-in outbounds plus every node and group. */
    private val _targets = MutableStateFlow<List<String>>(emptyList())
    val targets: StateFlow<List<String>> = _targets.asStateFlow()

    init {
        viewModelScope.launch {
            _targets.value = withContext(io) { SettingsManager.getProfileRemarks().orEmpty() }
        }
    }

    fun setService(id: String, enabled: Boolean) {
        val next = SettingsManager.managedServices().toMutableSet().apply {
            if (enabled) add(id) else remove(id)
        }
        _services.value = next
        SettingsManager.setManagedServices(next)
        applyRules()
    }

    fun setTarget(tag: String) {
        _target.value = tag
        SettingsManager.setManagedServiceTarget(tag)
        applyRules()
    }

    fun setQuicBlock(enabled: Boolean) {
        _quicBlock.value = enabled
        SettingsManager.setManagedQuicBlockEnabled(enabled)
        applyRules()
    }

    /**
     * Turns one region on or off. The group is created under the default subscription scope, so the
     * node page can always list it, and a disabled region loses its generated group.
     */
    fun setRegion(preset: CountryPreset, enabled: Boolean) {
        val next = SettingsManager.managedRegions().toMutableSet().apply {
            if (enabled) add(preset.name) else remove(preset.name)
        }
        SettingsManager.setManagedRegions(next)
        _regions.value = next.asPresets()
        viewModelScope.launch {
            try {
                withContext(io) {
                    ManagedRegionGroups.sync(
                        enabled = next.asPresets(),
                        remarks = { region -> getString(region.labelRes) },
                        subscriptionId = "",
                        typeIndex = defaultRegionGroupType()
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A failed write leaves the switch as the user set it; the next sync retries.
            }
            // The group list lives on the node page, which is a different screen and is not
            // recomposed by this write: flag it so the page reloads its groups on the way back.
            SettingsChangeManager.makeSetupGroupTab()
            restartIfRunning()
        }
    }

    /** The strategy the app already uses for its generated region groups. */
    private fun defaultRegionGroupType(): Int =
        com.v2ray.ang.handler.MmkvManager.decodeSettingsString(
            com.v2ray.ang.AppConfig.PREF_POLICY_GROUP_DEFAULT_TYPE
        )?.toIntOrNull()?.takeIf { it in com.v2ray.ang.enums.BalancerStrategyType.entries.indices }
            ?: com.v2ray.ang.enums.BalancerStrategyType.LEAST_PING.policyGroupTypeIndex

    private fun applyRules() {
        viewModelScope.launch {
            val changed = try {
                withContext(io) {
                    ManagedServiceRules.sync(
                        enabled = _services.value,
                        target = _target.value,
                        quicBlock = _quicBlock.value
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (changed) restartIfRunning()
        }
    }

    /** Routing only takes effect at start-up, so a saved change has to reach a running core. */
    private fun restartIfRunning() {
        LauncherManager.restartService(app)
    }

    private fun Set<String>.asPresets(): Set<CountryPreset> =
        mapNotNullTo(HashSet()) { name -> CountryPreset.entries.firstOrNull { it.name == name } }
}
