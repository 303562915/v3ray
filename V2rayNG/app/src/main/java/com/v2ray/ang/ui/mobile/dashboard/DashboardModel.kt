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
         * Order a fresh install opens with: status, memory and the shortcut row — the three cards
         * that answer "is it on, how much is it using, what can I do". Speed, groups and the local
         * address are one tap away in the editor.
         */
        val DEFAULT_ORDER: List<DashboardCard> = listOf(Status, Memory, Quick)

        /**
         * Card lists earlier builds shipped as their default. A stored layout equal to one of them
         * is replaced by [DEFAULT_ORDER], so an untouched install follows the new default; a layout
         * the user actually arranged never matches and is left alone.
         */
        private val SUPERSEDED_DEFAULTS: Set<String> = setOf(
            "status,speed,groups,memory,intranet,quick",
            "status,speed,groups,memory,intranet",
            "status,speed,groups,memory",
            "status,speed,profile,groups,memory,intranet",
        )

        internal fun isSupersededDefault(cards: List<DashboardCard>): Boolean =
            cards.joinToString(",") { it.key } in SUPERSEDED_DEFAULTS
    }
}

/**
 * Reads and writes the card list.
 *
 * Only ids are persisted — never indexes — and a stored list is authoritative, so a removed card
 * stays removed. [DashboardCard.Status] is always present.
 */
internal object DashboardLayoutStore {

    /** Owned here so this feature never fights other settings keys. */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout"

    fun load(): List<DashboardCard> {
        val raw = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (raw.isNullOrBlank()) {
            return withRequired(migrateLegacy() ?: DashboardCard.DEFAULT_ORDER).also { save(it) }
        }
        val stored = decode(raw)
        // A layout nobody arranged is still one of the old defaults; follow the new one instead.
        val cards = if (DashboardCard.isSupersededDefault(stored)) DashboardCard.DEFAULT_ORDER
        else stored
        return withRequired(cards).also { save(it) }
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

    /** Earlier builds stored other card ids plus an order list; translate them once. */
    private fun migrateLegacy(): List<DashboardCard>? {
        val legacyVisible = MmkvManager.decodeSettingsString("pref_dashboard_visible_cards")
        val legacyOrder = MmkvManager.decodeSettingsString("pref_dashboard_card_order")
        val legacyLayout = MmkvManager.decodeSettingsString("pref_dashboard_layout")
        if (legacyVisible.isNullOrBlank() && legacyOrder.isNullOrBlank() && legacyLayout.isNullOrBlank()) {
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
        val source = legacyLayout ?: legacyOrder ?: legacyVisible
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
