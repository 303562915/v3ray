package com.v2ray.ang

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import com.v2ray.ang.AppConfig.ANG_PACKAGE
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.handler.AppRestartManager
import com.v2ray.ang.handler.CrashLogStore
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.UpdateInstallReceipt
import com.v2ray.ang.handler.UpdateLogFile
import com.v2ray.ang.ui.mobile.compose.ThemeManager

/**
 * Application entry point.
 *
 * WorkManager is deliberately not initialized in [onCreate]: it opens a database, a job scheduler
 * and its own thread pool, and the UI process only needs it when a subscription is scheduled. As a
 * [Configuration.Provider] it is created lazily by the first `WorkManager.getInstance` call.
 */
class AngApplication : Application(), Configuration.Provider {
    companion object {
        lateinit var application: AngApplication
    }

    /**
     * Attaches the base context to the application.
     *
     * @param base The base context.
     */
    override fun attachBaseContext(base: Context?) {
        // AppCompat reads the system locale from this context on Android 12 and earlier.
        super.attachBaseContext(base)
        application = this
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setDefaultProcessName("${ANG_PACKAGE}:bg")
            .build()

    /**
     * Initializes the application.
     */
    override fun onCreate() {
        super.onCreate()

        CrashLogStore.install(this)

        MmkvManager.initialize(this)
        UpdateLogFile.initialize(this)

        UpdateInstallReceipt.finish(this)

        AppLocaleManager.initialize(this)

        // Ensure critical preference defaults are present in MMKV early
        SettingsManager.initApp(this)

        // Keep the launcher recoverable after an unexpected UI or daemon-process crash. The
        // restart manager delegates to Android's default crash handler after scheduling a bounded
        // delayed launch, so normal process termination and explicit force-stop are unaffected.
        AppRestartManager.install(this)

        // Initialize theme state from MMKV
        ThemeManager.refresh()
    }
}
