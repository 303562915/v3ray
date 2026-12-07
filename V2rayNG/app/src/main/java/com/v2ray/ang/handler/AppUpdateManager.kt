package com.v2ray.ang.handler

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateDownloadFailure
import com.v2ray.ang.dto.UpdateDownloadResult
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.dto.UpdateProgress
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 应用内更新的下载与安装。
 *
 * 与参考项目（unicanta）对齐的四件事，也是这一版和上一版最大的区别：
 *
 * 1. **断点续传**：半个包留在磁盘上，下一次请求带 `Range: bytes=<have>-` 接着写，代理节点掉一次
 *    只花重连的几秒，而不是把 75 MB 重下一遍。服务器忽略 Range（回 200）时截断重写，不会把两份
 *    字节粘成一个装不上的文件。
 * 2. **一个源一个 partial 名**：跨源续传会把图床那段 HTML 错误页接到已有字节后面，拼出来的既不是
 *    APK，也不能再续传。
 * 3. **太慢就停**：见 [UpdatePolicy.isDownloadTooSlow]。停下来的包仍然留着，下次接着下。
 * 4. **「装不上」分两种**：运行时那一刻没就绪（Shizuku 没起来、用户服务绑不上）和 `pm` 真的拒了
 *    这个包不是一回事。前者不该记成「这一版装不上」，也不该甩给系统安装器。
 */
object AppUpdateManager {

    /** How the last install attempt ended. */
    enum class InstallOutcome {
        INSTALLED_SILENTLY,
        INSTALLER_OPENED,
        SHIZUKU_PERMISSION_REQUIRED,
        PERMISSION_REQUIRED,
        FAILED,
    }

    /**
     * The outcome plus why it ended that way.
     *
     * [detail] carries the privileged channels' own refusals — one line each, `pm`'s answer
     * included. Without it every install failure reaches the user as the same sentence and the
     * cause (a signature clash, a version downgrade, a channel that could not read the file) is
     * only visible to someone reading the log.
     *
     * [notReady] says the privileged runtime was not there to ask: no channel ever reached
     * `pm install`. That is not a verdict on the package, so the caller waits and tries again
     * instead of pinning this version as "cannot install".
     */
    data class InstallResult(
        val outcome: InstallOutcome,
        val detail: String = "",
        val notReady: Boolean = false,
    )

    private const val MIME_APK = "application/vnd.android.package-archive"
    private const val UPDATE_DIR = "update"
    private const val LOOPBACK = "127.0.0.1"

    /** Bytes per read: 64 KB keeps syscalls low on a high-latency host. */
    private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

    /** Directory holding downloaded update packages. */
    fun updateDirectory(context: Context): File =
        File(context.cacheDir, UPDATE_DIR).apply { if (!exists()) mkdirs() }

    /** Remove packages left behind by previous update attempts. */
    fun clearDownloads(context: Context) {
        runCatching {
            updateDirectory(context).listFiles()?.forEach { if (it.isFile) it.delete() }
        }
    }

    /** Whether this app is currently allowed to install unknown packages. */
    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /** Open the system page where the user can allow installs from this app. */
    fun openInstallPermissionSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).setData(Uri.parse("package:${context.packageName}"))
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            LogUtil.e(AppConfig.TAG, "Failed to open unknown-app-source settings", it)
        }
    }

    /**
     * Download the release APK, walking the candidate routes in order.
     *
     * Each route is tried directly first and through the core's local HTTP proxy second, rotating
     * between the two on every retry: this app's package is excluded from its own VPN, so a direct
     * request leaves over the carrier network while the browser leaves through the node — and
     * which of the two is faster depends on the network, not on a rule. A dead proxy port refuses
     * immediately, so trying it costs nothing when the core is off.
     *
     * [onSource] fires before each route is attempted, so the UI can name the source; [onProgress]
     * receives a percentage (or [UpdateProgress.PROGRESS_UNKNOWN]) plus the measured speed, and
     * answers `false` when the transfer should be stopped — that is how "too slow" ends a download
     * without leaving a half-written file in an unknown state.
     */
    suspend fun download(
        context: Context,
        routes: List<UpdateRoute>,
        fileName: String,
        expectedSha256: String? = null,
        onSource: (UpdateRoute) -> Unit = {},
        onProgress: (UpdateProgress) -> Boolean = { true },
    ): UpdateDownloadResult = withContext(Dispatchers.IO) {
        val usable = routes.filter { it.url.isNotBlank() }.distinctBy { it.url }
        if (usable.isEmpty()) {
            return@withContext UpdateDownloadResult.Failed(UpdateDownloadFailure.UNKNOWN)
        }
        val directory = updateDirectory(context)
        if (!directory.isDirectory && !directory.mkdirs()) {
            LogUtil.e(AppConfig.TAG, "更新目录建不了：${directory.absolutePath}")
            return@withContext UpdateDownloadResult.Failed(UpdateDownloadFailure.STORAGE)
        }

        val baseName = fileName.removeSuffix(".apk").ifBlank { "update" }
        fun targetFor(index: Int): File =
            File(directory, if (index == 0) "$baseName.apk" else "$baseName-s$index.apk")
        // 一个源一个 partial 名：跨源续传会把图床那段错误页接到已有字节后面。
        fun partialFor(index: Int): File = File(directory, targetFor(index).name + ".part")

        // A package that already landed (its final name only exists after a complete transfer) is
        // reused: the install path is retried whenever the installer was refused, and downloading
        // the same 75 MB again on every retry is what makes a failed update feel endless.
        usable.indices.forEach { index ->
            val candidate = targetFor(index)
            if (isCompleteApk(candidate) && matchesSha256(candidate, expectedSha256)) {
                LogUtil.i(AppConfig.TAG, "复用已下载的更新包：${candidate.name}")
                return@withContext UpdateDownloadResult.Done(candidate, candidate.length())
            }
        }

        val proxyPort = runCatching { SettingsManager.getHttpPort() }.getOrDefault(0)
        val ports = buildList {
            // 直连在前：浏览器下得快就是这条路，先走它；只有直连整条不通时才退到核心的本地
            // HTTP 代理（那个端口才可能是慢的那一条）。上一版是「代理优先」，代理慢而不断时
            // 下载会永远挂在那条慢线上，这是「浏览器快、应用里慢」的直接原因。
            add(0)
            if (proxyPort > 0) add(proxyPort)
        }
        // Reachability is not probed here: the first attempt itself is the probe, and a route that
        // answers is simply the one whose bytes arrive. A probe would spend the same timeout twice.
        //
        // 重试与参考项目一致：一条线路最多试 [UpdatePolicy.DOWNLOAD_ATTEMPTS] 次，每次都从已落盘的
        // 字节续传。端口在两次重试之间轮换（直连 → 代理 → 直连 …）：「直连慢、代理通」和「代理慢、
        // 直连通」这两种网络都存在，固定其中一条就会一直挂在慢的那条上。
        var reached = UpdateProgress.PROGRESS_UNKNOWN
        var lastFailure = UpdateDownloadFailure.UNKNOWN

        for ((index, route) in usable.withIndex()) {
            ensureActive()
            onSource(route)
            val target = targetFor(index)
            val partial = partialFor(index)
            for (attempt in 1..UpdatePolicy.DOWNLOAD_ATTEMPTS) {
                ensureActive()
                val httpPort = ports[(attempt - 1) % ports.size]
                val result = runCatching {
                    transferOnce(route.url, partial, httpPort, onProgress)
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    LogUtil.e(
                        AppConfig.TAG,
                        "Update download failed from ${route.channel.label} (proxyPort=$httpPort)",
                        error
                    )
                    Attempt.Failed(classify(error), reached)
                }
                when (result) {
                    is Attempt.Done -> {
                        reached = 100
                        // A package whose bytes are not the ones the manifest published is a
                        // failure the user cannot act on: the installer would only say "can't
                        // parse the package". The route is dropped, not retried.
                        if (!matchesSha256(partial, expectedSha256)) {
                            LogUtil.w(
                                AppConfig.TAG,
                                "更新包校验值对不上（源 ${route.channel.label}），丢掉换下一个源"
                            )
                            partial.delete()
                            lastFailure = UpdateDownloadFailure.CHECKSUM
                            break
                        }
                        // `settle`: a package under its final name is a finished one, which is
                        // what makes "reuse what is on disk" safe on the next attempt.
                        if (target.exists()) target.delete()
                        if (!partial.renameTo(target)) {
                            LogUtil.w(AppConfig.TAG, "更新包改名失败：${partial.name}")
                            partial.copyTo(target, overwrite = true)
                            partial.delete()
                        }
                        LogUtil.i(
                            AppConfig.TAG,
                            "Update downloaded from ${route.channel.label} (proxyPort=$httpPort, 第 $attempt 次)"
                        )
                        return@withContext UpdateDownloadResult.Done(target, target.length())
                    }

                    // 太慢就是别再耗着：已经写下的字节留着，下一次续传。换源也一样慢 —— 判慢看的是
                    // 「这么久只走了这么点」，不是某一个域名。
                    is Attempt.TooSlow ->
                        return@withContext UpdateDownloadResult.TooSlow(result.reached)

                    is Attempt.Failed -> {
                        if (result.reached != UpdateProgress.PROGRESS_UNKNOWN) {
                            reached = result.reached
                        }
                        lastFailure = result.failure
                        // 磁盘满、目录不可写：等一会儿不会变好。
                        if (result.failure == UpdateDownloadFailure.STORAGE) {
                            return@withContext UpdateDownloadResult.Failed(
                                UpdateDownloadFailure.STORAGE,
                                reached,
                            )
                        }
                        if (attempt < UpdatePolicy.DOWNLOAD_ATTEMPTS) {
                            val wait = UpdatePolicy.downloadRetryDelayMillis(attempt)
                            LogUtil.w(
                                AppConfig.TAG,
                                "第 $attempt/${UpdatePolicy.DOWNLOAD_ATTEMPTS} 次失败（${result.failure}），" +
                                    "${wait} ms 后续传：${route.channel.label}"
                            )
                            delay(wait)
                        }
                    }
                }
            }
        }

        LogUtil.w(AppConfig.TAG, "Every update route failed (${usable.size} routes)")
        UpdateDownloadResult.Failed(lastFailure, reached)
    }

    /** Single-URL overload for callers that already resolved one link. */
    suspend fun download(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (UpdateProgress) -> Boolean = { true },
    ): UpdateDownloadResult = download(
        context = context,
        routes = listOf(UpdateRoute(UpdateChannel.GITHUB, url)),
        fileName = fileName,
        onProgress = onProgress,
    )

    /**
     * Hand a downloaded package to an installer.
     *
     * Shizuku is preferred when the user enabled it and already granted access, because it
     * installs silently. Otherwise the system installer is opened, which needs the "install
     * unknown apps" permission.
     *
     * [InstallResult.notReady] is answered **before** the system installer is opened on purpose:
     * "Shizuku was still starting" must not turn into "this build cannot install itself", which is
     * the state the next launch remembers and the automatic path refuses to retry.
     */
    suspend fun install(
        context: Context,
        apkFile: File,
        onStage: (UpdateInstallStage, Int) -> Unit = { _, _ -> },
    ): InstallResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return InstallResult(InstallOutcome.FAILED, "安装包不见了")
        }

        // The chosen channel decides whether the silent path runs at all; `auto` keeps the old
        // behaviour of trying Shizuku first and falling back to root.
        val installRoute = MmkvManager.decodeSettingsString(
            AppConfig.PREF_SILENT_INSTALL_ROUTE,
            AppConfig.INSTALL_ROUTE_AUTO
        ) ?: AppConfig.INSTALL_ROUTE_AUTO
        var silentReport = ""
        if (installRoute != AppConfig.INSTALL_ROUTE_OFF) {
            // Authorization is asked for here, but the attempt goes ahead either way: inside
            // `install` an unavailable or unauthorized Shizuku only skips its own channels, so the
            // root route still gets its turn instead of the whole silent path being abandoned.
            if (ShizukuInstaller.isAvailable() && !ShizukuInstaller.hasPermission()) {
                ShizukuInstaller.requestPermission()
                // Give the grant dialog a moment before deciding: continuing immediately reads the
                // permission as still denied and drops to the system installer over a grant the
                // user is in the middle of giving.
                delay(2_500)
            }
            val silent = ShizukuInstaller.install(context, apkFile, onStage)
            if (silent.installed) return InstallResult(InstallOutcome.INSTALLED_SILENTLY)
            silentReport = silent.report
            // No channel reached `pm install`: the runtime was not there. The package was never
            // judged, so the caller waits and retries instead of pinning this version.
            if (silent.notReady) {
                LogUtil.w(AppConfig.TAG, "静默安装没开始（运行时没就绪）：$silentReport")
                return InstallResult(InstallOutcome.FAILED, silentReport, notReady = true)
            }
        }

        if (!canRequestPackageInstalls(context)) {
            openInstallPermissionSettings(context)
            return InstallResult(InstallOutcome.PERMISSION_REQUIRED, silentReport)
        }

        onStage(UpdateInstallStage.SYSTEM, UpdateInstallStage.PROGRESS_UNKNOWN)
        return if (requestInstall(context, apkFile)) {
            InstallResult(InstallOutcome.INSTALLER_OPENED, silentReport)
        } else {
            InstallResult(
                InstallOutcome.FAILED,
                silentReport.ifBlank { "没有安装器接这个更新包" },
            )
        }
    }

    /** Open the system package installer for [apkFile]. */
    fun requestInstall(context: Context, apkFile: File): Boolean {
        return runCatching {
            val authority = "${context.packageName}.cache"
            val uri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MIME_APK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            LogUtil.e(AppConfig.TAG, "Failed to launch the package installer", it)
            false
        }
    }

    /** Build a cache-file name that keeps the version visible to the user. */
    fun apkFileName(version: String): String {
        val safeVersion = version.ifBlank { "latest" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return "v3ray_$safeVersion.apk"
    }

    /**
     * Whether [file] hashes to [expected], hex, case-insensitive.
     *
     * A blank [expected] means there is nothing to compare against — the stable channel's release
     * asset has no manifest — and answers true so that download is still accepted. The file is read
     * in 64 KB chunks: the universal package is 75 MB and hashing must not add a second copy of it
     * to the heap.
     */
    private fun matchesSha256(file: File, expected: String?): Boolean {
        if (expected.isNullOrBlank()) return true
        val digest = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    md.update(buffer, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull() ?: return false
        return digest.equals(expected.trim(), ignoreCase = true)
    }

    /**
     * Whether [file] starts like a whole APK: a ZIP begins with `PK`, and a file that does not is a
     * proxy's error page or a truncated transfer. Nothing that fails this may reach the installer,
     * and a partial that fails it is not a prefix worth resuming.
     */
    private fun isCompleteApk(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 4L) return false
        file.inputStream().use { input ->
            val head = ByteArray(2)
            input.read(head) == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        }
    }.getOrDefault(false)

    /** One transfer into [target], resuming from the bytes already there. */
    private fun transferOnce(
        url: String,
        target: File,
        httpPort: Int,
        onProgress: (UpdateProgress) -> Boolean,
    ): Attempt {
        var have = if (target.isFile) target.length() else 0L
        // A leftover that does not start like a ZIP is a proxy's error page, not a prefix worth
        // resuming; keeping it would poison every later attempt.
        if (have > 0L && !isCompleteApk(target)) {
            LogUtil.w(AppConfig.TAG, "旧的半包不像 APK，丢掉重下：${target.name}")
            target.delete()
            have = 0L
        }

        val requestBuilder = Request.Builder().url(url).get()
        if (have > 0L) requestBuilder.header("Range", "bytes=$have-")
        if (httpPort > 0) {
            val username = SettingsManager.getSocksUsername()
            val password = SettingsManager.getSocksPassword()
            if (!username.isNullOrBlank() && !password.isNullOrBlank()) {
                requestBuilder.header("Proxy-Authorization", Credentials.basic(username, password))
            }
        }

        buildClient(httpPort).newCall(requestBuilder.build()).execute().use { response ->
            // The partial is already at or past the announced length: start over.
            if (response.code == 416) {
                target.delete()
                return Attempt.Failed(UpdateDownloadFailure.NETWORK, UpdateProgress.PROGRESS_UNKNOWN)
            }
            if (!response.isSuccessful) {
                LogUtil.w(AppConfig.TAG, "Update download returned code=${response.code}")
                return Attempt.Failed(UpdateDownloadFailure.NETWORK, UpdateProgress.PROGRESS_UNKNOWN)
            }
            // 200 to a ranged request means the server ignored it: truncate rather than glue a
            // second copy onto the first.
            val resumed = have > 0L && response.code == 206
            if (!resumed) have = 0L
            val body = response.body ?: return Attempt.Failed(UpdateDownloadFailure.NETWORK, 0)
            val announced = body.contentLength()
            val total = if (announced > 0L) have + announced else -1L
            var received = have
            var lastBytes = have
            var lastPercent = if (total > 0L) {
                ((received * 100) / total).toInt()
            } else {
                UpdateProgress.PROGRESS_UNKNOWN
            }
            var bytesPerSecond = 0L
            val startedAt = SystemClock.elapsedRealtime()
            var lastMarkAt = startedAt
            var lastChangeAt = startedAt

            try {
                FileOutputStream(target, resumed).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            received += read
                            val now = SystemClock.elapsedRealtime()

                            // One measurement per 400 ms: denser is just jitter, sparser stops
                            // reading as movement.
                            if (now - lastMarkAt >= UpdatePolicy.SPEED_SAMPLE_MILLIS) {
                                val delta = received - lastBytes
                                if (delta > 0) bytesPerSecond = (delta * 1_000) / (now - lastMarkAt)
                                lastBytes = received
                                lastMarkAt = now
                            }

                            val percent = if (total > 0L) {
                                ((received * 100) / total).toInt().coerceIn(0, 100)
                            } else {
                                UpdateProgress.PROGRESS_UNKNOWN
                            }
                            if (percent != lastPercent) {
                                lastPercent = percent
                                lastChangeAt = now
                            }
                            // Reported per chunk, not per percent: the stall clock is driven by
                            // this callback, and a connection that stops moving sends no chunks —
                            // the read timeout is what ends that case.
                            if (UpdatePolicy.isDownloadTooSlow(
                                    elapsedSeconds = (now - startedAt) / 1_000,
                                    stalledSeconds = (now - lastChangeAt) / 1_000,
                                    percent = percent,
                                )
                            ) {
                                LogUtil.w(
                                    AppConfig.TAG,
                                    "下载太慢，停掉：${percent}%（已下 $received 字节）"
                                )
                                // Buffers are flushed by `use`; the bytes already written stay,
                                // because the next round resumes from them.
                                output.flush()
                                return Attempt.TooSlow(percent)
                            }
                            if (!onProgress(UpdateProgress(percent, bytesPerSecond))) {
                                output.flush()
                                return Attempt.TooSlow(percent)
                            }
                        }
                        output.flush()
                    }
                }
            } catch (e: IOException) {
                val failure = classify(e)
                LogUtil.w(AppConfig.TAG, "更新包传输中断（$failure）：$e")
                return Attempt.Failed(
                    failure,
                    if (total > 0L) {
                        ((received * 100) / total).toInt()
                    } else {
                        UpdateProgress.PROGRESS_UNKNOWN
                    },
                )
            }
            onProgress(UpdateProgress(100, bytesPerSecond))
            return Attempt.Done(received)
        }
    }

    /** What one `transferOnce` ended with. */
    private sealed interface Attempt {
        data class Done(val bytes: Long) : Attempt
        data class Failed(val failure: UpdateDownloadFailure, val reached: Int) : Attempt
        data class TooSlow(val reached: Int) : Attempt
    }

    private fun classify(error: Throwable): UpdateDownloadFailure = when (error) {
        is SocketTimeoutException, is InterruptedIOException -> UpdateDownloadFailure.TIMEOUT
        is IOException -> UpdateDownloadFailure.NETWORK
        else -> UpdateDownloadFailure.UNKNOWN
    }

    private fun buildClient(httpPort: Int): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(UpdatePolicy.CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // A socket that moves no bytes for this long is a broken proxy, not a slow server.
            .readTimeout(UpdatePolicy.STALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            // 一次下载的总上限：不能让「一直有字节、永远下不完」把界面钉在进度条上。
            .callTimeout(UpdatePolicy.DOWNLOAD_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (httpPort > 0) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, httpPort)))
        }
        return builder.build()
    }
}
