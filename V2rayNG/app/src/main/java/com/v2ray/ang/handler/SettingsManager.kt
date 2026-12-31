package com.v2ray.ang.handler

import android.content.Context
import android.content.res.AssetManager
import android.os.Build
import android.text.TextUtils
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.ANG_PACKAGE
import com.v2ray.ang.AppConfig.DEFAULT_SUBSCRIPTION_ID
import com.v2ray.ang.AppConfig.GEOIP_PRIVATE
import com.v2ray.ang.AppConfig.GEOSITE_PRIVATE
import com.v2ray.ang.AppConfig.TAG_DIRECT
import com.v2ray.ang.AppConfig.VPN
import com.v2ray.ang.dto.V2rayConfig
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.dto.entities.ProfileEntry
import com.v2ray.ang.dto.entities.RulesetItem
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.entities.ensureUniqueIds
import com.v2ray.ang.dto.entities.ensureUniquePolicyIds
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.RoutingType
import com.v2ray.ang.enums.VpnInterfaceAddressConfig
import com.v2ray.ang.extension.moveItem
import com.v2ray.ang.handler.MmkvManager.decodeAllServerList
import com.v2ray.ang.handler.MmkvManager.decodeServerConfig
import com.v2ray.ang.handler.MmkvManager.decodeSubsList
import com.v2ray.ang.handler.MmkvManager.decodeSubscription
import com.v2ray.ang.handler.MmkvManager.encodeSubscription
import com.v2ray.ang.handler.MmkvManager.removeSubscription
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import java.io.File
import java.io.FileOutputStream
import kotlin.random.Random

object SettingsManager {

    private val NODE_DENSITY_VALUES = setOf(
        AppConfig.NODES_DENSITY_LOOSE,
        AppConfig.NODES_DENSITY_STANDARD,
        AppConfig.NODES_DENSITY_TIGHT,
    )

    private val NODE_DISPLAY_VALUES = setOf(
        AppConfig.NODES_DISPLAY_LIST,
        AppConfig.NODES_DISPLAY_GRID,
        AppConfig.NODES_DISPLAY_WATERFALL,
        AppConfig.NODES_DISPLAY_TABS,
        AppConfig.NODES_DISPLAY_TABLE,
    )

    /** Storage key for the node page's folded groups; UI-only state, so it stays out of AppConfig. */
    private const val PREF_COLLAPSED_GROUP_IDS = "pref_nodes_collapsed_groups"

    /** Storage key for "the fold set above is the user's own choice, not the first-run default". */
    private const val PREF_COLLAPSED_GROUP_STATE_SET = "pref_nodes_collapsed_groups_set"

    /**
     * Regions the managed mode keeps as policy groups, stored as [com.v2ray.ang.enums.CountryPreset]
     * names. An empty set means the mode is off: nothing is generated behind the user's back and
     * the node page does not show a region card at all.
     */
    private const val PREF_MANAGED_REGIONS = "pref_managed_regions"

    /** Service ids of the managed mode; see [com.v2ray.ang.handler.ManagedServiceCatalog]. */
    private const val PREF_MANAGED_SERVICES = "pref_managed_services"

    /** Outbound the generated service rules point at; empty means the selected proxy. */
    private const val PREF_MANAGED_SERVICE_TARGET = "pref_managed_service_target"

    /** Whether the managed mode refuses QUIC (UDP 443) instead of carrying it. */
    private const val PREF_MANAGED_QUIC_BLOCK = "pref_managed_quic_block"

    /** Pinned member per policy group, encoded as one `groupGuid=memberGuid` line each. */
    private const val PREF_POLICY_GROUP_PINNED_MEMBERS = "pref_policy_group_pinned_members"

    fun initApp(context: Context) {
        ensureDefaultSettings()
        //ensureDefaultSubscription()
        initRoutingRulesets(context)
        migrateServerListToSubscriptions()
        migrateHysteria2PinSHA256()
        migrateProxyChainProfileList()
    }

    /**
     * Initialize routing rulesets.
     * @param context The application context.
     */
    private fun initRoutingRulesets(context: Context) {
        val exist = MmkvManager.decodeRoutingRulesets()
        if (exist.isNullOrEmpty()) {
            val rulesetList = getPresetRoutingRulesets(context)
            MmkvManager.encodeRoutingRulesets(rulesetList)
        }
    }

    /**
     * Get preset routing rulesets.
     * @param context The application context.
     * @param type The routing preset type.
     * @return A mutable list of RulesetItem.
     */
    private fun getPresetRoutingRulesets(context: Context, type: RoutingType = RoutingType.WHITE): MutableList<RulesetItem>? {
        val assets = Utils.readTextFromAssets(context, type.fileName)
        if (TextUtils.isEmpty(assets)) {
            return null
        }

        return JsonUtil.fromJsonSafe(assets, Array<RulesetItem>::class.java)?.toMutableList()
    }

    /**
     * Reset routing rulesets from presets.
     * @param context The application context.
     * @param type The routing preset type.
     */
    fun resetRoutingRulesetsFromPresets(context: Context, type: RoutingType) {
        val rulesetList = getPresetRoutingRulesets(context, type) ?: return
        resetRoutingRulesetsCommon(rulesetList)
    }

    /**
     * Reset routing rulesets.
     * @param content The content of the rulesets.
     * @return True if successful, false otherwise.
     */
    fun resetRoutingRulesets(content: String?): Boolean {
        if (content.isNullOrEmpty()) {
            return false
        }

        try {
            val rulesetList = JsonUtil.fromJsonSafe(content, Array<RulesetItem>::class.java)?.toMutableList()
            if (rulesetList.isNullOrEmpty()) {
                return false
            }

            resetRoutingRulesetsCommon(rulesetList)
            return true
        } catch (e: Exception) {
            LogUtil.e(ANG_PACKAGE, "Failed to reset routing rulesets", e)
            return false
        }
    }

    /**
     * Common method to reset routing rulesets.
     * @param rulesetList The list of rulesets.
     */
    private fun resetRoutingRulesetsCommon(rulesetList: MutableList<RulesetItem>) {
        val rulesetNew: MutableList<RulesetItem> = mutableListOf()
        MmkvManager.decodeRoutingRulesets()?.forEach { key ->
            if (key.locked == true) {
                rulesetNew.add(key)
            }
        }

        rulesetNew.addAll(rulesetList)
        rulesetNew.ensureUniqueIds()
        MmkvManager.encodeRoutingRulesets(rulesetNew)
    }

    /**
     * Get a routing ruleset by index.
     * @param index The index of the ruleset.
     * @return The RulesetItem.
     */
    fun getRoutingRuleset(index: Int): RulesetItem? {
        if (index < 0) return null

        val rulesetList = MmkvManager.decodeRoutingRulesets()
        if (rulesetList.isNullOrEmpty()) return null

        return rulesetList[index]
    }

    /**
     * Save a routing ruleset.
     * @param index The index of the ruleset.
     * @param ruleset The RulesetItem to save.
     */
    fun saveRoutingRuleset(index: Int, ruleset: RulesetItem?) {
        if (ruleset == null) return

        var rulesetList = MmkvManager.decodeRoutingRulesets()
        if (rulesetList.isNullOrEmpty()) {
            rulesetList = mutableListOf()
        }

        if (index < 0 || index >= rulesetList.count()) {
            rulesetList.add(0, ruleset)
        } else {
            rulesetList[index] = ruleset
        }
        MmkvManager.encodeRoutingRulesets(rulesetList)
    }

    /**
     * Remove a routing ruleset by index.
     * @param index The index of the ruleset.
     */
    fun removeRoutingRuleset(index: Int) {
        if (index < 0) return

        val rulesetList = MmkvManager.decodeRoutingRulesets()
        if (rulesetList.isNullOrEmpty()) return

        rulesetList.removeAt(index)
        MmkvManager.encodeRoutingRulesets(rulesetList)
    }

    //region App policies

    /**
     * The stored app policies in priority order.
     */
    fun getAppPolicies(): MutableList<AppPolicyItem> {
        val policies = MmkvManager.decodeAppPolicies() ?: mutableListOf()
        if (policies.ensureUniquePolicyIds()) {
            MmkvManager.encodeAppPolicies(policies)
        }
        return policies
    }

    /**
     * Get an app policy by index.
     */
    fun getAppPolicy(index: Int): AppPolicyItem? {
        if (index < 0) return null
        return getAppPolicies().getOrNull(index)
    }

    /**
     * Save an app policy. A negative index appends the policy to the lowest priority instead of
     * replacing the head, so a new policy never silently takes over the existing ones.
     */
    fun saveAppPolicy(index: Int, policy: AppPolicyItem?) {
        if (policy == null) return

        val policies = getAppPolicies()
        if (index < 0 || index >= policies.size) {
            policies.add(policy)
        } else {
            policies[index] = policy
        }
        policies.ensureUniquePolicyIds()
        MmkvManager.encodeAppPolicies(policies)
    }

    /**
     * Remove an app policy by index.
     */
    fun removeAppPolicy(index: Int) {
        if (index < 0) return

        val policies = getAppPolicies()
        if (index !in policies.indices) return
        policies.removeAt(index)
        MmkvManager.encodeAppPolicies(policies)
    }

    /**
     * Move an app policy to another position; the list order is the routing priority.
     */
    fun moveAppPolicy(fromIndex: Int, toIndex: Int) {
        val policies = getAppPolicies()
        if (!policies.moveItem(fromIndex, toIndex)) return
        MmkvManager.encodeAppPolicies(policies)
    }

    /**
     * Whether the current run mode can route by app.
     *
     * Per-app routing needs the Xray tun inbound (the only inbound that reports the owning uid)
     * and route-only sniffing, and it is meaningless in root mode where no VpnService is used.
     */
    fun canUseAppPolicies(): Boolean {
        if (isRootMode()) return false
        if (!isVpnMode()) return false
        return canUseProcessRouting()
    }

    /** A TUN change cannot enable per-app routing in root/proxy mode or for a full custom config. */
    fun canConfigureAppPolicies(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isVpnMode() && !isRootMode() &&
            MmkvManager.getSelectServer()?.let(::decodeServerConfig)?.configType != EConfigType.CUSTOM

    /**
     * Switch the run mode to the one app policies require.
     *
     * Only settings are written here; the caller owns the restart so a screen can pick between
     * restarting right away and letting the main screen request it on its next resume.
     *
     * @return true when at least one setting changed.
     */
    fun ensureAppPolicyRuntimeMode(): Boolean {
        if (!canConfigureAppPolicies()) return false
        var changed = false
        if (isUsingHevTun()) {
            MmkvManager.encodeSettings(AppConfig.PREF_USE_HEV_TUNNEL, false)
            changed = true
        }
        if (!MmkvManager.decodeSettingsBool(AppConfig.PREF_ROUTE_ONLY_ENABLED, false)) {
            MmkvManager.encodeSettings(AppConfig.PREF_ROUTE_ONLY_ENABLED, true)
            changed = true
        }
        return changed
    }

    //endregion

    //region Node page layout

    /**
     * Whether the node page uses the flat list (every group one after another) instead of the
     * group-tab pager. The flat list is the default: it is the layout the reference client opens
     * with, and the tab pager stays available from the page settings.
     */
    fun isNodesListView(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_NODES_LIST_VIEW, true)
    }

    fun setNodesListView(listView: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_NODES_LIST_VIEW, listView)
    }

    /**
     * Node page display mode: [AppConfig.NODES_DISPLAY_LIST] (single column), GRID (two-column
     * grid, the default), WATERFALL (two-column staggered grid), TABS (horizontal group tabs) or
     * TABLE (one three-column table per group: name, delay, speed).
     */
    fun nodesDisplayMode(): String {
        val value = MmkvManager.decodeSettingsString(AppConfig.PREF_NODES_DISPLAY_MODE)
        return value?.takeIf { it in NODE_DISPLAY_VALUES } ?: AppConfig.NODES_DISPLAY_GRID
    }

    fun setNodesDisplayMode(value: String) {
        if (value !in NODE_DISPLAY_VALUES) return
        MmkvManager.encodeSettings(AppConfig.PREF_NODES_DISPLAY_MODE, value)
    }

    /** Card density of the node page: [AppConfig.NODES_DENSITY_LOOSE] / STANDARD / TIGHT. */
    fun nodesCardDensity(): String {
        val value = MmkvManager.decodeSettingsString(AppConfig.PREF_NODES_CARD_DENSITY)
        return value?.takeIf { it in NODE_DENSITY_VALUES } ?: AppConfig.NODES_DENSITY_STANDARD
    }

    fun setNodesCardDensity(value: String) {
        if (value !in NODE_DENSITY_VALUES) return
        MmkvManager.encodeSettings(AppConfig.PREF_NODES_CARD_DENSITY, value)
    }

    /** Whether the flat list pins the current group header while its rows scroll. */
    fun isNodesStickyHeaderEnabled(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_NODES_STICKY_HEADER, true)
    }

    fun setNodesStickyHeaderEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_NODES_STICKY_HEADER, enabled)
    }

    /** Servers the user hid from the node page; they stay stored and connectable. */
    fun hiddenServerGuids(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(AppConfig.PREF_HIDDEN_SERVER_GUIDS)?.toSet() ?: emptySet()
    }

    fun setServerHidden(guid: String, hidden: Boolean) {
        if (guid.isBlank()) return
        val current = hiddenServerGuids().toMutableSet()
        if (hidden) current.add(guid) else current.remove(guid)
        MmkvManager.encodeSettings(AppConfig.PREF_HIDDEN_SERVER_GUIDS, current)
    }

    /** Node GUIDs the user marked as favorites; they stay preferred across every policy group. */
    fun favoriteServerGuids(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(AppConfig.PREF_FAVORITE_SERVER_GUIDS)?.toSet() ?: emptySet()
    }

    fun setServerFavorite(guid: String, favorite: Boolean) {
        if (guid.isBlank()) return
        val current = favoriteServerGuids().toMutableSet()
        if (favorite) current.add(guid) else current.remove(guid)
        MmkvManager.encodeSettings(AppConfig.PREF_FAVORITE_SERVER_GUIDS, current)
    }

    /** The member a policy group should prefer, or null when the group is fully automatic. */
    fun pinnedMemberForGroup(groupGuid: String): String? {
        if (groupGuid.isBlank()) return null
        return MmkvManager.decodeSettingsString(PREF_POLICY_GROUP_PINNED_MEMBERS)
            ?.lineSequence()
            ?.mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0 || separator == line.lastIndex) null else {
                    line.substring(0, separator) to line.substring(separator + 1)
                }
            }
            ?.firstOrNull { it.first == groupGuid }
            ?.second
    }

    fun setPinnedMemberForGroup(groupGuid: String, memberGuid: String?) {
        if (groupGuid.isBlank()) return
        val pins = MmkvManager.decodeSettingsString(PREF_POLICY_GROUP_PINNED_MEMBERS)
            ?.lineSequence()
            ?.mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0 || separator == line.lastIndex) null else {
                    line.substring(0, separator) to line.substring(separator + 1)
                }
            }
            ?.toMap()
            ?.toMutableMap()
            ?: mutableMapOf<String, String>()
        if (memberGuid.isNullOrBlank()) pins.remove(groupGuid) else pins[groupGuid] = memberGuid
        MmkvManager.encodeSettings(
            PREF_POLICY_GROUP_PINNED_MEMBERS,
            pins.entries.joinToString("\n") { "${it.key}=${it.value}" }
        )
    }

    /** Show hidden servers again, without unhiding them, so they can be managed in place. */
    fun isShowHiddenServersEnabled(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_SHOW_HIDDEN_SERVERS, false)
    }

    fun setShowHiddenServersEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_SHOW_HIDDEN_SERVERS, enabled)
    }

    /**
     * Groups folded on the node page's flat list. Kept here rather than in the composition so a
     * fold survives leaving the tab, and so "fold all" can write the whole set at once.
     */
    fun collapsedGroupIds(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(PREF_COLLAPSED_GROUP_IDS)?.toSet() ?: emptySet()
    }

    /**
     * True once the node page has written its fold state at least once. Until then the page opens
     * with every group folded, which is a default rather than a stored choice, so it must not
     * swallow the user's own fold state later on.
     */
    fun hasCollapsedGroupState(): Boolean {
        return MmkvManager.decodeSettingsBool(PREF_COLLAPSED_GROUP_STATE_SET, false)
    }

    fun markCollapsedGroupState() {
        MmkvManager.encodeSettings(PREF_COLLAPSED_GROUP_STATE_SET, true)
    }

    fun setGroupCollapsed(groupId: String, collapsed: Boolean) {
        if (groupId.isBlank()) return
        val current = collapsedGroupIds().toMutableSet()
        if (collapsed) current.add(groupId) else current.remove(groupId)
        MmkvManager.encodeSettings(PREF_COLLAPSED_GROUP_IDS, current)
    }

    fun setCollapsedGroupIds(groupIds: Set<String>) {
        MmkvManager.encodeSettings(PREF_COLLAPSED_GROUP_IDS, groupIds.toMutableSet())
    }

    /** Regions the managed mode keeps as policy groups; see [PREF_MANAGED_REGIONS]. */
    fun managedRegions(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(PREF_MANAGED_REGIONS)?.toSet() ?: emptySet()
    }

    fun setManagedRegions(regions: Set<String>) {
        MmkvManager.encodeSettings(PREF_MANAGED_REGIONS, regions.toMutableSet())
    }

    /** Services whose traffic the managed mode routes on its own. */
    fun managedServices(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(PREF_MANAGED_SERVICES)?.toSet() ?: emptySet()
    }

    fun setManagedServices(ids: Set<String>) {
        MmkvManager.encodeSettings(PREF_MANAGED_SERVICES, ids.toMutableSet())
    }

    /** The outbound the managed service rules point at; empty means the selected proxy. */
    fun managedServiceTarget(): String {
        return MmkvManager.decodeSettingsString(PREF_MANAGED_SERVICE_TARGET).orEmpty()
    }

    fun setManagedServiceTarget(tag: String) {
        MmkvManager.encodeSettings(PREF_MANAGED_SERVICE_TARGET, tag)
    }

    fun isManagedQuicBlockEnabled(): Boolean {
        return MmkvManager.decodeSettingsBool(PREF_MANAGED_QUIC_BLOCK, false)
    }

    fun setManagedQuicBlockEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(PREF_MANAGED_QUIC_BLOCK, enabled)
    }

    /**
     * Groups the user removed from the node page. The group and its servers stay stored, they are
     * only left out of the list, so hiding is reversible without touching subscriptions.
     */
    fun hiddenGroupIds(): Set<String> {
        return MmkvManager.decodeSettingsStringSet(AppConfig.PREF_HIDDEN_GROUP_IDS)?.toSet() ?: emptySet()
    }

    fun setGroupHidden(groupId: String, hidden: Boolean) {
        if (groupId.isBlank()) return
        val current = hiddenGroupIds().toMutableSet()
        if (hidden) current.add(groupId) else current.remove(groupId)
        MmkvManager.encodeSettings(AppConfig.PREF_HIDDEN_GROUP_IDS, current)
    }

    //endregion

    /**
     * Check if routing rulesets bypass LAN.
     * @return True if bypassing LAN, false otherwise.
     */
    fun routingRulesetsBypassLan(): Boolean {
        val vpnBypassLan = MmkvManager.decodeSettingsString(AppConfig.PREF_VPN_BYPASS_LAN, AppConfig.DEFAULT_VPN_BYPASS_LAN)
        if (vpnBypassLan == "1") {
            return true
        } else if (vpnBypassLan == "2") {
            return false
        }

        val guid = MmkvManager.getSelectServer() ?: return false
        val config = decodeServerConfig(guid) ?: return false
        if (config.configType == EConfigType.CUSTOM) {
            val raw = MmkvManager.decodeServerRaw(guid) ?: return false
            val v2rayConfig = JsonUtil.fromJsonSafe(raw, V2rayConfig::class.java)
            val exist = v2rayConfig?.routing?.rules?.filter { it.outboundTag == TAG_DIRECT }?.any {
                it.domain?.contains(GEOSITE_PRIVATE) == true || it.ip?.contains(GEOIP_PRIVATE) == true
            }
            return exist == true
        }

        val rulesetItems = MmkvManager.decodeRoutingRulesets()
        val exist = rulesetItems?.filter { it.enabled && it.outboundTag == TAG_DIRECT }?.any {
            it.domain?.contains(GEOSITE_PRIVATE) == true || it.ip?.contains(GEOIP_PRIVATE) == true
        }
        return exist == true
    }

    /**
     * Get server via remarks.
     * @param remarks The remarks of the server.
     * @return The ProfileItem.
     */
    fun getProfileEntryViaRemarks(remarks: String?): ProfileEntry? {
        if (remarks.isNullOrEmpty()) {
            return null
        }
        val serverList = decodeAllServerList()
        return serverList
            .mapNotNull { guid -> decodeServerConfig(guid)?.let { ProfileEntry(guid, it) } }
            .firstOrNull { it.profile.remarks == remarks }
    }

    /**
     * Collects non-empty profile remarks while excluding specific config types.
     */
    fun getProfileRemarks(excludeConfigTypes: Set<EConfigType> = setOf(EConfigType.CUSTOM)): List<String> {
        return decodeAllServerList()
            .asSequence()
            .mapNotNull { guid -> decodeServerConfig(guid) }
            .filter { profile -> profile.configType !in excludeConfigTypes }
            .map { it.remarks.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
    }

    /**
     * Removes the subscription.
     * If there are no remaining subscriptions,
     * it creates a new default subscription to ensure that ungroup
     **/
    fun removeSubscriptionWithDefault(subid: String) {
        SubscriptionUpdater.cancelOne(subId = subid)
        // Remove the subscription
        removeSubscription(subid)

        // The default subscription only exists to carry profiles that belong to no group. Creating
        // it unconditionally left an empty "Default" profile behind, which reads as a broken
        // subscription on the subscriptions page and as an empty group on the nodes page.
        if (MmkvManager.decodeServerList(DEFAULT_SUBSCRIPTION_ID).isEmpty()) {
            return
        }
        val subsList2 = decodeSubsList()
        if (subsList2.isNotEmpty()) {
            return
        }

        val defaultSub = SubscriptionItem(
            remarks = "Default",
        )
        encodeSubscription(DEFAULT_SUBSCRIPTION_ID, defaultSub)
    }

    /**
     * Get the SOCKS port.
     * @return The SOCKS port.
     */
    fun getSocksPort(): Int {
        val port =
            if (IsDynamicSocksPort()) {
                val savedPort = MmkvManager.decodeSettingsInt(AppConfig.PREF_RUNTIME_SOCKS_PORT, 0)
                if (savedPort in 10000..65535) savedPort else refreshRuntimeSocksPort()
            } else {
                Utils.parseInt(MmkvManager.decodeSettingsString(AppConfig.PREF_SOCKS_PORT), AppConfig.PORT_SOCKS.toInt())
            }
        return port ?: AppConfig.PORT_SOCKS.toInt()
    }

    @Synchronized
    fun refreshRuntimeSocksPort(): Int? {
        if (IsDynamicSocksPort()) {
            val newPort = generateRandomSocksPort()
            MmkvManager.encodeSettings(AppConfig.PREF_RUNTIME_SOCKS_PORT, newPort)
            return newPort
        }
        return null
    }

    fun getSocksUsername(): String? {
        return MmkvManager.decodeSettingsString(AppConfig.PREF_SOCKS_USERNAME)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun getSocksPassword(): String? {
        return MmkvManager.decodeSettingsString(AppConfig.PREF_SOCKS_PASSWORD)?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Get the HTTP port.
     * @return The HTTP port.
     */
    fun getHttpPort(): Int {
        return getSocksPort() + if (Utils.isXray()) 0 else 1
    }

    private fun IsDynamicSocksPort(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_SOCKS_PORT, false)
    }

    private fun generateRandomSocksPort(): Int {
        return Random.nextInt(10000, 65535)
    }

    /**
     * Initialize assets.
     * @param context The application context.
     * @param assets The AssetManager.
     */
    fun initAssets(context: Context, assets: AssetManager) {
        val extFolder = Utils.userAssetPath(context)

        try {
            val geo = arrayOf(AppConfig.GEOSITE_DAT, AppConfig.GEOIP_DAT, AppConfig.GEOIP_ONLY_CN_PRIVATE_DAT)
            assets.list("")
                ?.filter { geo.contains(it) }
                ?.filter { !File(extFolder, it).exists() }
                ?.forEach {
                    val target = File(extFolder, it)
                    assets.open(it).use { input ->
                        FileOutputStream(target).use { output ->
                            input.copyTo(output)
                        }
                    }
                    LogUtil.i(AppConfig.TAG, "Copied from apk assets folder to ${target.absolutePath}")
                }
        } catch (e: Exception) {
            LogUtil.e(ANG_PACKAGE, "asset copy failed", e)
        }
    }

    /**
     * Get domestic DNS servers from preference.
     * @return A list of domestic DNS servers.
     */
    fun getDomesticDnsServers(): List<String> {
        val domesticDns =
            MmkvManager.decodeSettingsString(AppConfig.PREF_DOMESTIC_DNS) ?: AppConfig.DNS_DIRECT
        val ret = parseDnsServers(domesticDns) { Utils.isPureIpAddress(it) || Utils.isCoreDNSAddress(it) }
        if (ret.isEmpty()) {
            return listOf(AppConfig.DNS_DIRECT)
        }
        return ret
    }

    /**
     * Get remote DNS servers from preference.
     * @return A list of remote DNS servers.
     */
    fun getRemoteDnsServers(): List<String> {
        val remoteDns =
            MmkvManager.decodeSettingsString(AppConfig.PREF_REMOTE_DNS) ?: AppConfig.DNS_PROXY
        val ret = parseDnsServers(remoteDns) { Utils.isPureIpAddress(it) || Utils.isCoreDNSAddress(it) }
        if (ret.isEmpty()) {
            return listOf(AppConfig.DNS_PROXY)
        }
        return ret
    }

    /**
     * Get VPN DNS servers from preference.
     * @return A list of VPN DNS servers.
     */
    fun getVpnDnsServers(): List<String> {
        val vpnDns = MmkvManager.decodeSettingsString(AppConfig.PREF_VPN_DNS) ?: AppConfig.DNS_VPN
        return parseDnsServers(vpnDns) { Utils.isPureIpAddress(it) }
    }

    /**
     * Splits a comma-separated DNS preference into trimmed, valid entries.
     *
     * Users commonly type "1.1.1.1, 8.8.8.8"; without trimming, every entry after the first
     * keeps its leading space and is silently rejected by the address validators.
     *
     * @param raw The raw preference value.
     * @param isValid Predicate applied to each trimmed, non-empty entry.
     * @return The valid entries in their original order.
     */
    internal fun parseDnsServers(raw: String, isValid: (String) -> Boolean): List<String> {
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() && isValid(it) }
    }

    /**
     * Get delay test URL.
     * @param second Whether to use the second URL.
     * @return The delay test URL.
     */
    fun getDelayTestUrl(second: Boolean = false): String {
        return if (second) {
            AppConfig.DELAY_TEST_URL2
        } else {
            MmkvManager.decodeSettingsString(AppConfig.PREF_DELAY_TEST_URL)
                ?.takeIf { it.isNotBlank() }
                ?: AppConfig.DELAY_TEST_URL
        }
    }

    /** Current probe file selection, falling back when the stored target is empty or invalid. */
    fun getSpeedTestUrl(): String {
        return MmkvManager.decodeSettingsString(AppConfig.PREF_SPEED_TEST_URL)
            ?.takeIf { it in AppConfig.SPEED_TEST_URLS }
            ?: AppConfig.PROBE_SPEED_URL
    }

    /**
     * Get real ping concurrency.
     * @return The number of concurrent real-ping tests (clamped to 1..64).
     */
    fun getRealPingConcurrency(): Int {
        val value = MmkvManager.decodeSettingsString(AppConfig.PREF_REAL_PING_CONCURRENCY)?.toIntOrNull() ?: 16
        return value.coerceIn(1, 128)
    }

    /**
     * Retrieves the currently selected VPN interface address configuration.
     * This method reads the user's preference for VPN interface addressing and returns
     * the corresponding configuration containing IPv4 and IPv6 addresses.
     *
     * @return The selected VpnInterfaceAddressConfig instance, or the default configuration
     *         if no valid selection is found or if the stored index is invalid.
     */
    fun getCurrentVpnInterfaceAddressConfig(): VpnInterfaceAddressConfig {
        val selectedIndex = MmkvManager.decodeSettingsString(AppConfig.PREF_VPN_INTERFACE_ADDRESS_CONFIG_INDEX, "0")?.toInt()
        return VpnInterfaceAddressConfig.getConfigByIndex(selectedIndex ?: 0)
    }

    /**
     * Get the VPN MTU from settings, defaulting to AppConfig.VPN_MTU.
     */
    fun getVpnMtu(): Int {
        return Utils.parseInt(MmkvManager.decodeSettingsString(AppConfig.PREF_VPN_MTU), AppConfig.VPN_MTU)
    }

    /**
     * Check if HEV TUN is being used.
     * @return True if HEV TUN is used, false otherwise.
     */
    /** Whether Android may restore the app UI and core service after an unexpected process end. */
    fun isKernelAutoRestoreEnabled(): Boolean =
        MmkvManager.decodeSettingsBool(AppConfig.PREF_KERNEL_AUTO_RESTORE, true)

    /**
     * Whether the HEV tun2socks library owns the tunnel instead of the Xray tun inbound.
     *
     * Off unless the user turns it on. HEV loads `libhev-socks5-tunnel.so` from a JNI class
     * initializer, and a missing or unloadable copy fails the whole VPN start with an
     * `UnsatisfiedLinkError` that no start-path handler can report, so a fresh install has to
     * come up on the Xray tun inbound, which needs no extra native library.
     */
    fun isUsingHevTun(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_USE_HEV_TUNNEL, false)
    }

    /**
     * Check if VPN mode is enabled.
     * @return True if VPN mode is enabled, false otherwise.
     */
    fun isVpnMode(): Boolean {
        val mode = MmkvManager.decodeSettingsString(AppConfig.PREF_MODE)
        return mode == null || mode == VPN
    }

    /**
     * Check if a root (system-wide) run mode is selected.
     */
    fun isRootMode(): Boolean {
        return MmkvManager.decodeSettingsBool(AppConfig.PREF_ROOT_MODE_ENABLE, false)
    }

    /**
     *  Check if process routing can be used.
     */
    fun canUseProcessRouting(): Boolean {
        // Android 10+
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return false
        }

        // Must xray tun
        if (isUsingHevTun()) {
            return false
        }

        // Must have route only enabled
        if (MmkvManager.decodeSettingsBool(AppConfig.PREF_ROUTE_ONLY_ENABLED, false) == false) {
            return false
        }

        return true
    }

    /**
     * Ensure default settings are present in MMKV.
     */
    private fun ensureDefaultSettings() {
        // Write defaults in the exact order requested by the user
        ensureDefaultValue(AppConfig.PREF_MODE, VPN)
        ensureDefaultValue(AppConfig.PREF_VPN_DNS, AppConfig.DNS_VPN)
        ensureDefaultValue(AppConfig.PREF_VPN_MTU, AppConfig.VPN_MTU.toString())
        ensureDefaultValue(AppConfig.PREF_SOCKS_PORT, AppConfig.PORT_SOCKS)
        ensureDefaultValue(AppConfig.PREF_REMOTE_DNS, AppConfig.DNS_PROXY)
        ensureDefaultValue(AppConfig.PREF_DOMESTIC_DNS, AppConfig.DNS_DIRECT)
        ensureDefaultValue(AppConfig.PREF_DELAY_TEST_URL, AppConfig.DELAY_TEST_URL)
        ensureDefaultValue(AppConfig.PREF_SPEED_TEST_URL, AppConfig.PROBE_SPEED_URL)
        ensureDefaultValue(AppConfig.PREF_IP_API_URL, AppConfig.IP_API_URL)
        ensureDefaultValue(AppConfig.PREF_HEV_TUNNEL_RW_TIMEOUT, AppConfig.HEVTUN_RW_TIMEOUT)
        ensureDefaultValue(AppConfig.PREF_MUX_CONCURRENCY, "8")
        ensureDefaultValue(AppConfig.PREF_MUX_XUDP_CONCURRENCY, AppConfig.DEFAULT_MUX_XUDP_CONCURRENCY)
        ensureDefaultValue(AppConfig.PREF_FRAGMENT_LENGTH, "50-100")
        ensureDefaultValue(AppConfig.PREF_FRAGMENT_INTERVAL, "10-20")
        ensureDefaultValue(AppConfig.PREF_FRAGMENT_MAXSPLIT, "10")
        ensureDefaultValue(AppConfig.PREF_HYSTERIA_PORT_HOPPING_INTERVAL, "30")
        ensureDefaultValue(AppConfig.PREF_OBSERVATORY_LEAST_PING_INTERVAL, AppConfig.OBSERVATORY_LEAST_PING_INTERVAL)
        ensureDefaultValue(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_INTERVAL, AppConfig.OBSERVATORY_LEAST_LOAD_INTERVAL)
        ensureDefaultValue(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_METHOD, AppConfig.OBSERVATORY_LEAST_LOAD_METHOD)
        ensureDefaultValue(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_SAMPLING, AppConfig.OBSERVATORY_LEAST_LOAD_SAMPLING)
        ensureDefaultValue(AppConfig.PREF_OBSERVATORY_LEAST_LOAD_TIMEOUT, AppConfig.OBSERVATORY_LEAST_LOAD_TIMEOUT)
        // Written explicitly so a fresh install carries a real value instead of falling back to a
        // default at every read site: the VPN page, the TV form and the start path must agree on
        // whether HEV owns the tunnel.
        if (!MmkvManager.hasSettings(AppConfig.PREF_USE_HEV_TUNNEL)) {
            MmkvManager.encodeSettings(AppConfig.PREF_USE_HEV_TUNNEL, false)
        }
    }

    private fun ensureDefaultValue(key: String, default: String) {
        if (MmkvManager.decodeSettingsString(key).isNullOrEmpty()) {
            MmkvManager.encodeSettings(key, default)
        }
    }

    private fun migrateHysteria2PinSHA256() {
        // Check if migration has already been done
        val migrationKey = "hysteria2_pin_sha256_migrated"
        if (MmkvManager.decodeSettingsBool(migrationKey, false)) {
            return
        }

        val serverList = decodeAllServerList()

        for (guid in serverList) {
            val profile = decodeServerConfig(guid) ?: continue
            if (profile.configType != EConfigType.HYSTERIA2) {
                continue
            }
            if (profile.pinSHA256.isNullOrEmpty() || !profile.pinnedCA256.isNullOrEmpty()) {
                continue
            }
            profile.pinnedCA256 = profile.pinSHA256
            profile.pinSHA256 = null
            MmkvManager.encodeServerConfig(guid, profile)
        }

        MmkvManager.encodeSettings(migrationKey, true)
    }

    private fun migrateProxyChainProfileList() {
        // Check if migration has already been done
        val migrationKey = "proxy_chain_profile_list_migrated"
        if (MmkvManager.decodeSettingsBool(migrationKey, false)) {
            return
        }

        val serverList = decodeAllServerList()

        for (guid in serverList) {
            val profile = decodeServerConfig(guid) ?: continue
            if (profile.proxyChainProfiles.isNullOrEmpty() || !profile.proxyChainProfileList.isNullOrEmpty()) {
                continue
            }
            profile.proxyChainProfileList = profile.proxyChainProfiles
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
            profile.proxyChainProfiles = null
            MmkvManager.encodeServerConfig(guid, profile)
        }

        MmkvManager.encodeSettings(migrationKey, true)
    }

    /**
     * Migrates server list from legacy KEY_ANG_CONFIGS to subscription-based storage.
     * This method should be called once during app initialization after the storage structure change.
     * Servers are grouped by their subscriptionId into respective subscription's serverList.
     * Servers without subscription are moved to the default subscription.
     * After migration, KEY_ANG_CONFIGS is removed.
     */
    private fun migrateServerListToSubscriptions() {
        // Check if migration has already been done
        val migrationKey = "server_list_to_subscriptions_migrated"
        if (MmkvManager.decodeSettingsBool(migrationKey, false)) {
            return
        }

        // Ensure default subscription exists before migration
        ensureDefaultSubscription()

        // Read existing server list from legacy KEY_ANG_CONFIGS
        val oldJson = MmkvManager.readLegacyServerList()
        if (oldJson.isNullOrBlank()) {
            // No data to migrate, mark as done
            MmkvManager.encodeSettings(migrationKey, true)
            return
        }

        val guids = JsonUtil.fromJsonSafe(oldJson, Array<String>::class.java) ?: run {
            MmkvManager.encodeSettings(migrationKey, true)
            return
        }

        val subscriptionServerMap = mutableMapOf<String, MutableList<String>>()

        // Group servers by subscription (use default subscription for empty subscriptionId)
        guids.forEach { guid ->
            val config = decodeServerConfig(guid) ?: return@forEach
            val subId = config.subscriptionId.ifEmpty { DEFAULT_SUBSCRIPTION_ID }

            subscriptionServerMap.getOrPut(subId) { mutableListOf() }.add(guid)
        }

        // Update each subscription's serverList (including default subscription)
        subscriptionServerMap.forEach { (subId, serverGuids) ->
            MmkvManager.encodeServerList(serverGuids, subId)
        }


        // Mark migration as complete
        MmkvManager.encodeSettings(migrationKey, true)
    }

    /**
     * Ensures the default subscription exists for ungrouped servers.
     * This subscription is used internally to store servers without a subscription.
     * Made public for migration in SettingsManager.
     */
    private fun ensureDefaultSubscription() {
        // Nothing ungrouped to hold: an empty default subscription is noise on the subscriptions
        // page, so drop a stale one instead of recreating it. The check runs before the early
        // return below so a store upgraded from a version that always created it gets cleaned up.
        if (MmkvManager.decodeServerList(DEFAULT_SUBSCRIPTION_ID).isEmpty()) {
            if (decodeSubscription(DEFAULT_SUBSCRIPTION_ID) != null && decodeSubsList().size > 1) {
                removeSubscription(DEFAULT_SUBSCRIPTION_ID)
            }
            return
        }
        if (decodeSubscription(DEFAULT_SUBSCRIPTION_ID) == null) {
            val defaultSub = SubscriptionItem(
                remarks = "Default",
            )
            encodeSubscription(DEFAULT_SUBSCRIPTION_ID, defaultSub)

            // Move to the top
            val subsList = decodeSubsList()
            if (subsList.moveItem(subsList.lastIndex, 0)) {
                MmkvManager.encodeSubsList(subsList)
            }
        }
    }
}
