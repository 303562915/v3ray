package com.v2ray.ang.ui.mobile.dashboard

import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager

/**
 * Tile footprint, mirroring Bettbox's `DashboardTileSize`: [cross] is how many of the two visual
 * columns the tile takes, [rows] how many unit rows it spans.
 */
internal enum class TileSize(val cross: Int, val rows: Int) {
    Small(1, 1),
    Wide(2, 1),
    Tall(1, 2),
    Large(2, 2);

    companion object {
        fun fromName(name: String?): TileSize? = entries.firstOrNull { it.name.equals(name, true) }
    }
}

/**
 * The home dashboard's widgets, cut down to what a v2ray client can actually fill with data.
 *
 * [sizes] is the cycle order used when the tile is tapped in edit mode, exactly like Bettbox's
 * per-family size list; [nativeSize] is the size used when no override is stored.
 */
internal enum class DashboardWidget(
    val key: String,
    val titleRes: Int,
    val sizes: List<TileSize>,
) {
    Start("start", R.string.dashboard_start_title, listOf(TileSize.Small, TileSize.Wide, TileSize.Tall)),
    Profile("profile", R.string.dashboard_current_node, listOf(TileSize.Wide, TileSize.Large, TileSize.Tall)),
    Speed("speed", R.string.dashboard_speed_title, listOf(TileSize.Small, TileSize.Wide, TileSize.Tall, TileSize.Large)),
    Traffic("traffic", R.string.dashboard_traffic_title, listOf(TileSize.Tall, TileSize.Wide)),
    Exit("exit", R.string.dashboard_exit_title, listOf(TileSize.Small, TileSize.Wide, TileSize.Tall)),
    Intranet("intranet", R.string.dashboard_intranet_title, listOf(TileSize.Small, TileSize.Wide)),
    Memory("memory", R.string.dashboard_memory_title, listOf(TileSize.Small, TileSize.Wide)),
    Quick("quick", R.string.dashboard_shortcuts, listOf(TileSize.Wide, TileSize.Tall));

    val nativeSize: TileSize get() = sizes.first()

    /** Next footprint in the family's cycle, wrapping around. */
    fun nextSize(current: TileSize): TileSize {
        val index = sizes.indexOf(current)
        return if (index < 0) sizes.first() else sizes[(index + 1) % sizes.size]
    }

    companion object {
        fun fromKey(key: String): DashboardWidget? = entries.firstOrNull { it.key == key }

        /** Layout a fresh install opens with, in display order. */
        val DEFAULT_ORDER: List<DashboardWidget> = listOf(
            Start, Profile, Speed, Traffic, Exit, Intranet, Memory, Quick
        )
    }
}

/** One placed tile: which widget, at which footprint. */
internal data class DashboardTile(val widget: DashboardWidget, val size: TileSize)

/**
 * Reads and writes the dashboard layout.
 *
 * Only ids and size names are persisted — never pixels or indexes — and every read path falls back
 * to defaults, so one corrupt field can never leave the page empty.
 */
internal object DashboardLayoutStore {

    /** Where the layout lives; owned by this feature so it never fights other settings keys. */
    private const val PREF_DASHBOARD_LAYOUT = "pref_dashboard_layout"

    fun load(): List<DashboardTile> {
        val raw = MmkvManager.decodeSettingsString(PREF_DASHBOARD_LAYOUT)
        if (!raw.isNullOrBlank()) return decode(raw).ifEmpty { defaults() }
        return migrateLegacy().ifEmpty { defaults() }
    }

    fun save(tiles: List<DashboardTile>) {
        MmkvManager.encodeSettings(PREF_DASHBOARD_LAYOUT, encode(tiles))
    }

    private fun defaults(): List<DashboardTile> =
        DashboardWidget.DEFAULT_ORDER.map { DashboardTile(it, it.nativeSize) }

    private fun decode(raw: String): List<DashboardTile> {
        val tiles = raw.split(',')
            .mapNotNull { entry ->
                val parts = entry.split(':')
                val widget = DashboardWidget.fromKey(parts.getOrNull(0)?.trim().orEmpty())
                    ?: return@mapNotNull null
                val size = TileSize.fromName(parts.getOrNull(1)?.trim())
                    ?.takeIf { it in widget.sizes }
                    ?: widget.nativeSize
                DashboardTile(widget, size)
            }
            .distinctBy { it.widget }
        // Widgets added by a newer build are appended instead of being lost.
        val missing = DashboardWidget.entries.filter { widget -> tiles.none { it.widget == widget } }
        return tiles + missing.map { DashboardTile(it, it.nativeSize) }
    }

    private fun encode(tiles: List<DashboardTile>): String =
        tiles.joinToString(",") { "${it.widget.key}:${it.size.name.lowercase()}" }

    /** Old builds stored "visible card ids" + an order list; translate them once. */
    private fun migrateLegacy(): List<DashboardTile> {
        val legacyOrder = MmkvManager.decodeSettingsString(AppConfig.PREF_DASHBOARD_CARD_ORDER)
        val legacyVisible = MmkvManager.decodeSettingsString(AppConfig.PREF_DASHBOARD_VISIBLE_CARDS)
        if (legacyOrder.isNullOrBlank() && legacyVisible.isNullOrBlank()) return emptyList()

        val legacyToWidget = mapOf(
            "connection" to DashboardWidget.Start,
            "exit" to DashboardWidget.Exit,
            "speed" to DashboardWidget.Speed,
            "memory" to DashboardWidget.Memory,
            "shortcuts" to DashboardWidget.Quick,
        )
        val visible = legacyVisible
            ?.split(',')
            ?.mapNotNull { legacyToWidget[it.trim()] }
            ?.toSet()
        val order = legacyOrder
            ?.split(',')
            ?.mapNotNull { legacyToWidget[it.trim()] }
            .orEmpty()
        val base = if (order.isEmpty()) DashboardWidget.DEFAULT_ORDER else order
        return base
            .filter { visible == null || it in visible }
            .map { DashboardTile(it, it.nativeSize) }
    }
}

/** Grid metrics copied from Bettbox's dashboard metrics so tiles line up the same way. */
internal object DashboardMetrics {
    const val SPACING_DP = 12
    const val PAGE_PADDING_DP = 16
    const val BASE_UNIT_DP = 84f
    const val MAX_UNIT_DP = 100f
    const val COLUMNS = 2

    /**
     * Unit row height: interpolated 84..100 by content width, but never so tall that five rows stop
     * fitting the viewport.
     */
    fun unitHeightDp(contentWidthDp: Float, availableHeightDp: Float): Float {
        val widthBased = BASE_UNIT_DP +
            (MAX_UNIT_DP - BASE_UNIT_DP) * ((contentWidthDp - 560f) / 560f).coerceIn(0f, 1f)
        val fit = ((availableHeightDp - 32f - 4 * SPACING_DP) / 5f).coerceAtLeast(BASE_UNIT_DP)
        return minOf(widthBased, fit)
    }

    fun tileHeightDp(size: TileSize, unitHeightDp: Float): Float =
        size.rows * unitHeightDp + (size.rows - 1) * SPACING_DP
}
