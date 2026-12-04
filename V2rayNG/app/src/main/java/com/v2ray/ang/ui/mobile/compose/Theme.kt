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
     * The glass level, migrated from the on/off switch this setting used to be. An install that
     * had it on gets [LiquidGlass.STANDARD] — the look it already had — and one that never touched
     * it gets [LiquidGlass.NONE].
     */
    private val _liquidGlass = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_LIQUID_GLASS)?.let { LiquidGlass.ofStored(it) }
            ?: LiquidGlass.fromLegacySwitch(
                MmkvManager.decodeSettingsBool(AppConfig.PREF_GLASS_BOTTOM_BAR, false)
            )
    )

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
        _liquidGlass.value =
            MmkvManager.decodeSettingsString(AppConfig.PREF_LIQUID_GLASS)?.let { LiquidGlass.ofStored(it) }
                ?: LiquidGlass.fromLegacySwitch(
                    MmkvManager.decodeSettingsBool(AppConfig.PREF_GLASS_BOTTOM_BAR, false)
                )
        _glassBottomBar.value = _liquidGlass.value.isGlass
    }
}

@Composable
fun resolveDarkTheme(): Boolean {
    val mode by ThemeManager.themeMode.collectAsState()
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
    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        seedIndex in themeSeedSwatches.indices && seedIndex != THEME_SEED_DEFAULT ->
            accentColorScheme(Color(themeSeedSwatches[seedIndex]), darkTheme)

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

    CompositionLocalProvider(
        LocalDarkTheme provides darkTheme,
        LocalFlColorScheme provides colorScheme,
        LocalAppNotification provides AppNotificationManager
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FlTypography,
            shapes = FlShapes
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AppNotificationBridge()
                content()
            }
        }
    }
}
