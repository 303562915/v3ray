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
     * [notReady] says the privileged runtime answered but this attempt could not reach it: Shizuku is
     * running and the user service did not bind yet. Only that case is worth waiting for. A runtime
     * that is **not running / not authorized** is answered as a normal refusal, because waiting
     * cannot switch it back on — see [ShizukuInstaller.Outcome.notReady].
     */
    data class InstallResult(
        val outcome: InstallOutcome,
        val detail: String = "",
        val notReady: Boolean = false,
    )

    private const val MIME_APK = "application/vnd.android.package-archive"
    private const val UPDATE_DIR = "updates"
    private const val LOOPBACK = "127.0.0.1"

    /** Bytes per read: 64 KB keeps syscalls low on a high-latency host. */
    private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024

    /** 能接「装一个 APK」这件事的第三方安装器（InstallerX 及其社区分支）。 */
    private val INSTALLER_X_PACKAGES = listOf(
        "com.rosan.installer.x",
        "com.rosan.installer.x.revived",
    )

    /**
     * 更新包的存放目录：`getExternalFilesDir("updates")`，和参考项目一致。
     *
     * 外部私有目录（`Android/data/<包名>/files/updates`）比 cacheDir 好在两处：卸载应用时随应用
     * 一起清掉、又不会被系统当成缓存随手回收；同时**不是** public 的 `Download/`，别人读不到，
     * MIUI 之类的系统也不会把它当"用户下的东西"再拦一道。真的拿不到外部目录（少数设备）才退回
     * cacheDir。
     */
    fun updateDirectory(context: Context): File {
        val directory = context.getExternalFilesDir(UPDATE_DIR) ?: File(context.cacheDir, UPDATE_DIR)
        if (!directory.exists()) directory.mkdirs()
        return directory
    }

    /** Remove packages left behind by previous update attempts. */
    fun clearDownloads(context: Context) {
        runCatching {
            updateDirectory(context).listFiles()?.forEach { if (it.isFile) it.delete() }
        }
    }

    /**
     * 清掉上一次留下的包：只留这一次要写的那个（和它的 `.part`）。
     *
     * 每下一版都留一个 30–75 MB 的包，目录会随着版本数一直长；而旧包既装不上（签名/版本都不是
     * 这一版），也没有人再要。参考项目在同一个位置做同样的事。
     */
    private fun sweepStale(directory: File, keep: File, keepPartial: File) {
        runCatching {
            directory.listFiles()?.forEach { file ->
                if (file.isFile && file != keep && file != keepPartial && file.name != keep.name + ".part") {
                    if (file.delete()) {
                        UpdateLog.i("清掉旧的更新包 ${file.name}")
                    } else {
                        UpdateLog.w("旧的更新包删不掉：${file.name}")
                    }
                }
            }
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
            UpdateLog.e("Failed to open unknown-app-source settings", it)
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
            UpdateLog.e("更新目录建不了：${directory.absolutePath}")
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
                UpdateLog.i("复用已下载的更新包：${candidate.name}（${candidate.absolutePath}）")
                sweepStale(directory, candidate, partialFor(index))
                return@withContext UpdateDownloadResult.Done(candidate, candidate.length())
            }
        }
        // 新的一趟：先把上一版留下的包清掉，只留这一次要写的两个名字。
        sweepStale(directory, targetFor(0), partialFor(0))

        val proxyPort = runCatching { SettingsManager.getHttpPort() }.getOrDefault(0)
        val ports = buildList {
            // 代理在前：开着节点时下载走节点出口（图床 / GitHub 都更稳），这正是「浏览器快、应用里
            // 慢」的直接解。端口没开时 127.0.0.1 会立刻拒绝，代价只是一次即时失败，接着落直连。
            // 代理失败 / 断流才轮到直连，两条线在重试间轮换，不把用户钉死在任何一条上。
            if (proxyPort > 0) add(proxyPort)
            add(0)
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
            // 与参考项目同一形制：`下载源 1/2（imagebed）：<url>`，一眼看出这一趟在哪条线上。
            UpdateLog.i("下载源 ${index + 1}/${usable.size}（${route.channel.label}）：${route.url}")
            // 日志页的「线路」那一行：换源时会连着出现两条，正好说明「图床没成功、掉回 GitHub」。
            UpdateLog.route("更新包 · " + if (route.channel == UpdateChannel.IMAGE_BED) "国内图床" else "GitHub")
            val target = targetFor(index)
            val partial = partialFor(index)
            for (attempt in 1..UpdatePolicy.DOWNLOAD_ATTEMPTS) {
                ensureActive()
                val httpPort = ports[(attempt - 1) % ports.size]
                val result = runCatching {
                    transferOnce(route.url, partial, httpPort, onProgress)
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    UpdateLog.e("Update download failed from ${route.channel.label} (proxyPort=$httpPort)",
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
                            UpdateLog.w("更新包校验值对不上（源 ${route.channel.label}），丢掉换下一个源"
                            )
                            partial.delete()
                            lastFailure = UpdateDownloadFailure.CHECKSUM
                            break
                        }
                        // `settle`: a package under its final name is a finished one, which is
                        // what makes "reuse what is on disk" safe on the next attempt.
                        if (target.exists()) target.delete()
                        if (!partial.renameTo(target)) {
                            UpdateLog.w("更新包改名失败：${partial.name}")
                            partial.copyTo(target, overwrite = true)
                            partial.delete()
                        }
                        UpdateLog.i("Update downloaded from ${route.channel.label} (proxyPort=$httpPort, 第 $attempt 次)"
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
                            UpdateLog.w("第 $attempt/${UpdatePolicy.DOWNLOAD_ATTEMPTS} 次失败（${result.failure}），" +
                                    "${wait} ms 后续传：${route.channel.label}"
                            )
                            delay(wait)
                        }
                    }
                }
            }
        }

        UpdateLog.w("Every update route failed (${usable.size} routes)")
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

        // The chosen channel decides which silent `pm install` routes run before installer fallback.
        var installRoute = MmkvManager.decodeSettingsString(
            AppConfig.PREF_SILENT_INSTALL_ROUTE,
            AppConfig.INSTALL_ROUTE_AUTO
        ) ?: AppConfig.INSTALL_ROUTE_AUTO
        // Migrate the previous combined-picker choice: InstallerX had disabled both silent routes,
        // which guaranteed this app skipped pm install even when Shizuku/root were ready.
        val savedInstaller = MmkvManager.decodeSettingsString(
            AppConfig.PREF_INSTALLER,
            AppConfig.INSTALLER_AUTO,
        ) ?: AppConfig.INSTALLER_AUTO
        val migrated = UpdatePolicy.migrateLegacyInstallerChoice(installRoute, savedInstaller)
        if (migrated.first != installRoute || migrated.second != savedInstaller) {
            installRoute = migrated.first
            MmkvManager.encodeSettings(AppConfig.PREF_SILENT_INSTALL_ROUTE, migrated.first)
            MmkvManager.encodeSettings(AppConfig.PREF_INSTALLER, migrated.second)
            UpdateLog.i("安装偏好迁移：旧 InstallerX 选择改为自动静默安装")
        }
        // 这台手机既没有 Shizuku 也没有 root：静默通道一条都走不通。别在这儿等 ——
        // 等下去只有 20 → 30 → 60 → 120 秒的空转，屏幕上什么都不会弹，读到的就是「它一直在这等」。
        // 直接交给安装器，那才是这一步真正能做成事的地方。
        // 「为什么不自动装」最先要看的一行：选了哪条通道、运行时在不在、有没有第三方安装器。
        val access = ShizukuInstaller.access(context)
        val rootAvailable = ShizukuInstaller.rootLikely(context)
        val installerX = installerXPackage(context)
        UpdateLog.installI(
            "偏好=$installRoute Shizuku=$access rootAvailable=$rootAvailable " +
                "InstallerX=${installerX ?: "无"} APK=${apkFile.name}"
        )
        val runtimeThere = access != ShizukuInstaller.Access.MISSING || rootAvailable
        var silentReport = ""
        if (installRoute != AppConfig.INSTALL_ROUTE_OFF && !runtimeThere) {
            UpdateLog.i("静默安装跳过：这台手机没有 Shizuku、也没有 root，直接交给安装器")
        } else if (installRoute != AppConfig.INSTALL_ROUTE_OFF) {
            // Authorization is asked for here, but the attempt goes ahead either way: inside
            // `install` an unavailable or unauthorized Shizuku only skips its own channels, so the
            // root route still gets its turn instead of the whole silent path being abandoned.
            if (ShizukuInstaller.isAvailable() && !ShizukuInstaller.hasPermission()) {
                UpdateLog.w("Shizuku 在运行但本应用没被授权：发起授权，等 2.5 秒后再看")
                ShizukuInstaller.requestPermission()
                // Give the grant dialog a moment before deciding: continuing immediately reads the
                // permission as still denied and drops to the system installer over a grant the
                // user is in the middle of giving.
                delay(2_500)
            }
            val silent = ShizukuInstaller.install(context, apkFile, onStage)
            if (silent.installed) {
                UpdateLog.installI("静默 pm install 完成 APK=${apkFile.name}")
                return InstallResult(InstallOutcome.INSTALLED_SILENTLY)
            }
            silentReport = silent.report
            // No channel reached `pm install`: the runtime was not there. The package was never
            // judged, so the caller waits and retries instead of pinning this version.
            if (silent.notReady) {
                UpdateLog.w("静默安装没开始（运行时没就绪）：$silentReport")
                return InstallResult(InstallOutcome.FAILED, silentReport, notReady = true)
            }
            UpdateLog.w("静默通道全部没成（不再等运行时）：$silentReport")
        }

        if (!canRequestPackageInstalls(context)) {
            // 静默 pm 通道全部失败后统一交给系统安装器；不再因设备上安装了第三方安装器
            // 而绕过未知来源权限或改变安装路径。
            UpdateLog.w("没有「安装未知应用」权限：打开系统设置页")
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

    /**
     * 把包交给一个安装器：[apkFile] 通过 FileProvider 变成 `content://`，再按偏好投递。
     *
     * 顺序由 [AppConfig.PREF_INSTALLER] 决定：`auto`（默认）静默特权通道失败后直接走系统安装器，
     * 与参考项目 unicanta 的回退顺序一致；`system` 永远走系统安装器；`installer_x` 才指定
     * InstallerX。InstallerX 的意义在于国产 ROM 那一关：MIUI 的安装器会强制停留十秒、还要再确认一次，
     * 而 InstallerX 走的是它自己的通道（Shizuku / shell），一次点完就装。
     */
    fun requestInstall(context: Context, apkFile: File): Boolean {
        val target = MmkvManager.decodeSettingsString(
            AppConfig.PREF_INSTALLER,
            AppConfig.INSTALLER_AUTO
        ) ?: AppConfig.INSTALLER_AUTO
        val installerX = installerXPackage(context)
        // auto 的默认回退与 unicanta 一致：静默通道失败后交给系统安装器；只有用户明确选择
        // InstallerX 时才指定它，避免设备上装了 InstallerX 就悄悄改变默认安装流程。
        if (target == AppConfig.INSTALLER_X) {
            if (installerX != null && openInstallerX(context, apkFile, installerX)) {
                UpdateLog.installI("显式选择 InstallerX，已启动 APK=${apkFile.name}")
                return true
            }
            UpdateLog.installW("InstallerX 未接收 APK，回退系统安装器：${apkFile.name}")
        }
        return openSystemInstaller(context, apkFile)
    }

    /** 系统安装器：`ACTION_VIEW` + apk MIME。 */
    private fun openSystemInstaller(context: Context, apkFile: File): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.cache", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MIME_APK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            UpdateLog.installE("启动系统 APK 安装界面失败", it)
            false
        }
    }

    /**
     * InstallerX：同一个 `ACTION_VIEW` + apk MIME，但**指定包名**，所以不会被 MIUI 自带的安装器
     * 抢先接走。它的 manifest 就声明了这个 filter（VIEW / INSTALL_PACKAGE / SEND），所以这是它
     * 官方支持的那条入口，不需要任何私有 Action。
     */
    private fun openInstallerX(context: Context, apkFile: File, packageName: String): Boolean {
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.cache", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MIME_APK)
                setPackage(packageName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse {
            UpdateLog.installW("启动 InstallerX 失败：${it.message}")
            false
        }
    }

    /** 这台手机是否装了 InstallerX（官方或社区分支）。 */
    fun installerXPresent(context: Context): Boolean = installerXPackage(context) != null

    /** 这台手机装了哪个 InstallerX（官方或社区分支），没有就是 null。 */
    private fun installerXPackage(context: Context): String? = INSTALLER_X_PACKAGES.firstOrNull { name ->
        runCatching { context.packageManager.getLaunchIntentForPackage(name) != null }
            .getOrDefault(false) ||
            runCatching {
                context.packageManager.getPackageInfo(name, 0)
                true
            }.getOrDefault(false)
    }

    /**
     * 装成功之后删掉下载下来的包。
     *
     * 参考项目同样在成功通道上删：包已经替换了应用本身，留着只是再占 30–75 MB。失败/交给安装器
     * 的那一路**不删** —— 那时包是用户唯一的退路（他可以自己点一次安装）。
     */
    fun deleteDownloadedPackage(apkFile: File) {
        if (!apkFile.exists()) return
        if (apkFile.delete()) {
            UpdateLog.i("已删除下载的安装包：${apkFile.name}")
        } else {
            UpdateLog.w("装上了但删不掉本地安装包：${apkFile.absolutePath}")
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
            UpdateLog.w("旧的半包不像 APK，丢掉重下：${target.name}")
            target.delete()
            have = 0L
        }
        // 与参考项目同一形制：地址 → 落盘文件名 → 已有多少字节（续传从哪儿接）。
        UpdateLog.i(
            "开始下载 $url → ${target.name}（已有 $have 字节" +
                if (httpPort > 0) "，走本地代理 :$httpPort）" else "，直连）"
        )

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
                UpdateLog.w("Update download returned code=${response.code}")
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
                                UpdateLog.w("下载太慢，停掉：${percent}%（已下 $received 字节）"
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
                UpdateLog.w("更新包传输中断（$failure）：$e")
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
