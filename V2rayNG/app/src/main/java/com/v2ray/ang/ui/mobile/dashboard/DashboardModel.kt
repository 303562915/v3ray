package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager

/**
 * Home dashboard cards, following FlClash's dashboard: an ordered list of cards that size
 * themselves from their content, not a grid of resizable tiles.
 */
internal enum class DashboardCard(val key: String, val titleRes: Int) {
    Start("start", R.string.dashboard_start_title),
    Profile("profile", R.string.dashboard_current_node),
    Speed("speed", R.string.dashboard_speed_title),
    Traffic("traffic", R.string.dashboard_traffic_title),
    Exit("exit", R.string.dashboard_exit_title),
    Intranet("intranet", R.string.dashboard_intranet_title),
    Memory("memory", R.string.dashboard_memory_title),
    Quick("quick", R.string.dashboard_shortcuts);

    /** FlClash keeps the card holding the start button: it has nowhere else to go. */
    val removable: Boolean get() = this != Start

    companion object {
        fun fromKey(key: String): DashboardCard? = entries.firstOrNull { it.key == key }

        /** Order a fresh install opens with. */
        val DEFAULT_ORDER: List<DashboardCard> = listOf(
            Start, Profile, Speed, Traffic, Exit, Intranet, Memory, Quick
        )
    }
}

/**
 * Reads and writes the card list.
 *
 * Only ids are persisted — never indexes — and a stored list is authoritative, so a removed card
 * stays removed. [DashboardCard.Start] is always appended when missing.
 */
internal object DashboardLayoutStore {

    /** Owned here so this feature never fights other settings keys. */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout"

    fun load(): List<DashboardCard> {
        val raw = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (raw.isNullOrBlank()) {
            return withRequired(migrateLegacy() ?: DashboardCard.DEFAULT_ORDER).also { save(it) }
        }
        return withRequired(decode(raw)).also { save(it) }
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

    /** Keeps the list usable: the card holding the start button can never be missing. */
    private fun withRequired(cards: List<DashboardCard>): List<DashboardCard> =
        if (DashboardCard.Start in cards) cards else listOf(DashboardCard.Start) + cards

    /** Earlier builds stored five card ids plus an order list; translate them once. */
    private fun migrateLegacy(): List<DashboardCard>? {
        val legacyVisible = MmkvManager.decodeSettingsString("pref_dashboard_visible_cards")
        val legacyOrder = MmkvManager.decodeSettingsString("pref_dashboard_card_order")
        if (legacyVisible.isNullOrBlank() && legacyOrder.isNullOrBlank()) return null

        val legacyToCard = mapOf(
            "connection" to DashboardCard.Start,
            "exit" to DashboardCard.Exit,
            "speed" to DashboardCard.Speed,
            "memory" to DashboardCard.Memory,
            "shortcuts" to DashboardCard.Quick,
        )
        val visible = legacyVisible
            ?.split(',')
            ?.mapNotNull { legacyToCard[it.trim()] }
            ?.toSet()
        val order = legacyOrder
            ?.split(',')
            ?.mapNotNull { legacyToCard[it.trim()] }
            .orEmpty()
        val base = if (order.isEmpty()) DashboardCard.DEFAULT_ORDER else order
        val kept = base.filter { visible == null || it in visible }
        return kept + DashboardCard.entries.filter { it !in kept }
    }
}

/**
 * Metrics measured from FlClash's dashboard sources:
 * - mobile card padding 20 × 18, corner radius 34 (`widgets/card.dart:15-32`)
 * - card gap 8 on mobile (`common/layout.dart:73-78`)
 * - the mobile column is centred and capped at 560 dp (`views/dashboard/layout.dart:9-15`)
 */
internal object DashboardMetrics {
    const val CARD_PADDING_H = 20
    const val CARD_PADDING_V = 18
    const val CARD_RADIUS = 34
    const val CARD_GAP = 8
    const val MAX_COLUMN_WIDTH = 560
    const val MIN_SIDE_PADDING = 16
}
