package com.v2ray.ang.ui.mobile.compose

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.AppNotificationManager
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// The base palettes come from FlClash now: see [FlPalette] in FlPalette.kt. The stock
// v2rayNG black-and-orange schemes they replaced are recoverable from git history.

// Semantic Colors
val colorPing = Color(0xFF009966) // Green
val colorPingRed = Color(0xFFFF0099) // Pink Red
val colorConfigType = Color(0xFFf97910) // Orange
val colorFabActive = Color(0xFFf97910) // Orange
val colorFabInactiveLight = Color(0xFF9C9C9C) // Gray
val colorFabInactiveDark = Color(0xFF646464) // Dark Gray
val dividerColorLight = Color(0xFFE0E0E0) // Light Gray
val dividerColorDark = Color(0xFF424242) // Dark Gray

object ThemeManager {
    private val _themeMode = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, true)
    )
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    private val _seedIndex = MutableStateFlow(
        MmkvManager.decodeSettingsInt(AppConfig.PREF_THEME_SEED_COLOR, THEME_SEED_DEFAULT)
    )
    val seedIndex: StateFlow<Int> = _seedIndex.asStateFlow()

    private val _pureBlack = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_PURE_BLACK, false)
    )
    val pureBlack: StateFlow<Boolean> = _pureBlack.asStateFlow()

    private val _dockStyle = MutableStateFlow(
        DockStyle.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_DOCK_STYLE))
    )
    val dockStyle: StateFlow<DockStyle> = _dockStyle.asStateFlow()

    /**
     * The glass level. A fresh install gets the glass; an install that still carries the old
     * on/off switch gets whatever that switch said, so turning it off is not quietly undone by an
     * upgrade.
     */
    private val _liquidGlass = MutableStateFlow(readLiquidGlass())

    /** How much glass the bar draws. */
    val liquidGlass: StateFlow<LiquidGlass> = _liquidGlass.asStateFlow()

    /**
     * Whether a backdrop is worth recording. Derived from [liquidGlass] and kept as its own flow
     * because the host asks this question, not the level.
     */
    private val _glassBottomBar = MutableStateFlow(_liquidGlass.value.isGlass)
    val glassBottomBar: StateFlow<Boolean> = _glassBottomBar.asStateFlow()

    fun setThemeMode(mode: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_UI_MODE_NIGHT, mode)
        _themeMode.value = mode
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_DYNAMIC_COLOR, enabled)
        _dynamicColorEnabled.value = enabled
    }

    fun setSeedIndex(index: Int) {
        MmkvManager.encodeSettings(AppConfig.PREF_THEME_SEED_COLOR, index)
        _seedIndex.value = index
    }

    fun setPureBlack(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_PURE_BLACK, enabled)
        _pureBlack.value = enabled
    }

    fun setDockStyle(style: DockStyle) {
        MmkvManager.encodeSettings(AppConfig.PREF_DOCK_STYLE, style.stored)
        _dockStyle.value = style
    }

    fun setLiquidGlass(glass: LiquidGlass) {
        MmkvManager.encodeSettings(AppConfig.PREF_LIQUID_GLASS, glass.stored)
        _liquidGlass.value = glass
        _glassBottomBar.value = glass.isGlass
    }

    /** The switch this setting used to be; two states of [setLiquidGlass]. */
    fun setGlassBottomBar(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_GLASS_BOTTOM_BAR, enabled)
        setLiquidGlass(LiquidGlass.fromLegacySwitch(enabled))
    }

    private val _colorStyle = MutableStateFlow(
        ColorStyle.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_COLOR_STYLE))
    )
    val colorStyle: StateFlow<ColorStyle> = _colorStyle.asStateFlow()

    private val _tabAnimation = MutableStateFlow(
        TabAnimation.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_TAB_ANIMATION))
    )
    val tabAnimation: StateFlow<TabAnimation> = _tabAnimation.asStateFlow()

    private val _backAnimation = MutableStateFlow(
        BackAnimation.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_BACK_ANIMATION))
    )
    internal val backAnimation: StateFlow<BackAnimation> = _backAnimation.asStateFlow()

    private val _textScaleEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_TEXT_SCALE_ENABLED, false)
    )
    val textScaleEnabled: StateFlow<Boolean> = _textScaleEnabled.asStateFlow()

    private val _textScale = MutableStateFlow(
        TextScaleRange.coerce(
            MmkvManager.decodeSettingsFloat(AppConfig.PREF_TEXT_SCALE_VALUE, TextScaleRange.DEFAULT)
        )
    )
    val textScale: StateFlow<Float> = _textScale.asStateFlow()

    /**
     * Accents the user added to the theme page, in the order they were added.
     *
     * Stored as comma-joined hex so an old MMKV file stays a string map; a token that does not
     * parse is dropped instead of failing the whole list, which is what a half-written value would
     * otherwise do.
     */
    private val _customAccents = MutableStateFlow(
        decodeCustomAccents(
            MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_CUSTOM_ACCENTS)
        )
    )
    val customAccents: StateFlow<List<Long>> = _customAccents.asStateFlow()

    fun setColorStyle(style: ColorStyle) {
        MmkvManager.encodeSettings(AppConfig.PREF_COLOR_STYLE, style.stored)
        _colorStyle.value = style
    }

    fun setTabAnimation(animation: TabAnimation) {
        MmkvManager.encodeSettings(AppConfig.PREF_TAB_ANIMATION, animation.stored)
        _tabAnimation.value = animation
    }

    internal fun setBackAnimation(animation: BackAnimation) {
        MmkvManager.encodeSettings(AppConfig.PREF_BACK_ANIMATION, animation.stored)
        _backAnimation.value = animation
    }

    fun setTextScaleEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_TEXT_SCALE_ENABLED, enabled)
        _textScaleEnabled.value = enabled
    }

    fun setTextScale(scale: Float) {
        val clamped = TextScaleRange.coerce(scale)
        MmkvManager.encodeSettings(AppConfig.PREF_TEXT_SCALE_VALUE, clamped)
        _textScale.value = clamped
    }

    /** Adds an accent to the swatches; a duplicate is a no-op, and the list is capped. */
    fun addCustomAccent(argb: Long) {
        val current = _customAccents.value
        if (argb in current || current.size >= MAX_CUSTOM_ACCENTS) {
            return
        }
        val updated = current + argb
        MmkvManager.encodeSettings(
            AppConfig.PREF_THEME_CUSTOM_ACCENTS,
            encodeCustomAccents(updated)
        )
        _customAccents.value = updated
    }

    fun removeCustomAccent(argb: Long) {
        val current = _customAccents.value
        val position = current.indexOf(argb)
        if (position < 0) {
            return
        }
        val updated = current.toMutableList().apply { removeAt(position) }
        MmkvManager.encodeSettings(
            AppConfig.PREF_THEME_CUSTOM_ACCENTS,
            encodeCustomAccents(updated)
        )
        _customAccents.value = updated
        // The stored seed is an index into the combined list, so removing an accent before the
        // chosen one moves it down; removing the chosen one has to fall back instead of silently
        // pointing at whatever slid into its slot.
        val removedIndex = themeSeedSwatches.size + position
        val selected = _seedIndex.value
        when {
            selected == removedIndex -> setSeedIndex(THEME_SEED_DEFAULT)
            selected > removedIndex -> setSeedIndex(selected - 1)
        }
    }

    /** How many accents a page may add; beyond this the swatch strip stops fitting a phone. */
    const val MAX_CUSTOM_ACCENTS = 8

    private fun decodeCustomAccents(raw: String?): List<Long> =
        raw.orEmpty().split(',').mapNotNull { token ->
            val hex = token.trim()
            if (hex.isEmpty()) {
                null
            } else {
                hex.toLongOrNull(16)?.takeIf { it in 0L..0xFFFFFFFFL }
            }
        }

    private fun encodeCustomAccents(values: List<Long>): String =
        values.joinToString(",") { it.toString(16) }

    private fun readLiquidGlass(): LiquidGlass {
        MmkvManager.decodeSettingsString(AppConfig.PREF_LIQUID_GLASS)?.let {
            return LiquidGlass.ofStored(it)
        }
        // Nothing stored under the new key: this is either a fresh install or one that predates the
        // enum. The old switch only speaks for the second case — and only when it was really
        // written, because its default is `false`.
        return if (MmkvManager.hasSettings(AppConfig.PREF_GLASS_BOTTOM_BAR)) {
            LiquidGlass.fromLegacySwitch(
                MmkvManager.decodeSettingsBool(AppConfig.PREF_GLASS_BOTTOM_BAR, false)
            )
        } else {
            LiquidGlass.Default
        }
    }

    /** Drops every accent the user added and returns the theme to the built-in palette. */
    fun resetCustomAccents() {
        MmkvManager.encodeSettings(AppConfig.PREF_THEME_CUSTOM_ACCENTS, "")
        _customAccents.value = emptyList()
        setSeedIndex(THEME_SEED_DEFAULT)
    }

    /**
     * A counter the host bumps when the app comes back to the foreground, so a clock-based night
     * mode re-reads the hour. A counter rather than a timer: nothing runs while the app is away.
     */
    private val _nightTick = MutableStateFlow(0)
    val nightTick: StateFlow<Int> = _nightTick.asStateFlow()

    fun refreshNight() {
        _nightTick.value += 1
    }

    fun refresh() {
        _themeMode.value =
            MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
        _dynamicColorEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, true)
        _seedIndex.value =
            MmkvManager.decodeSettingsInt(AppConfig.PREF_THEME_SEED_COLOR, THEME_SEED_DEFAULT)
        _pureBlack.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_PURE_BLACK, false)
        _dockStyle.value =
            DockStyle.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_DOCK_STYLE))
        _liquidGlass.value = readLiquidGlass()
        _glassBottomBar.value = _liquidGlass.value.isGlass
        _colorStyle.value =
            ColorStyle.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_COLOR_STYLE))
        _tabAnimation.value =
            TabAnimation.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_TAB_ANIMATION))
        _backAnimation.value =
            BackAnimation.ofStored(MmkvManager.decodeSettingsString(AppConfig.PREF_BACK_ANIMATION))
        _textScaleEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_TEXT_SCALE_ENABLED, false)
        _textScale.value = TextScaleRange.coerce(
            MmkvManager.decodeSettingsFloat(AppConfig.PREF_TEXT_SCALE_VALUE, TextScaleRange.DEFAULT)
        )
        _customAccents.value = decodeCustomAccents(
            MmkvManager.decodeSettingsString(AppConfig.PREF_THEME_CUSTOM_ACCENTS)
        )
    }
}

@Composable
fun resolveDarkTheme(): Boolean {
    val mode by ThemeManager.themeMode.collectAsState()
    // Read only to re-run this when the app returns to the foreground: the clock may have crossed
    // 19:00 or 07:00 while it was in the background, and no timer is kept alive to notice.
    ThemeManager.nightTick.collectAsState()
    return when (mode) {
        // 1 = light, 2 = dark, 3 = follow the clock (see [isNightAt]): the fourth choice the theme
        // page offers, for people whose ROM has no working sunset switch. The hour is read on every
        // composition, so the switch happens the next time the app draws after 19:00 or 07:00 —
        // no timer is kept alive just for a colour.
        "1" -> false
        "2" -> true
        "3" -> isNightAt(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
        else -> isSystemInDarkTheme()
    }
}

val LocalDarkTheme = compositionLocalOf { false }

@Composable
fun AppTheme(
    darkTheme: Boolean = resolveDarkTheme(),
    content: @Composable () -> Unit
) {
    val dynamicColor by ThemeManager.dynamicColorEnabled.collectAsState()
    val seedIndex by ThemeManager.seedIndex.collectAsState()
    val pureBlack by ThemeManager.pureBlack.collectAsState()
    val colorStyle by ThemeManager.colorStyle.collectAsState()
    val customAccents by ThemeManager.customAccents.collectAsState()
    val textScaleEnabled by ThemeManager.textScaleEnabled.collectAsState()
    val textScale by ThemeManager.textScale.collectAsState()
    val context = LocalContext.current
    // The swatch list is what the index points into, so it has to be the same list the theme page
    // draws: the built-in twelve, then whatever the user added.
    val swatches = themeAccentSwatches(customAccents)
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        seedIndex in swatches.indices && seedIndex != THEME_SEED_DEFAULT ->
            accentColorScheme(Color(swatches[seedIndex]), darkTheme, colorStyle)

        darkTheme -> FlPalette.dark
        else -> FlPalette.light
    }
    // Pure black keeps OLED panels dark without losing the contrast the scheme was built for.
    val colorScheme = if (darkTheme && pureBlack) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF08080A),
            surfaceContainer = Color(0xFF101013),
            surfaceContainerHigh = Color(0xFF16161A),
            surfaceContainerHighest = Color(0xFF1E1E22),
        )
    } else {
        baseScheme
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // The app's own text scale, on top of the system's fontScale. Off (the default) keeps the
    // typography table exactly as it was.
    val typography = if (textScaleEnabled && textScale != 1f) {
        FlTypography.scaledBy(textScale)
    } else {
        FlTypography
    }

    CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalFlColorScheme provides colorScheme,
        // The parts that size their own text read this instead of the typography table.
        LocalTextScale provides if (textScaleEnabled) textScale else 1f,
        LocalAppNotification provides AppNotificationManager
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = FlShapes
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AppNotificationBridge()
                content()
            }
        }
    }
}
