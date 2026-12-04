package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager

/**
 * Home dashboard cards, following FlClash's dashboard: a plain ordered list of cards with fixed
 * heights instead of a grid of resizable tiles.
 *
 * [heightDp] is the card's height on a phone; it is what keeps the page's rhythm steady while the
 * numbers inside change every second.
 */
internal enum class DashboardCard(val key: String, val titleRes: Int, val heightDp: Int) {
    Start("start", R.string.dashboard_start_title, 176),
    Profile("profile", R.string.dashboard_current_node, 120),
    Speed("speed", R.string.dashboard_speed_title, 152),
    Traffic("traffic", R.string.dashboard_traffic_title, 152),
    Exit("exit", R.string.dashboard_exit_title, 120),
    Intranet("intranet", R.string.dashboard_intranet_title, 104),
    Memory("memory", R.string.dashboard_memory_title, 104),
    Quick("quick", R.string.dashboard_shortcuts, 152);

    /** FlClash never lets the connection card be removed: it is the page's one action. */
    val deletable: Boolean get() = this != Start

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
 * Only ids are persisted — never indexes — and the stored list is authoritative once written, so a
 * removed card stays removed. The connection card is always present, matching FlClash's rule.
 */
internal object DashboardLayoutStore {

    /** Owned here so this feature never fights other settings keys. */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout"

    fun load(): List<DashboardCard> {
        val raw = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (raw.isNullOrBlank()) {
            return (migrateLegacy() ?: DashboardCard.DEFAULT_ORDER).also { save(it) }
        }
        return withRequired(decode(raw)).also { save(it) }
    }

    fun save(cards: List<DashboardCard>) {
        val value = withRequired(cards).joinToString(",") { it.key }
        MmkvManager.encodeSettings(PREF_DASHBOARD_LAYOUT, value)
    }

    /**
     * Parses "key" or the older "key:sizeName" form; unknown ids are dropped and duplicate ids are
     * collapsed, so one bad entry can never blank the page.
     */
    private fun decode(raw: String): List<DashboardCard> {
        val known = raw.split(',')
            .mapNotNull { entry -> DashboardCard.fromKey(entry.substringBefore(':').trim()) }
            .distinct()
        val missing = DashboardCard.entries.filter { it !in known }
        return known + missing
    }

    /** Keeps the list usable: the connection card can never be missing. */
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

/** Card spacing and page padding, taken from FlClash's mobile dashboard metrics. */
internal object DashboardMetrics {
    const val SPACING_DP = 12
    const val PAGE_PADDING_DP = 16
}
