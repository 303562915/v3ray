package com.v2ray.ang.handler

import android.content.Context
import android.os.Build
import com.v2ray.ang.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last uncaught Java exception on disk so the next launch can show it in the log page.
 *
 * Native RenderThread crashes do not pass through this handler; the logcat page also reads the
 * system crash buffer tags (`DEBUG`, `libc`, ...) for those. The file is bounded so a repeated
 * crash loop cannot grow it without limit.
 */
internal object CrashLogStore {
    private const val MAX_BYTES = 256 * 1024L
    private const val MAX_LINES = 600
    private val writeLock = Any()

    @Volatile
    private var file: File? = null

    @Volatile
    private var installed = false

    fun install(context: Context) {
        file = File(context.filesDir, "crash-log.txt")
        if (installed) return
        installed = true

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            write(thread, throwable)
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                Runtime.getRuntime().halt(10)
            }
        }
    }

    private fun write(thread: Thread, throwable: Throwable) {
        val target = file ?: return
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val header = buildString {
            appendLine("[$timestamp] uncaught exception in ${thread.name}")
            appendLine(
                "device=${Build.MANUFACTURER} ${Build.MODEL} " +
                    "sdk=${Build.VERSION.SDK_INT} app=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})"
            )
            appendLine(throwable.stackTraceToString())
        }
        synchronized(writeLock) {
            runCatching {
                target.parentFile?.mkdirs()
                target.appendText(header, Charsets.UTF_8)
                if (target.length() > MAX_BYTES) {
                    target.writeText(
                        target.readLines().takeLast(MAX_LINES).joinToString("\n", postfix = "\n"),
                        Charsets.UTF_8
                    )
                }
            }
        }
    }

    fun read(): List<String> = synchronized(writeLock) {
        runCatching {
            file?.takeIf(File::isFile)?.readLines(Charsets.UTF_8).orEmpty()
        }.getOrDefault(emptyList())
    }

    fun clear() {
        val target = file ?: return
        synchronized(writeLock) {
            runCatching { if (target.isFile) target.writeText("", Charsets.UTF_8) }
        }
    }
}
