package com.v2ray.ang.handler

import android.content.ComponentName
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.util.Base64
import com.v2ray.ang.AppConfig
import com.v2ray.ang.IUserService
import com.v2ray.ang.service.UserService
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.coroutines.resume

/**
 * Silent APK installation through Shizuku.
 *
 * Shizuku runs a user service with the identity it was started with (shell, or root when Shizuku
 * runs as root), so `pm install` succeeds there without the system installer UI.
 *
 * Where the bytes are put matters more than who runs `pm`. Since Android 10 the install is executed
 * by **system_server**, and SELinux forbids that context from reading FUSE:
 *
 * ```
 * avc: denied { read } for scontext=u:r:system_server:s0 tcontext=u:object_r:fuse:s0
 * ```
 *
 * So `/storage/emulated/…` — which includes this app's own external files dir — is a place `pm`
 * cannot open the APK from, whatever the caller's identity is. Every channel below therefore ends
 * with the package sitting in `/data/local/tmp`, the one directory `pm` itself points people at.
 *
 * Everything here is best-effort: callers fall back to the system installer, which is handed the
 * original download and needs no privileged runtime at all.
 */
object ShizukuInstaller {

    /** Permission request code used by the update screen. */
    const val PERMISSION_REQUEST_CODE = 4210

    private const val USER_SERVICE_TAG = "v3ray_installer"

    /** Bumped whenever [UserService] changes protocol, so Shizuku starts the new code. */
    private const val USER_SERVICE_VERSION = 2

    private const val SHELL = "/system/bin/sh"

    /** Ceiling on a plain script answer; `pm install` gets its own, longer one. */
    private const val SHELL_TIMEOUT_MS = 30_000L

    /** A 30–75 MB install on a busy phone legitimately takes a minute. */
    private const val PM_TIMEOUT_MS = 180_000L

    private const val TMP_APK = "/data/local/tmp/.v3ray-update.apk"
    private const val TMP_BASE = "/data/local/tmp/.v3ray-update"

    /**
     * Chunk size for the base64 fallback: a multiple of 3 so every chunk encodes on its own without
     * padding in the middle, and 24 000 characters once encoded — far below the 128 KB per-argument
     * limit of `execve`, so each `printf` is one legal `sh -c` script.
     */
    private const val CHUNK_BYTES = 18_000

    /** How much of one channel failure the report keeps; the full text stays in the log. */
    private const val REPORT_CHARS = 160

    /** How the last install attempt ended, plus one line per channel that refused. */
    data class Outcome(val installed: Boolean, val report: String = "")

    /** True when the Shizuku server is installed and reachable. */
    fun isAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    /** True when this app has already been granted Shizuku access. */
    fun hasPermission(): Boolean = runCatching {
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** Ask the user to authorize this app inside the Shizuku app. */
    fun requestPermission(requestCode: Int = PERMISSION_REQUEST_CODE) {
        if (!isAvailable()) return
        runCatching { Shizuku.requestPermission(requestCode) }
            .onFailure { LogUtil.e(AppConfig.TAG, "Shizuku permission request failed", it) }
    }

    /**
     * Install [file] silently, trying every channel that can work on this Android version.
     *
     * The channels are ordered by what is actually able to succeed, not by tidiness: on Q+ the two
     * that hand `pm` a FUSE path are tried last and only for the report, because SELinux refuses
     * them there. Each refusal keeps its own line — "装不上" is not actionable, "复制到
     * /data/local/tmp 失败" is.
     */
    suspend fun install(context: Context, file: File): Outcome = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext Outcome(false, "安装包不见了")
        if (!hasPermission()) return@withContext Outcome(false, "Shizuku 没被授权")

        val expectedBytes = file.length()
        val attempts = linkedMapOf<String, String>()

        suspend fun attempt(channel: String, block: suspend () -> String?): Boolean {
            val failure = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // A channel that throws is a channel that failed: one report line, not the end of
                // the install path.
                "通道异常：${e.message ?: e}"
            }
            if (failure == null) return true
            attempts[channel] = failure
            LogUtil.w(AppConfig.TAG, "更新包通道「$channel」没成：$failure")
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val staged = stageInDownloads(context, file)
            try {
                val stagedPath = staged?.first
                // 1) Public Downloads → one `cp` → /data/local/tmp → `pm install`. The shell reads
                //    shared storage, system_server reads tmp, so both ends can see the bytes.
                if (stagedPath != null &&
                    attempt("Shizuku·临时目录") { copyToTmpAndInstall(context, stagedPath, expectedBytes) }
                ) {
                    return@withContext succeeded(attempts, "Shizuku·临时目录")
                }

                // 2) MediaStore wrote nothing (no downloads access / storage full) or the shell
                //    cannot read shared storage: push chunk by chunk. Slower, but it only needs
                //    Shizuku to work.
                if (attempt("Shizuku·临时目录（推送）") { pushToTmpAndInstall(context, file) }) {
                    return@withContext succeeded(attempts, "Shizuku·临时目录（推送）")
                }

                // 3) The two FUSE channels: expected to be refused on Q+, kept for ROMs that never
                //    closed the hole. They are the last thing tried, so a working channel above
                //    never pays for them.
                attempt("Shizuku·应用目录") { installFrom(context, file.absolutePath) }
                if (stagedPath != null) {
                    attempt("Shizuku·下载目录") { installFrom(context, stagedPath) }
                }
            } finally {
                // The download's MediaStore row is only useful for this attempt: success or
                // failure, it must not leave one 30 MB dead package per version behind.
                staged?.second?.let { uri ->
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }
        } else {
            // Before Q there is no scoped storage: `pm` reads the app's own directory directly.
            if (attempt("Shizuku·应用目录") { installFrom(context, file.absolutePath) }) {
                return@withContext succeeded(attempts, "Shizuku·应用目录")
            }
            if (attempt("Shizuku·临时目录（推送）") { pushToTmpAndInstall(context, file) }) {
                return@withContext succeeded(attempts, "Shizuku·临时目录（推送）")
            }
        }

        Outcome(false, report(attempts))
    }

    private fun succeeded(attempts: Map<String, String>, channel: String): Outcome {
        LogUtil.i(
            AppConfig.TAG,
            "更新包由「$channel」装上；前面失败：${attempts.keys.joinToString().ifBlank { "无" }}"
        )
        return Outcome(true)
    }

    private fun report(attempts: Map<String, String>): String {
        if (attempts.isEmpty()) return "没有可用的 Shizuku 通道"
        return attempts.entries.joinToString("\n") { (channel, why) ->
            "$channel：${summarized(why)}"
        }
    }

    /** One line that names the cause without filling the toast; the whole text stays in the log. */
    private fun summarized(text: String): String {
        val line = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" ")
        return if (line.length <= REPORT_CHARS) line else line.take(REPORT_CHARS) + "…"
    }

    /**
     * Copies [source] into `/data/local/tmp` with one `cp`, checks the byte count, then installs.
     *
     * [source] must be a path the shell can read (the public Downloads copy); this app's
     * `Android/data` is hidden from that identity. The size check matters: a truncated APK that
     * gets installed is worse than a failed copy.
     */
    private suspend fun copyToTmpAndInstall(
        context: Context,
        source: String,
        expectedBytes: Long,
    ): String? {
        run(context, "rm -f '$TMP_APK'")
        val copy = run(
            context,
            "cp ${quote(source)} '$TMP_APK' && " +
                "test \"\$(stat -c %s '$TMP_APK')\" -eq $expectedBytes && echo ok",
            PM_TIMEOUT_MS,
        )
        if (copy.exitCode != 0 || !copy.output.contains("ok")) {
            run(context, "rm -f '$TMP_APK'")
            return "复制到 /data/local/tmp 失败：${copy.output.ifBlank { "没有输出" }}"
        }
        val failure = installFrom(context, TMP_APK)
        run(context, "rm -f '$TMP_APK'")
        return failure
    }

    /**
     * Pushes [file] to `/data/local/tmp` in base64 chunks and installs it there.
     *
     * Chunks are read and encoded one at a time: the universal package is 75 MB, and a single
     * `readBytes()` + `encodeToString()` pair would hold both copies on the heap at once.
     */
    private suspend fun pushToTmpAndInstall(context: Context, file: File): String? {
        run(context, "rm -f '$TMP_BASE.b64' '$TMP_BASE.apk'")
        val buffer = ByteArray(CHUNK_BYTES)
        file.inputStream().use { input ->
            while (true) {
                var filled = 0
                while (filled < buffer.size) {
                    val read = input.read(buffer, filled, buffer.size - filled)
                    if (read <= 0) break
                    filled += read
                }
                if (filled == 0) break
                val chunk = Base64.encodeToString(buffer, 0, filled, Base64.NO_WRAP)
                val pushed = run(context, "printf %s '$chunk' >> '$TMP_BASE.b64'")
                if (pushed.exitCode != 0) {
                    run(context, "rm -f '$TMP_BASE.b64'")
                    return "推送到 /data/local/tmp 失败：${pushed.output.ifBlank { "没有输出" }}"
                }
                if (filled < buffer.size) break
            }
        }
        val verify = run(
            context,
            "base64 -d '$TMP_BASE.b64' > '$TMP_BASE.apk' && rm -f '$TMP_BASE.b64' && " +
                "test \"\$(wc -c < '$TMP_BASE.apk')\" -eq ${file.length()} && echo ok",
            PM_TIMEOUT_MS,
        )
        if (verify.exitCode != 0 || !verify.output.contains("ok")) {
            run(context, "rm -f '$TMP_BASE.b64' '$TMP_BASE.apk'")
            return "暂存的包校验失败：${verify.output.ifBlank { "没有输出" }}"
        }
        val failure = installFrom(context, "$TMP_BASE.apk")
        run(context, "rm -f '$TMP_BASE.apk'")
        return failure
    }

    /**
     * One `pm install -r -d` of [where]; null on success, otherwise what `pm` printed.
     *
     * `-r` replaces the installed copy and keeps its data. `-d` allows a lower versionCode, which a
     * rolling build can carry after a keystore or run-number reset — without it `pm` answers
     * `INSTALL_FAILED_VERSION_DOWNGRADE` and the update can never be applied. `pm` exits 0 even
     * when it refuses the package, so `Failure` in the output is part of the success test.
     */
    private suspend fun installFrom(context: Context, where: String): String? {
        val result = run(context, "pm install -r -d ${quote(where)}", PM_TIMEOUT_MS)
        if (result.exitCode == 0 && !result.output.contains("Failure", ignoreCase = true)) return null
        return result.output.ifBlank { "pm install 退出码 ${result.exitCode}" }
    }

    /**
     * Copies [file] into the public `Download/v3ray/` folder through MediaStore and answers the
     * filesystem path the shell can read plus the row to clean up afterwards; null when any step
     * failed.
     *
     * MediaStore is the only way to put a file where the shell identity can read it without asking
     * for storage permissions, and `pm` needs a path rather than a `content://` URI, which is why
     * the `DATA` column is read back.
     */
    @Suppress("DEPRECATION") // MediaStore.MediaColumns.DATA: `pm install` takes a path, not a URI.
    private fun stageInDownloads(context: Context, file: File): Pair<String, Uri>? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            null
        } else {
            runCatching {
                val resolver = context.contentResolver
                val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val folder = "${Environment.DIRECTORY_DOWNLOADS}/v3ray/"

                // Reuse this app's own row when it is already there, so a retry replaces the file.
                val existing = resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                        "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(file.name, folder),
                    null,
                )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else null }

                val uri = if (existing != null) {
                    ContentUris.withAppendedId(collection, existing)
                } else {
                    resolver.insert(
                        collection,
                        ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                            put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                        },
                    )
                } ?: return null

                resolver.openOutputStream(uri, "wt")
                    ?.use { output -> file.inputStream().use { input -> input.copyTo(output) } }
                    ?: return null

                val where = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: return null
                where to uri
            }.getOrNull()
        }

    /** What running one script did: its exit code and everything it printed. */
    private data class CommandResult(val exitCode: Int, val output: String)

    /**
     * Runs [script] as Shizuku's identity.
     *
     * The timeout is ours, not the binder's: `transact` is a blocking call with no timeout of its
     * own, so a user service that died while its binder lives would hold the update screen at
     * "installing" forever. On timeout the binder is dropped and the next call rebinds.
     */
    private suspend fun run(
        context: Context,
        script: String,
        timeoutMs: Long = SHELL_TIMEOUT_MS,
    ): CommandResult {
        val raw = withTimeoutOrNull(timeoutMs) {
            exec(context, arrayOf(SHELL, "-c", script))
        }
        if (raw == null) {
            LogUtil.w(AppConfig.TAG, "Shizuku 用户服务 ${timeoutMs / 1000} 秒内没有回复")
            return CommandResult(124, "Shizuku ${timeoutMs / 1000} 秒内没有回复")
        }
        val firstLine = raw.lineSequence().firstOrNull().orEmpty()
        val exitCode = firstLine.removePrefix("exit:").trim().toIntOrNull() ?: 1
        return CommandResult(exitCode, raw.substringAfter('\n', "").trim())
    }

    /** One call on the Shizuku user service binder; null when it never answered. */
    private suspend fun exec(context: Context, command: Array<String>): String? =
        suspendCancellableCoroutine { continuation ->
            val args = Shizuku.UserServiceArgs(ComponentName(context, UserService::class.java))
                .processNameSuffix("installer")
                .tag(USER_SERVICE_TAG)
                .version(USER_SERVICE_VERSION)
                .daemon(false)

            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (service == null) {
                        if (continuation.isActive) continuation.resume(null)
                        return
                    }
                    val output = runCatching {
                        IUserService.Stub.asInterface(service).exec(command)
                    }.getOrElse {
                        LogUtil.e(AppConfig.TAG, "Shizuku user service call failed", it)
                        null
                    }
                    runCatching { Shizuku.unbindUserService(args, this, false) }
                    if (continuation.isActive) continuation.resume(output)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }

            runCatching { Shizuku.bindUserService(args, connection) }
                .onFailure {
                    LogUtil.e(AppConfig.TAG, "Failed to bind the Shizuku user service", it)
                    if (continuation.isActive) continuation.resume(null)
                }
        }

    /** Single-quotes [value] for `sh -c`, the quoting `pm install` needs for a path with spaces. */
    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
