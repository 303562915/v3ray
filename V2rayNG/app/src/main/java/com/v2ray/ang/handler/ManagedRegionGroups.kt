package com.v2ray.ang.handler

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.util.LogUtil

/**
 * What one region sync has to do: the regions that do not have their policy group yet, and the
 * stored groups whose region the user turned off.
 *
 * @param create regions to generate a least-ping policy group for.
 * @param remove GUIDs of policy groups whose region is no longer enabled.
 */
data class RegionGroupPlan(
    val create: List<CountryPreset>,
    val remove: List<String>,
) {
    val isEmpty: Boolean get() = create.isEmpty() && remove.isEmpty()
}

/**
 * Decides the sync from the enabled regions and the policy groups that exist. Pure, so the rule
 * "a region has at most one group, and a disabled region loses its group" is testable without MMKV.
 *
 * @param existing policy groups by the filter they store: [CountryPreset.filter] for a region
 *   group, and any other regex for a group the user created by hand. Only the filters that belong
 *   to a known region can be created or removed here; a hand-written filter is left alone.
 */
internal fun planRegionGroups(
    enabled: Set<CountryPreset>,
    existing: Map<String, String>
): RegionGroupPlan {
    val create = enabled.filter { it.filter !in existing }
    val enabledFilters = enabled.mapTo(HashSet()) { it.filter }
    val remove = existing.entries
        .filter { (filter, _) -> filter !in enabledFilters && CountryPreset.entries.any { it.filter == filter } }
        .map { it.value }
    return RegionGroupPlan(create = create, remove = remove)
}

/**
 * Turns the region switches into least-ping policy groups.
 *
 * This is the managed mode's first layer: the user picks regions, every pick becomes a policy group
 * that balances the nodes of that region, and turning a region off deletes the group again. It only
 * ever touches groups whose filter is one of the built-in region filters, so a group the user wrote
 * by hand is never removed.
 */
object ManagedRegionGroups {

    private const val TAG = "ManagedRegionGroups"

    /** The policy group serving [preset] right now, if the store already has one. */
    fun findGroupGuid(preset: CountryPreset): String? = existingGroups()[preset.filter]

    /** Every policy group by the filter it stores. */
    fun existingGroups(): Map<String, String> {
        val groups = LinkedHashMap<String, String>()
        for (guid in MmkvManager.decodeAllServerList()) {
            val profile = MmkvManager.decodeServerConfig(guid) ?: continue
            if (profile.configType != EConfigType.POLICYGROUP) continue
            val filter = profile.policyGroupFilter?.takeIf { it.isNotBlank() } ?: continue
            // The first stored group wins, so a duplicate left over from an older version is not
            // silently preferred over the one the list already points at.
            groups.putIfAbsent(filter, guid)
        }
        return groups
    }

    /**
     * Creates the policy group of [preset] when it does not exist yet and returns its GUID.
     *
     * [remarks] is the label the group shows in the node list, [subscriptionId] the group it belongs
     * to, and [typeIndex] the balancer strategy index the settings page prefers.
     */
    fun ensureGroup(
        preset: CountryPreset,
        remarks: String,
        subscriptionId: String?,
        typeIndex: Int
    ): String? {
        existingGroups()[preset.filter]?.let { return it }
        val profile = ProfileItem.create(EConfigType.POLICYGROUP).apply {
            this.remarks = remarks
            policyGroupFilter = preset.filter
            policyGroupType = typeIndex.toString()
            policyGroupTestOutbounds = true
            this.subscriptionId = subscriptionId.orEmpty()
        }
        return try {
            MmkvManager.encodeServerConfig("", profile)
        } catch (error: Exception) {
            LogUtil.e(TAG, "Failed to create the policy group of ${preset.name}", error)
            null
        }
    }

    /** Deletes one policy group with its payload; false when the store had none. */
    fun removeGroup(guid: String): Boolean {
        val profile = MmkvManager.decodeServerConfig(guid) ?: return false
        if (profile.configType != EConfigType.POLICYGROUP) return false
        return try {
            MmkvManager.removeServer(guid)
            true
        } catch (error: Exception) {
            LogUtil.e(TAG, "Failed to remove the policy group $guid", error)
            false
        }
    }

    /**
     * Applies [enabled] against what the store already holds and reports what changed, so the caller
     * can decide whether the selected outbound or the running service has to be refreshed.
     */
    fun sync(
        enabled: Set<CountryPreset>,
        remarks: (CountryPreset) -> String,
        subscriptionId: String?,
        typeIndex: Int
    ): RegionGroupPlan {
        val plan = planRegionGroups(enabled, existingGroups())
        for (preset in plan.create) {
            ensureGroup(preset, remarks(preset), subscriptionId, typeIndex)
        }
        for (guid in plan.remove) {
            removeGroup(guid)
        }
        return plan
    }
}
