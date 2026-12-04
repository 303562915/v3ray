package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.R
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
    Speed("speed", R.string.dashboard_speed_title),
    Groups("groups", R.string.dashboard_groups_title),
    Memory("memory", R.string.dashboard_memory_title),
    Intranet("intranet", R.string.dashboard_intranet_title),
    Quick("quick", R.string.dashboard_shortcuts);

    /** FlClash keeps the card holding the start button: it has nowhere else to go. */
    val removable: Boolean get() = this != Status

    companion object {
        fun fromKey(key: String): DashboardCard? = entries.firstOrNull { it.key == key }

        /**
         * Order a fresh install opens with: status, the group switcher, memory and the shortcut
         * row. The group card is on the first screen the way Bettbox opens on its profile card —
         * the home page has to show which group/node is live and let it be changed in place.
         * Speed and the local address stay one tap away in the editor.
         */
        val DEFAULT_ORDER: List<DashboardCard> = listOf(Status, Groups, Memory, Quick)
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
     * Bumped when the shipped default changed to status/group/memory/shortcuts. The v2 key is read
     * next, so a page someone arranged themselves under the previous build is kept exactly as it
     * is and only an untouched default (or a fresh install) picks up the new order.
     */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout_v3"

    /** The previous key; read once so this bump never rewrites a personalised page. */
    private const val PREF_DASHBOARD_LAYOUT_V2 = "pref_dashboard_layout_v2"

    /** The order v2 shipped. An install still on it has not arranged anything, so it may upgrade. */
    private val LEGACY_DEFAULT_ORDER =
        listOf(DashboardCard.Status, DashboardCard.Memory, DashboardCard.Quick)

    fun load(): List<DashboardCard> {
        val current = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (!current.isNullOrBlank()) {
            return withRequired(decode(current)).also { save(it) }
        }
        val previous = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT_V2)
        if (!previous.isNullOrBlank()) {
            val decoded = withRequired(decode(previous))
            // Saving happens on every load, so the v2 key always exists — comparing it with the v2
            // default is what separates "never touched it" from "arranged my own page".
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
            "groups" to DashboardCard.Groups,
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
    const val CARD_GAP = 8
    const val MAX_COLUMN_WIDTH = 560
    const val MIN_SIDE_PADDING = 16
}
