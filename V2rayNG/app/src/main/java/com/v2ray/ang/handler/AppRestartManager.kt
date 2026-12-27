package com.v2ray.ang.handler

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import com.v2ray.ang.AppConfig
import com.v2ray.ang.ui.mobile.main.MainActivity
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

internal data class CrashRestartState(
    val windowStartMs: Long,
    val attempts: Int,
    val lastAttemptMs: Long,
)

internal object CrashRestartPolicy {
    const val MAX_ATTEMPTS = 3
    const val WINDOW_MS = 5 * 60 * 1000L
    const val STABLE_START_MS = 10 * 1000L

    fun nextState(nowMs: Long, state: CrashRestartState): CrashRestartState {
        val inWindow = state.windowStartMs > 0 && nowMs - state.windowStartMs < WINDOW_MS
        val windowStartMs = if (inWindow) state.windowStartMs else nowMs
        val attempts = if (inWindow) state.attempts else 0
        return CrashRestartState(windowStartMs, attempts + 1, nowMs)
    }

    fun canSchedule(nowMs: Long, state: CrashRestartState): Boolean {
        val inWindow = state.windowStartMs > 0 && nowMs - state.windowStartMs < WINDOW_MS
        return !inWindow || state.attempts < MAX_ATTEMPTS
    }

    fun shouldClearAttempts(nowMs: Long, lastAttemptMs: Long): Boolean {
        return lastAttemptMs <= 0 || nowMs - lastAttemptMs >= STABLE_START_MS
    }
}

/** Restarts the launcher activity after an unexpected process crash. */
internal object AppRestartManager {
    private const val RESTART_REQUEST_CODE = 0x5633
    private const val RESTART_DELAY_MS = 1_000L
    private val installed = AtomicBoolean(false)

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return

        val appContext = context.applicationContext
        if (isMainProcess()) {
            clearAttemptsAfterStableStart()
            Handler(Looper.getMainLooper()).postDelayed(
                { clearAttemptsAfterStableStart() },
                CrashRestartPolicy.STABLE_START_MS,
            )
        }

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                scheduleRestart(appContext)
            } catch (_: Throwable) {
                // Crash recovery must never replace the platform's own crash handling.
            }
            if (previousHandler != null) {
                previousHandler.uncaughtException(thread, throwable)
            } else {
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
    }

    private fun scheduleRestart(context: Context) {
        if (!SettingsManager.isKernelAutoRestoreEnabled()) return

        val nowMs = System.currentTimeMillis()
        val state = CrashRestartState(
            windowStartMs = MmkvManager.decodeSettingsLong(AppConfig.PREF_APP_RESTART_WINDOW_START, 0L),
            attempts = MmkvManager.decodeSettingsInt(AppConfig.PREF_APP_RESTART_ATTEMPTS, 0),
            lastAttemptMs = MmkvManager.decodeSettingsLong(AppConfig.PREF_APP_RESTART_LAST_ATTEMPT, 0L),
        )
        if (!CrashRestartPolicy.canSchedule(nowMs, state)) return

        val nextState = CrashRestartPolicy.nextState(nowMs, state)
        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_WINDOW_START, nextState.windowStartMs)
        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_ATTEMPTS, nextState.attempts)
        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_LAST_ATTEMPT, nextState.lastAttemptMs)

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            RESTART_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.set(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + RESTART_DELAY_MS,
            pendingIntent,
        )
    }

    private fun clearAttemptsAfterStableStart() {
        val nowMs = System.currentTimeMillis()
        val lastAttemptMs = MmkvManager.decodeSettingsLong(AppConfig.PREF_APP_RESTART_LAST_ATTEMPT, 0L)
        if (!CrashRestartPolicy.shouldClearAttempts(nowMs, lastAttemptMs)) return

        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_WINDOW_START, 0L)
        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_ATTEMPTS, 0)
        MmkvManager.encodeSettings(AppConfig.PREF_APP_RESTART_LAST_ATTEMPT, 0L)
    }

    private fun isMainProcess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName() == AppConfig.ANG_PACKAGE
        } else {
            true
        }
    }
}
