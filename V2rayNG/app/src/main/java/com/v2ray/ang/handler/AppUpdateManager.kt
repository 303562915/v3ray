package com.v2ray.ang.handler

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.dto.UpdateRoute
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * In-app update download and installation for the self-hosted distribution channel.
 *
 * The release APK is downloaded into the application cache, shared through the existing
 * `{applicationId}.cache` FileProvider and handed to the system package installer, so an
 * update finishes without opening a browser.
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
     */
    data class InstallResult(val outcome: InstallOutcome, val detail: String = "")

    private const val MIME_APK = "application/vnd.android.package-archive"
    private const val UPDATE_DIR = "update"
    private const val CONNECT_TIMEOUT_SECONDS = 10L
    private const val READ_TIMEOUT_SECONDS = 120L
    private const val LOOPBACK = "127.0.0.1"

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
     * Each route is probed first so a blocked host is skipped instead of burning a connect
     * timeout; the reachable route is moved to the front and the rest stay as fallbacks. Inside a
     * route the request goes through the local proxy port used by the core first, then directly, so
     * updates leave over the same egress the browser uses and still work when the core is off.
     *
     * @param onSource called with the route about to be attempted, so the UI can show whether the
     *   package is coming from the image bed or from GitHub.
     */
    suspend fun download(
        context: Context,
        routes: List<UpdateRoute>,
        fileName: String,
        expectedSha256: String? = null,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> },
        onSource: (UpdateRoute) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        val usable = routes.filter { it.url.isNotBlank() }
        if (usable.isEmpty()) return@withContext null

        val target = File(updateDirectory(context), fileName)
        // A package that is already here and still matches the manifest is reused: the
        // install path is retried whenever the system installer was refused, and downloading
        // the same 75 MB again on every retry is what makes a failed update feel endless.
        if (target.exists() && target.length() > 0L && matchesSha256(target, expectedSha256)) {
            LogUtil.i(AppConfig.TAG, "复用已下载的更新包：${target.name}")
            return@withContext target
        }
        clearDownloads(context)

        val proxyPort = runCatching { SettingsManager.getHttpPort() }.getOrDefault(0)
        val preferred = UpdateSourceProbe.firstReachable(usable, proxyPort)
        val ordered = if (preferred == null) {
            usable
        } else {
            listOf(preferred) + usable.filter { it.url != preferred.url }
        }

        // The local proxy goes first and the raw network is the fallback. This app's own package is
        // excluded from the VPN (otherwise the tunnel would loop back into itself), so a direct
        // request leaves over the carrier network while the browser leaves through the node: on a
        // network where the release hosts are throttled, the slow-but-working direct path never
        // fails and would be kept forever, which is what makes the in-app download crawl while the
        // browser is fast. A dead proxy port refuses immediately, so this costs nothing when the
        // core is off.
        val ports = buildList {
            if (proxyPort > 0) add(proxyPort)
            add(0)
        }

        for (route in ordered) {
            ensureActive()
            onSource(route)
            for (httpPort in ports) {
                ensureActive()
                val ok = runCatching {
                    downloadOnce(route.url, target, httpPort, onProgress)
                }.getOrElse {
                    LogUtil.e(
                        AppConfig.TAG,
                        "Update download failed from ${route.channel.label} (proxyPort=$httpPort)",
                        it
                    )
                    false
                }
                if (ok && target.length() > 0L) {
                    // A package whose bytes are not the ones the manifest published is a failure the
                    // user cannot act on: the installer would only say "can't parse the package".
                    // The whole route is dropped instead of retrying its second port.
                    if (!matchesSha256(target, expectedSha256)) {
                        LogUtil.w(
                            AppConfig.TAG,
                            "更新包校验值对不上（源 ${route.channel.label}），丢掉换下一个源"
                        )
                        target.delete()
                        break
                    }
                    LogUtil.i(
                        AppConfig.TAG,
                        "Update downloaded from ${route.channel.label} (proxyPort=$httpPort)"
                    )
                    return@withContext target
                }
                // A partial file from one route must never be resumed from another one.
                target.delete()
            }
        }

        LogUtil.w(AppConfig.TAG, "Every update route failed (${ordered.size} tried)")
        null
    }

    /** Single-URL overload for callers that already resolved one link. */
    suspend fun download(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): File? = download(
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
     * A Shizuku that is present but unauthorized no longer ends the attempt: the permission is
     * requested and the system installer is opened right away, so one tap on "update" always puts
     * an install dialog on screen instead of only a toast.
     */
    suspend fun install(
        context: Context,
        apkFile: File,
        onStage: (UpdateInstallStage, Int) -> Unit = { _, _ -> },
    ): InstallResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) return InstallResult(InstallOutcome.FAILED, "安装包不见了")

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
            val outcome = ShizukuInstaller.install(context, apkFile, onStage)
            if (outcome.installed) return InstallResult(InstallOutcome.INSTALLED_SILENTLY)
            silentReport = outcome.report
        }

        if (!canRequestPackageInstalls(context)) {
            openInstallPermissionSettings(context)
            return InstallResult(InstallOutcome.PERMISSION_REQUIRED, silentReport)
        }

        onStage(UpdateInstallStage.SYSTEM, UpdateInstallStage.PROGRESS_UNKNOWN)
        return if (openInstaller(context, apkFile)) {
            InstallResult(InstallOutcome.INSTALLER_OPENED, silentReport)
        } else {
            InstallResult(
                InstallOutcome.FAILED,
                silentReport.ifBlank { "没有安装器接这个更新包" },
            )
        }
    }

    /** Open the system package installer for [apkFile]. */
    private fun openInstaller(context: Context, apkFile: File): Boolean {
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

    /** Build a cache-file name that keeps the ABI and version visible to the user. */
    fun apkFileName(version: String): String {
        val safeVersion = version.ifBlank { "latest" }.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return "v3ray_${safeVersion}_${abi}.apk"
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

    private fun downloadOnce(
        url: String,
        target: File,
        httpPort: Int,
        onProgress: (Long, Long) -> Unit
    ): Boolean {
        val client = buildClient(httpPort)
        val requestBuilder = Request.Builder()
            .url(url)
            .get()
        if (httpPort > 0) {
            val username = SettingsManager.getSocksUsername()
            val password = SettingsManager.getSocksPassword()
            if (!username.isNullOrBlank() && !password.isNullOrBlank()) {
                requestBuilder.header("Proxy-Authorization", Credentials.basic(username, password))
            }
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                LogUtil.w(AppConfig.TAG, "Update download returned code=${response.code}")
                return false
            }
            val body = response.body ?: return false
            val total = body.contentLength()
            var downloaded = 0L
            var lastStep = -1L

            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        // Report once per percent of an announced size, and once per chunk when
                        // the server announces none. The 8 KB default buffer reads eight times as
                        // often as this 64 KB chunk: that both slows the transfer down on a
                        // high-latency host and makes the bar stutter.
                        val step = if (total > 0) downloaded * 100 / total else downloaded / DOWNLOAD_BUFFER_BYTES
                        if (step != lastStep) {
                            lastStep = step
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(downloaded, total)
            return true
        }
    }

    private fun buildClient(httpPort: Int): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (httpPort > 0) {
            builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(LOOPBACK, httpPort)))
        }
        return builder.build()
    }

    /** Bytes per read: 64 KB matches unicanta and cuts syscalls eightfold against the 8 KB default. */
    private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
}
