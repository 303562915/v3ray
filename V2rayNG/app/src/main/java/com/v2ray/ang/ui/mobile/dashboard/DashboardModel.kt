package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardGroupEntry
import com.v2ray.ang.handler.MmkvManager

/**
 * Home dashboard cards, following FlClash's dashboard: an ordered list of cards that size
 * themselves from their content, not a grid of resizable tiles.
 *
 * The subscription card FlClash ships is deliberately absent: a subscription is what the policy
 * groups are built from, so the home page shows the groups and leaves configuration to its own tab.
 */
internal enum class DashboardCard(val key: String, val titleRes: Int) {
    Status("status", R.string.dashboard_state_title),
    Topology("topology", R.string.dashboard_topology_title),
    Speed("speed", R.string.dashboard_speed_title),
    Memory("memory", R.string.dashboard_memory_title),
    Intranet("intranet", R.string.dashboard_intranet_title),
    Quick("quick", R.string.dashboard_shortcuts);

    /** FlClash keeps the card holding the start button: it has nowhere else to go. */
    val removable: Boolean get() = this != Status

    companion object {
        fun fromKey(key: String): DashboardCard? = entries.firstOrNull { it.key == key }

        /**
         * Order a fresh install opens with: the status card and the routing map under it. Memory
         * and the shortcut row ship off the page: both are read occasionally at best, and the
         * shortcut row only duplicates what the tabs already offer.
         *
         * The policy-group picker is not a card of its own — the status card carries it as one
         * tappable line, which is how Bettbox keeps the dashboard to a single "what am I on"
         * surface.
         */
        val DEFAULT_ORDER: List<DashboardCard> = listOf(Status, Topology)
    }
}

/**
 * Reads and writes the card list.
 *
 * Only ids are persisted — never indexes — and a stored list is authoritative, so a removed card
 * stays removed. [DashboardCard.Status] is always present.
 */
internal object DashboardLayoutStore {

    /**
     * Owned here so this feature never fights other settings keys.
     *
     * Bumped when the shipped default changed to status/topology. Each older key is read next, so a
     * page someone arranged themselves under a previous build is kept exactly as it is and only an
     * untouched default (or a fresh install) picks up the new order.
     */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout_v4"

    /** The previous key; read once so this bump never rewrites a personalised page. */
    private const val PREF_DASHBOARD_LAYOUT_V3 = "pref_dashboard_layout_v3"

    /** The key before that, still read for installs that skipped a release. */
    private const val PREF_DASHBOARD_LAYOUT_V2 = "pref_dashboard_layout_v2"

    /** The order v3 (and v2) shipped. An install still on it has not arranged anything. */
    private val LEGACY_DEFAULT_ORDER =
        listOf(DashboardCard.Status, DashboardCard.Memory, DashboardCard.Quick)

    fun load(): List<DashboardCard> {
        val current = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (!current.isNullOrBlank()) {
            return withRequired(decode(current)).also { save(it) }
        }
        // Saving happens on every load, so the previous keys always exist — comparing one with the
        // default it shipped is what separates "never touched it" from "arranged my own page".
        for (key in listOf(PREF_DASHBOARD_LAYOUT_V3, PREF_DASHBOARD_LAYOUT_V2)) {
            val previous = MmkvManager.decodeSettingsString(key)
            if (previous.isNullOrBlank()) continue
            val decoded = withRequired(decode(previous))
            val upgraded = if (decoded == LEGACY_DEFAULT_ORDER) DashboardCard.DEFAULT_ORDER else decoded
            return withRequired(upgraded).also { save(it) }
        }
        return withRequired(migrateLegacy() ?: DashboardCard.DEFAULT_ORDER).also { save(it) }
    }

    fun save(cards: List<DashboardCard>) {
        val value = withRequired(cards).joinToString(",") { it.key }
        MmkvManager.encodeSettings(PREF_DASHBOARD_LAYOUT, value)
    }

    /**
     * Parses "key" or the older "key:sizeName" form; unknown ids are dropped and duplicates are
     * collapsed, so one bad entry can never blank the page.
     */
    private fun decode(raw: String): List<DashboardCard> =
        raw.split(',')
            .mapNotNull { entry -> DashboardCard.fromKey(entry.substringBefore(':').trim()) }
            .distinct()

    private fun withRequired(cards: List<DashboardCard>): List<DashboardCard> =
        if (DashboardCard.Status in cards) cards else listOf(DashboardCard.Status) + cards

    /**
     * The two keys the very first dashboard build used. They are only read when the current key is
     * empty, and the previous combined key is deliberately not read: it holds the old default that
     * this release replaced.
     */
    private fun migrateLegacy(): List<DashboardCard>? {
        val legacyVisible = MmkvManager.decodeSettingsString("pref_dashboard_visible_cards")
        val legacyOrder = MmkvManager.decodeSettingsString("pref_dashboard_card_order")
        if (legacyVisible.isNullOrBlank() && legacyOrder.isNullOrBlank()) {
            return null
        }

        val legacyToCard = mapOf(
            "connection" to DashboardCard.Status,
            "start" to DashboardCard.Status,
            "exit" to DashboardCard.Status,
            "speed" to DashboardCard.Speed,
            "memory" to DashboardCard.Memory,
            "intranet" to DashboardCard.Intranet,
            "shortcuts" to DashboardCard.Quick,
            "quick" to DashboardCard.Quick,
        )
        val source = legacyOrder ?: legacyVisible
        val mapped = source
            .orEmpty()
            .split(',')
            .mapNotNull { legacyToCard[it.substringBefore(':').trim()] }
            .distinct()
        // Whatever those old keys held, they predate the arranged default, so an empty result falls
        // back to the current default instead of turning every card back on.
        return if (mapped.isEmpty()) DashboardCard.DEFAULT_ORDER else mapped
    }
}

/**
 * Metrics measured from FlClash's dashboard sources:
 * - mobile card padding 20 × 18, corner radius 34 (`widgets/card.dart:15-32`)
 * - card gap 8 on mobile (`common/layout.dart:73-78`)
 * - the mobile column is centred and capped at 560 dp (`views/dashboard/layout.dart:9-15`)
 * - inner blocks are 20 dp rounded panels, chips are full capsules (`widgets/card.dart:402-443`)
 */
internal object DashboardMetrics {
    const val CARD_PADDING_H = 20
    const val CARD_PADDING_V = 18
    const val CARD_RADIUS = 34
    const val BLOCK_RADIUS = 20
    /** FlClash's mobile inner tile (speed pair, group badges) uses 22 dp. */
    const val TILE_RADIUS = 22
    const val CARD_GAP = 6
    const val MAX_COLUMN_WIDTH = 560
    const val MIN_SIDE_PADDING = 16
}

/**
 * Visual groups of routing policies on the dashboard topology card. Only policy ids are stored, so
 * a policy removed elsewhere simply drops out of its group on the next load.
 */
internal object TopologyGroupStore {
    private const val PREF_TOPOLOGY_GROUPS = "pref_topology_groups"

    fun load(): List<List<String>> =
        decodeTopologyGroups(MmkvManager.decodeSettingsString(PREF_TOPOLOGY_GROUPS))

    fun save(groups: List<List<String>>) {
        MmkvManager.encodeSettings(PREF_TOPOLOGY_GROUPS, encodeTopologyGroups(groups))
    }
}

internal fun encodeTopologyGroups(groups: List<List<String>>): String =
    groups.map { group -> group.distinct() }
        .filter { it.size >= 2 }
        .joinToString(";") { it.joinToString(",") }

internal fun decodeTopologyGroups(raw: String?): List<List<String>> {
    if (raw.isNullOrBlank()) return emptyList()
    val seen = mutableSetOf<String>()
    return raw.split(';').mapNotNull { part ->
        val ids = part.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { seen.add(it) }
        ids.takeIf { it.size >= 2 }
    }
}

/** Merges two left-column items into one group, dropping any previous group they belonged to. */
internal fun mergeTopologyGroups(
    groups: List<List<String>>,
    from: Collection<String>,
    into: Collection<String>,
): List<List<String>> {
    val ids = (from + into).distinct()
    if (ids.size < 2) return groups
    val remaining = groups.filter { group -> group.none { it in ids } }
    return remaining + listOf(ids)
}

/** Takes one policy out of its group; a group left with fewer than two members dissolves. */
internal fun removeFromTopologyGroups(
    groups: List<List<String>>,
    policyId: String,
): List<List<String>> = groups.mapNotNull { group ->
    if (policyId !in group) {
        group
    } else {
        group.filterNot { it == policyId }.takeIf { it.size >= 2 }
    }
}

/**
 * Maps a topology outbound tag back to its policy group without treating builtin outbounds as
 * groups. Policy-group outbounds use the group's remarks as their tag; exact id matching comes
 * first for callers that already have an id.
 */
internal fun topologyPolicyGroup(
    tag: String,
    groups: List<DashboardGroupEntry>,
): DashboardGroupEntry? {
    if (tag.isBlank() || tag in AppConfig.BUILTIN_OUTBOUND_TAGS) return null
    return groups.firstOrNull { it.id == tag }
        ?: groups.firstOrNull { it.name == tag }
}
