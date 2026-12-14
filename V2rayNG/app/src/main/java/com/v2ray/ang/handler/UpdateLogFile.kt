package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.util.LogUtil
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 更新期间进程可能被安装器替换；与 logcat 并行留一份有界的应用内日志。 */
internal object UpdateLogFile {
    private const val MAX_LINES = 400
    private val writeLock = Any()
    @Volatile private var file: File? = null

    internal fun shouldPersist(tag: String): Boolean = tag == UpdateLog.TAG || tag == UpdateLog.ROUTE_TAG

    fun initialize(context: Context) {
        file = File(context.filesDir, "update-log.txt")
    }

    fun append(priority: Int, tag: String, message: String, throwable: Throwable? = null) {
        val target = file ?: return
        if (!shouldPersist(tag)) return
        val level = when (priority) {
            android.util.Log.ERROR -> 'E'
            android.util.Log.WARN -> 'W'
            else -> 'I'
        }
        val detail = if (throwable == null) message else "$message\n${throwable.stackTraceToString()}"
        val timestamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$timestamp $level/$tag: ${detail.replace("\r", "").replace("\n", "\\n")}\n"
        synchronized(writeLock) {
            runCatching {
                target.parentFile?.mkdirs()
                target.appendText(line)
                if (target.length() > 256 * 1024L) {
                    target.writeText(target.readLines().takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
                }
            }
        }
    }

    fun rewrite(keep: (String) -> Boolean) {
        val target = file ?: return
        if (!target.isFile) return
        synchronized(writeLock) {
            runCatching {
                val kept = target.readLines().filter(keep)
                target.writeText(if (kept.isEmpty()) "" else kept.joinToString("\n", postfix = "\n"))
            }
        }
    }

    fun read(): List<String> = synchronized(writeLock) {
        runCatching {
            file?.takeIf(File::isFile)?.readLines()?.map { line ->
                val payloadStart = line.indexOf(" I/").takeIf { it >= 0 }
                    ?: line.indexOf(" W/").takeIf { it >= 0 }
                    ?: line.indexOf(" E/").takeIf { it >= 0 }
                    ?: return@map line
                val level = line[payloadStart + 1]
                val payload = line.substring(payloadStart + 3)
                val tag = payload.substringBefore(":", UpdateLog.TAG)
                val message = payload.substringAfter(": ", payload).replace("\\n", "\n")
                LogUtil.formatPersistedLogEntry(level, tag, message)
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}
