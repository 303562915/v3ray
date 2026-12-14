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
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.root.RootManager
import com.v2ray.ang.root.RootShell
import com.v2ray.ang.service.UserService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.atomic.AtomicReference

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

    /** The root route installs the same package through `su`, on its own timeout. */
    private const val ROOT_TIMEOUT_SECONDS = 120L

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

    /** Where a `su` binary usually is: AOSP's own, the older xbin, and the paths Magisk uses. */
    private val SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/debug_ramdisk/su",
        "/vendor/bin/su",
        "/system_ext/bin/su",
        "/product/bin/su",
        "/odm/bin/su",
    )

    /**
     * Root managers this build knows. Any of them means "ask for root", file on disk or not:
     * Magisk (stable, alpha, delta), KernelSU and its Next fork, APatch.
     */
    private val ROOT_MANAGER_PACKAGES = listOf(
        "com.topjohnwu.magisk",
        "io.github.vvb2060.magisk",
        "io.github.huskydg.magisk",
        "me.weishu.kernelsu",
        "com.rifsxd.ksunext",
        "me.bmax.apatch",
    )

    /**
     * How the last install attempt ended, plus one line per channel that refused.
     *
     * [notReady] is the answer to a different question than `installed`: **the runtime was there, but
     * this attempt never got as far as `pm install`** — the user service did not bind, the call timed
     * out, the binder was dead. That is worth waiting for: Shizuku is running, so the next bind often
     * succeeds.
     *
     * It is deliberately `false` when Shizuku is **not running / not authorized**: that is the user
     * having switched it off, and waiting 20 → 30 → 60 → 120 seconds cannot change it. Those go
     * straight to the installer, exactly like the reference project treats them.
     *
     * It is also `false` once any channel reached `pm`: `pm`'s refusal is about the package and comes
     * back the same whoever asks.
     */
    data class Outcome(
        val installed: Boolean,
        val report: String = "",
        val notReady: Boolean = false,
    )

    /**
     * Serialises install attempts; see [installLocked].
     *
     * One `pm install` at a time: every Shizuku channel and the root route stage through the same
     * `/data/local/tmp/.v3ray-update.apk`, so a second attempt would delete the package the first
     * one is about to hand to `pm`.
     */
    private val installLock = Mutex()

    // Keep the binder transaction isolated from the caller so a timeout can move to the next
    // channel immediately, matching unicanta's shared Shizuku shell behavior.
    private val commandScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * Shizuku user-service startup may need a retry when cold. Match the reference shared-shell
     * startup window so a slow first bind does not prematurely fall through to an interactive installer.
     */
    private const val BIND_ROUNDS = 3

    /** Maximum wait for each cold user-service bind, matching unicanta. */
    private const val BIND_TIMEOUT_MS = 10_000L

    /** Wait between two bind attempts; the previous one is dropped first. */
    private const val BIND_RETRY_DELAY_MS = 1_000L

    /** Wait for the single in-install Shizuku grant prompt before retrying the user-service bind. */
    private const val PERMISSION_PROMPT_WAIT_MS = 6_000L

    /** The user service binder, reused by every channel; see [ensureBinder]. */
    @Volatile
    private var binder: IBinder? = null

    private val bindLock = Mutex()

    /**
     * Shizuku 的 binder 是否收到过、且此刻还活着，由 Shizuku 自己的 listener 维护。
     *
     * 与参考项目（unicanta）的 `ShizukuPermission.binderStatus` 同一个做法：`pingBinder()` 每次
     * 都重新探测，binder 回收的那一刻会给出一个「没在运行」的假象，让「点一下授权」静默返回。
     * 这个标记跟着 `addBinderReceivedListener` / `addBinderDeadListener` 走，反映「曾收到、且没死」。
     */
    @Volatile
    private var binderStatus = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    /**
     * 本进程里服务端曾经说过「本应用没被授权」。
     *
     * `checkSelfPermission()` 的返回值会被 API 缓存成常量（拿到一次 GRANTED 就永远返回 GRANTED），
     * 而服务端判权限用的是 attach 时的快照。设置这个标记后 [hasPermission] 不再信那个缓存，
     * 界面会老实显示「未授权」，[requestPermission] 也会真的去申请。参考项目靠这条区分两者。
     */
    @Volatile
    private var lastDenialSeen = false

    init {
        // 与参考项目（unicanta）的 ShizukuPermission 同一个做法：字段初值先取一次当前状态，
        // 之后 binder 收到/回收交给 Shizuku 自己的 listener 维护。
        runCatching { Shizuku.addBinderDeadListener { binderStatus = false } }
        runCatching { Shizuku.addBinderReceivedListener { binderStatus = true } }
    }

    /**
     * Set once this attempt gave up on the user service, so the remaining channels do not each pay
     * the same bind wait again. Reset when the user starts a new install, because a grant given in
     * between is a new question.
     */
    @Volatile
    private var bindGaveUp = false

    /**
     * Whether this attempt got as far as running `pm install` on any channel.
     *
     * Reset when an install starts. Read at the end to answer [Outcome.notReady]: a package `pm`
     * never saw has not been refused for what it is.
     */
    @Volatile
    private var pmReached = false

    /** Bound the install-time authorization prompt to one per update attempt. */
    @Volatile
    private var permissionRequestedThisAttempt = false

    @Volatile
    private var userServiceArgs: Shizuku.UserServiceArgs? = null

    /** Completed by [connection] once the service is up; set while a bind is in flight. */
    private val pendingRef = AtomicReference<CompletableDeferred<IBinder?>?>(null)

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null) binder = service
            pendingRef.get()?.complete(service)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }

    /** True when the Shizuku server is installed and reachable. */
    fun isAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    /**
     * 运行时能答话吗（binder 曾收到、且不是 pre-v11）。授权请求以它为准。
     *
     * 与 [isAvailable] 的区别：这里看的是 [binderStatus]（listener 维护，稳），并额外排掉
     * pre-v11 的老服务端——那种服务端 `requestPermission` 的协议不一样，弹了也是白弹。
     */
    private fun runtimeReady(): Boolean =
        binderStatus && runCatching { !Shizuku.isPreV11() }.getOrDefault(true)

    /**
     * Shizuku 的 binder 在、且本应用能读到自己的 uid（即已被授权）。
     *
     * 与 [isAvailable] 的区别：`pingBinder` 只看 binder 在不在，`getUid()` 在没授权时返回 -1。
     * 「binder 在但没授权」正是绑定会抛 `requires permission` 的那一种，它值得重新申请授权；
     * 而「binder 都不在」（Shizuku 没开）再去弹授权框只是白弹。参考项目靠这条区分两者。
     */
    private fun runtimeAlive(): Boolean =
        runCatching { Shizuku.pingBinder() && Shizuku.getUid() != -1 }.getOrDefault(false)

    /** True when this app has already been granted Shizuku access. */
    fun hasPermission(): Boolean = runCatching {
        // 被服务端拒过就不再信 API 那个缓存值（checkSelfPermission 拿到一次 GRANTED 就永远 GRANTED）。
        if (lastDenialSeen) return@runCatching false
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /**
     * 记录一次「服务端把本应用的调用按未授权拒了」。
     *
     * 由 [ensureBinder] 在 `addUserService` 抛 `requires permission` 时调用；标记只在本进程有效，
     * 进程重启后用最新状态重新判——那正是想要的，因为重启后服务端的 ClientRecord 也重建了。
     */
    fun noteServerDenied() {
        lastDenialSeen = true
    }

    /** 授权确认走完之后清掉「被拒」标记，让界面按最新状态显示。 */
    fun clearDenial() {
        lastDenialSeen = false
    }

    /**
     * Ask the user to authorize this app inside the Shizuku app.
     *
     * The result is collected through Shizuku's own listener rather than through the Activity's
     * `onRequestPermissionsResult`: nobody forwards that callback in this app, and a request whose
     * answer has no reader is a request Shizuku may refuse to show at all — which is exactly what
     * "I tapped update and nothing happened" looks like.
     */
    fun requestPermission(
        requestCode: Int = PERMISSION_REQUEST_CODE,
        onResult: ((granted: Boolean) -> Unit)? = null,
    ) {
        // 运行时不在 / 太老，弹授权框只是白弹；记一行日志而不是静默返回，这样「点了没反应」能在
        // 日志里看到原因（Stellar / Shizuku 都是这一条）。
        if (!runtimeReady()) {
            UpdateLog.w(
                "Shizuku 授权请求未发出：binder=$binderStatus, " +
                    "preV11=${runCatching { Shizuku.isPreV11() }.getOrDefault(true)}"
            )
            return
        }
        if (hasPermission()) {
            // 已经授权过：不弹框，直接按「已授权」回报，让调用方立刻回读状态。
            onResult?.invoke(true)
            return
        }
        runCatching {
            val listener = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    Shizuku.removeRequestPermissionResultListener(this)
                    UpdateLog.i("Shizuku permission result: $grantResult")
                    val granted = grantResult == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        // The grant arrived: the next attempt can bind without asking again.
                        bindGaveUp = false
                        clearDenial()
                    }
                    onResult?.invoke(granted)
                }
            }
            Shizuku.addRequestPermissionResultListener(listener)
            Shizuku.requestPermission(requestCode)
        }.onFailure {
            UpdateLog.e("Shizuku permission request failed", it)
            onResult?.invoke(false)
        }
    }

    /**
     * What stands between the user and a silent install, for the settings row.
     *
     * The four answers lead to different actions — install a runtime, start it, grant this app,
     * or nothing at all — so the row names the one that applies instead of showing a bare switch.
     */
    enum class Access {
        /** Runtime is up and this app is authorized: installs go silently. */
        READY,

        /** Runtime is up but this app has not been granted access yet. */
        UNAUTHORIZED,

        /** A runtime is installed but its service is not running. */
        NOT_RUNNING,

        /** Neither Shizuku nor Stellar is on this phone. */
        MISSING,
    }

    /** Shizuku, and the Stellar fork that speaks the same API under its own package. */
    private val RUNTIME_PACKAGES = listOf("moe.shizuku.privileged.api", "roro.stellar.manager")

    fun access(context: Context): Access = when {
        isAvailable() -> if (hasPermission()) Access.READY else Access.UNAUTHORIZED
        runtimeInstalled(context) -> Access.NOT_RUNNING
        else -> Access.MISSING
    }

    private fun runtimeInstalled(context: Context): Boolean = RUNTIME_PACKAGES.any { name ->
        runCatching { context.packageManager.getLaunchIntentForPackage(name) != null }
            .getOrDefault(false)
    }

    /**
     * Install [file] silently, trying every channel that can work on this Android version.
     *
     * The channels are ordered by what is actually able to succeed, not by tidiness: on Q+ the two
     * that hand `pm` a FUSE path are tried last and only for the report, because SELinux refuses
     * them there. Each refusal keeps its own line — "装不上" is not actionable, "复制到
     * /data/local/tmp 失败" is.
     */
    suspend fun install(
        context: Context,
        file: File,
        onStage: (UpdateInstallStage, Int) -> Unit = { _, _ -> },
    ): Outcome = installLock.withLock { installLocked(context, file, onStage) }

    /**
     * The body of [install]; only ever runs while [installLock] is held.
     *
     * [onStage] is called on the IO thread before every step that can take a noticeable amount of
     * time, with [UpdateInstallStage.PROGRESS_UNKNOWN] for the ones that cannot report progress.
     */
    private suspend fun installLocked(
        context: Context,
        file: File,
        onStage: (UpdateInstallStage, Int) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        onStage(UpdateInstallStage.PREPARING, UpdateInstallStage.PROGRESS_UNKNOWN)
        // A fresh attempt is a fresh question: forget the previous bind verdict so a Shizuku that
        // was started or re-granted in between gets its chance.
        bindGaveUp = false
        binder = null
        // This attempt's start, for the "pm was cut off but the package landed" check at the end.
        val startedAt = System.currentTimeMillis()
        if (!file.exists() || file.length() <= 0L) return@withContext Outcome(false, "安装包不见了")

        val expectedBytes = file.length()
        val attempts = linkedMapOf<String, String>()
        // See [Outcome.notReady]: a fresh attempt has not reached `pm` yet.
        pmReached = false

        // `auto` 的顺序是 root → Shizuku → 系统安装器；显式选择只走那一条，装了 root 和 Shizuku
        // 的手机不会因为一次更新就收到用户没要的 su 授权框。
        val route = MmkvManager.decodeSettingsString(
            AppConfig.PREF_SILENT_INSTALL_ROUTE,
            AppConfig.INSTALL_ROUTE_AUTO
        ) ?: AppConfig.INSTALL_ROUTE_AUTO
        val allowShizuku = route != AppConfig.INSTALL_ROUTE_ROOT
        val allowRoot = route != AppConfig.INSTALL_ROUTE_SHIZUKU

        suspend fun attempt(channel: String, block: suspend () -> String?): Boolean {
            // 与参考项目同一形制：每试一条通道先留一行，成功再说 `更新包由「X」装上`，
            // 失败再说一句为什么 —— 日志按顺序读下来就是这一趟安装走过的路。
            UpdateInstallReceipt.updateChannel(channel)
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
            UpdateLog.installW("通道失败=$channel 原因=$failure")
            return false
        }

        // Shizuku 不在运行、或本应用没被授权：三条静默通道一条都不试。硬试只会每条都回同一句
        // `requires permission`，白等三次超时；运行时不在了就该交给 root / 系统安装器。
        //
        // [runtimeAbsent] 与「等一会儿再试」是两件事（参考项目同样是这么分的）：「没在运行」是用户
        // 把它关了，等 20 → 30 → 60 → 120 秒也不会自己起来，那种要**立刻**交给安装器；只有「在运行、
        // 但这次没绑上」才值得再试。

        // 「自动」的第一段：这台手机有 su 就先走 root。没有 root 的手机在这里只做一次文件 /
        // root 管理器的存在性检查，不弹任何框，接着才轮到 Shizuku。
        var runtimeAbsent = false
        if (route == AppConfig.INSTALL_ROUTE_AUTO && rootMayBeAvailable(context)) {
            if (attempt("root") { installAsRoot(file, onStage) }) {
                return@withContext succeeded(attempts, "root", file)
            }
        }

        if (!allowShizuku) {
            attempts["Shizuku"] = "设置里选的是 root 通道，跳过"
        } else if (!isAvailable()) {
            runtimeAbsent = true
            attempts["Shizuku"] = "没在运行：改用下面的通道"
            UpdateLog.w("Shizuku 不可用（${attempts["Shizuku"]}），跳过静默通道")
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            onStage(UpdateInstallStage.STAGING, UpdateInstallStage.PROGRESS_UNKNOWN)
            val staged = stageInDownloads(context, file, onStage)
            try {
                val stagedPath = staged?.first
                var stagedRowDeleted = false
                fun deleteStagedRowBeforeInstall() {
                    if (stagedRowDeleted) return
                    stagedRowDeleted = true
                    staged?.second?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
                }
                // 1) Public Downloads → one `cp` → /data/local/tmp → `pm install`. The shell reads
                //    shared storage, system_server reads tmp, so both ends can see the bytes.
                if (stagedPath != null &&
                    attempt("Shizuku·临时目录") {
                        copyToTmpAndInstall(context, stagedPath, expectedBytes, onStage) {
                            deleteStagedRowBeforeInstall()
                        }
                    }
                ) {
                    return@withContext succeeded(attempts, "Shizuku·临时目录", file)
                }

                // 2) MediaStore wrote nothing (no downloads access / storage full) or the shell
                //    cannot read shared storage: push chunk by chunk. Slower, but it only needs
                //    Shizuku to work.
                deleteStagedRowBeforeInstall()
                if (attempt("Shizuku·临时目录（推送）") { pushToTmpAndInstall(context, file, onStage) }) {
                    return@withContext succeeded(attempts, "Shizuku·临时目录（推送）", file)
                }

                // 3) The two FUSE channels: expected to be refused on Q+, kept for ROMs that never
                //    closed the hole. They are tried last, so a working channel above never pays
                //    for them — but a ROM that does allow them still counts as installed here.
                if (attempt("Shizuku·应用目录") { installFrom(context, file.absolutePath, onStage) }) {
                    return@withContext succeeded(attempts, "Shizuku·应用目录", file)
                }
                if (stagedPath != null && attempt("Shizuku·下载目录") {
                        deleteStagedRowBeforeInstall()
                        installFrom(context, stagedPath, onStage)
                    }) {
                    return@withContext succeeded(attempts, "Shizuku·下载目录", file)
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
            if (attempt("Shizuku·应用目录") { installFrom(context, file.absolutePath, onStage) }) {
                return@withContext succeeded(attempts, "Shizuku·应用目录", file)
            }
            if (attempt("Shizuku·临时目录（推送）") { pushToTmpAndInstall(context, file, onStage) }) {
                return@withContext succeeded(attempts, "Shizuku·临时目录（推送）", file)
            }
        }

        // 显式选 root 时这里是最后一步；「自动」已经在最前面试过 root，不再重复弹授权框。
        // `INSTALL_FAILED_*` 这种答复是包本身的问题，换谁来装都是同一句，不值得再弹一次 su。
        //
        //「这台手机没有 su」不算一条失败尝试，只算这条路没得走：把它塞进 attempts 会让报告多一行
        // 与本次失败无关的内容。
        val rootSkipped: String
        if (!allowRoot) {
            rootSkipped = "root：设置里选的是 Shizuku 通道，跳过"
        } else if (!rootMayBeAvailable(context)) {
            rootSkipped = "root：这台手机没有 su"
        } else if (route == AppConfig.INSTALL_ROUTE_AUTO) {
            rootSkipped = ""
        } else if (!attempts.values.any { looksLikeAccessProblem(it) }) {
            rootSkipped = "root：没试：上面的失败不是权限或路径问题"
        } else if (attempt("root") { installAsRoot(file, onStage) }) {
            return@withContext succeeded(attempts, "root", file)
        } else {
            rootSkipped = ""
        }

        // `pm install` replaces this very package, and Android kills the process as part of doing
        // so: the shell call can come back with nothing even though the APK did land. Asking the
        // package manager whether this app was updated after [startedAt] separates "it really
        // failed" from "it succeeded and the shell was cut short" — without it the system
        // installer opens over an update that is already in place, which reads as「又弹安装」.
        if (wasReplacedSince(context, startedAt)) {
            UpdateLog.installI("pm 返回异常但包已替换，判定成功：${report(attempts, rootSkipped)}")
            return@withContext Outcome(true, "pm 被切断，包已替换")
        }

        Outcome(
            false,
            report(attempts, rootSkipped),
            notReady = UpdatePolicy.waitForRuntime(runtimeAbsent, pmReached),
        )
    }

    /**
     * Whether this app's package was replaced at or after [since], epoch milliseconds.
     *
     * The two-second margin exists because `lastUpdateTime` comes from the package manager's own
     * clock and can be truncated to the second; reading a success as a failure is what reopens the
     * system installer over an update that already landed.
     */
    @Suppress("DEPRECATION") // getPackageInfo(String, Int) is the only overload below API 33.
    private fun wasReplacedSince(context: Context, since: Long): Boolean = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime >= since - 2_000L
    }.getOrDefault(false)

    private fun succeeded(attempts: Map<String, String>, channel: String, file: File): Outcome {
        UpdateLog.installI("安装成功 channel=$channel 先前失败=${attempts.keys.joinToString().ifBlank { "无" }}"
        )
        // The package is installed, so the copy on disk has no further use. A failure here only
        // leaves a 30 MB file behind; it must never turn a successful install into a failed one.
        if (!file.delete()) {
            UpdateLog.w("装上了但删不掉本地安装包：${file.absolutePath}")
        }
        return Outcome(true)
    }

    private fun report(attempts: Map<String, String>, rootSkipped: String = ""): String {
        val lines = attempts.entries.map { (channel, why) -> "$channel：${summarized(why)}" }
        return (lines + listOfNotNull(rootSkipped.ifBlank { null })).joinToString("\n")
            .ifBlank { "没有可用的安装通道" }
    }

    /**
     * Installs as root, retrying through `/data/local/tmp`.
     *
     * Root reads this app's own `cacheDir` directly, so the first attempt usually works. The retry
     * exists because `pm` itself still runs inside system_server and answers `avc: denied … fuse`
     * for a path it cannot open, whatever the caller's identity is.
     */
    private fun installAsRoot(
        file: File,
        onStage: (UpdateInstallStage, Int) -> Unit,
    ): String? {
        onStage(UpdateInstallStage.ROOT, UpdateInstallStage.PROGRESS_UNKNOWN)
        val direct = installFromRoot(file.absolutePath)
        if (direct == null) return null
        val copied = RootShell.runCommand("cp ${quote(file.absolutePath)} '$TMP_APK'", ROOT_TIMEOUT_SECONDS)
        if (copied.code != 0) {
            val why = copied.output.trim().take(200).ifBlank { "cp 退出码 ${copied.code}" }
            return "$direct\nroot 也读不到这个包：$why"
        }
        return try {
            installFromRoot(TMP_APK)
        } finally {
            RootShell.runCommand("rm -f '$TMP_APK'")
        }
    }

    /** One `pm install -r -d` as root; null on success, otherwise what `pm` printed. */
    private fun installFromRoot(where: String): String? {
        pmReached = true
        val result = RootShell.runCommand("pm install -r -d ${quote(where)}", ROOT_TIMEOUT_SECONDS)
        if (result.code == 0 && !result.output.contains("Failure", ignoreCase = true)) return null
        return result.output.ifBlank { "pm install 退出码 ${result.code}" }
    }

    /**
     * Whether asking for root is worth it on this phone: a `su` file somewhere, or a root manager
     * app.
     *
     * Checked as files and packages rather than by running `su`: a probe here would put the root
     * manager's prompt on screen merely because an update was attempted. Magisk, KernelSU and
     * APatch mount `su` only while their daemon runs and inside their own mount namespace, which a
     * plain file check cannot see — the package check is what covers them.
     */
    fun rootLikely(context: Context): Boolean = rootMayBeAvailable(context)

    private fun rootMayBeAvailable(context: Context): Boolean =
        RootManager.cachedRoot() || SU_PATHS.any { File(it).exists() } ||
            ROOT_MANAGER_PACKAGES.any { name ->
                runCatching { context.packageManager.getLaunchIntentForPackage(name) != null }
                    .getOrDefault(false)
            }

    /**
     * Whether a channel failed for a reason root could change: the package could not be read, or
     * the runtime was not there. An `INSTALL_FAILED_*` answer is about the package, not about who
     * asked, so it is not worth a root prompt.
     */
    private fun looksLikeAccessProblem(error: String): Boolean {
        val text = error.lowercase()
        if ("install_failed" in text) return false
        return listOf(
            "shizuku", "permission", "denied", "eacces", "consider using a file",
            "unable to open", "failed to open", "no such file", "not found",
            "没有输出", "没运行", "没授权", "没有响应", "服务异常", "通道异常",
            "这台手机没装 shizuku", "没找到 shizuku", "这台手机没有 su",
            "没被 shizuku 授权", "shizuku 没在运行", "没答上来", "没有可用的 shizuku",
            "binder haven't been received", "adduserservice", "requires permission",
        ).any { it in text }
    }

    /**
     * 「Shizuku 说本应用没被授权」的那句异常。
     *
     * 服务端 `enforceCallingPermission("addUserService")` 在 `clientRecord.allowed == false` 时抛
     * `SecurityException("Permission Denial: addUserService from pid=… requires permission")`。
     * 它与「用户没开 Shizuku」「管理器版本太老」是不同的两件事，处理方式也不同：这一种只需要在
     * 管理器里把本应用的授权重新确认一次。
     */
    private fun isPermissionDenial(e: Throwable?): Boolean {
        if (e == null) return false
        val text = (e.message ?: e.toString()).lowercase()
        return "requires permission" in text || "permission denial" in text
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
        onStage: (UpdateInstallStage, Int) -> Unit,
        beforeInstall: () -> Unit,
    ): String? {
        onStage(UpdateInstallStage.STAGING, UpdateInstallStage.PROGRESS_UNKNOWN)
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
        beforeInstall()
        val failure = installFrom(context, TMP_APK, onStage)
        run(context, "rm -f '$TMP_APK'")
        return failure
    }

    /**
     * Pushes [file] to `/data/local/tmp` in base64 chunks and installs it there.
     *
     * Chunks are read and encoded one at a time: the universal package is 75 MB, and a single
     * `readBytes()` + `encodeToString()` pair would hold both copies on the heap at once.
     */
    private suspend fun pushToTmpAndInstall(
        context: Context,
        file: File,
        onStage: (UpdateInstallStage, Int) -> Unit,
    ): String? {
        run(context, "rm -f '$TMP_BASE.b64' '$TMP_BASE.apk'")
        val buffer = ByteArray(CHUNK_BYTES)
        var sent = 0L
        // Cached and floored: a length that cannot be read must not turn the progress line
        // into a division by zero, which `attempt` would report as a channel error.
        val total = file.length().coerceAtLeast(1L)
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
                sent += filled
                onStage(
                    UpdateInstallStage.PUSHING,
                    ((sent * 100L) / total).toInt().coerceIn(0, 100)
                )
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
        val failure = installFrom(context, "$TMP_BASE.apk", onStage)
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
    private suspend fun installFrom(
        context: Context,
        where: String,
        onStage: (UpdateInstallStage, Int) -> Unit,
    ): String? {
        onStage(UpdateInstallStage.INSTALLING, UpdateInstallStage.PROGRESS_UNKNOWN)
        pmReached = true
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
    private fun stageInDownloads(
        context: Context,
        file: File,
        onStage: (UpdateInstallStage, Int) -> Unit,
    ): Pair<String, Uri>? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            null
        } else {
            runCatching {
                val resolver = context.contentResolver
                val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val folder = "${Environment.DIRECTORY_DOWNLOADS}/v3ray/"
                sweepStagedApks(context, collection, folder, keep = file.name)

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

                // Copied in chunks so this step can say how far along it is: writing a 75 MB
                // package into shared storage is the longest thing that happens before `pm`
                // runs, and a line frozen on "preparing" through all of it reads as a hang.
                val total = file.length().coerceAtLeast(1L)
                var written = 0L
                resolver.openOutputStream(uri, "wt")?.use { output ->
                    file.inputStream().use { input ->
                        val buffer = ByteArray(512 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            written += read
                            onStage(
                                UpdateInstallStage.STAGING,
                                ((written * 100L) / total).toInt().coerceIn(0, 100)
                            )
                        }
                    }
                } ?: return null

                val where = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    ?: return null
                where to uri
            }.getOrNull()
        }

    /** Removes orphaned package-owned staging rows left behind if the prior self-update killed its process. */
    private fun sweepStagedApks(context: Context, collection: Uri, folder: String, keep: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            context.contentResolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND " +
                    "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND " +
                    "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?",
                arrayOf(folder, "%.apk", context.packageName),
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) != keep) {
                        val uri = ContentUris.withAppendedId(collection, cursor.getLong(0))
                        context.contentResolver.delete(uri, null, null)
                    }
                }
            }
        }.onFailure { UpdateLog.w("清理旧的 Download/v3ray 更新暂存包失败", it) }
    }

    /** What running one script did: its exit code and everything it printed. */
    private data class CommandResult(val exitCode: Int, val output: String)

    /**
     * Runs [script] as Shizuku's identity.
     *
     * The timeout is ours, not the binder's: `transact` is a blocking call with no timeout of its
     * own, so a user service that died while its binder lives would hold the update screen at
     * "installing" forever. A timed-out call leaves the binder alone; [ensureBinder] drops it only
     * when the binder itself reports dead.
     */
    private suspend fun run(
        context: Context,
        script: String,
        timeoutMs: Long = SHELL_TIMEOUT_MS,
    ): CommandResult {
        val raw = withTimeoutOrNull(timeoutMs) {
            exec(context, arrayOf(SHELL, "-c", script), timeoutMs)
        }
        if (raw == null) {
            // A failed bind and a slow call both land here. They are reported separately:
            // calling a bind failure "180 秒超时" sent a real-device investigation in exactly
            // the wrong direction.
            val why = if (bindGaveUp) {
                "Shizuku 用户服务没连上（绑定失败）"
            } else {
                "Shizuku ${timeoutMs / 1000} 秒内没有回复"
            }
            UpdateLog.w(why)
            return CommandResult(124, why)
        }
        val firstLine = raw.lineSequence().firstOrNull().orEmpty()
        val exitCode = firstLine.removePrefix("exit:").trim().toIntOrNull() ?: 1
        return CommandResult(exitCode, raw.substringAfter('\n', "").trim())
    }

    /** One call on the Shizuku user service binder; null when it never answered. */
    private suspend fun exec(
        context: Context,
        command: Array<String>,
        timeoutMs: Long,
    ): String? {
        val remote = ensureBinder(context) ?: return null
        return runCatching {
            val call = commandScope.async {
                IUserService.Stub.asInterface(remote).exec(command)
            }
            withTimeoutOrNull(timeoutMs) { call.await() }
                ?: run {
                    UpdateLog.w("Shizuku 用户服务 ${timeoutMs / 1000} 秒内没有回复")
                    if (!remote.isBinderAlive) binder = null
                    null
                }
        }.getOrElse {
            UpdateLog.e("Shizuku user service call failed", it)
            // The service died under us: drop the binder so the next call rebinds instead of
            // talking to a corpse.
            if (!remote.isBinderAlive) binder = null
            null
        }
    }

    /**
     * The user service binder, bound once and reused.
     *
     * Binding a fresh service per call is what made every channel report "no reply" at once:
     * Shizuku keys a user service by app + tag, so N connections on one service leave all but the
     * first one waiting. One binder, one connection, plus a retry loop for the rounds where Shizuku
     * itself is still coming up — measured on real devices, the first bind after the manager starts
     * often fails and the second one, a second later, succeeds.
     */
    private suspend fun ensureBinder(context: Context): IBinder? {
        binder?.let { if (it.isBinderAlive) return it else binder = null }
        if (bindGaveUp) return null
        return bindLock.withLock {
            binder?.let { if (it.isBinderAlive) return@withLock it else binder = null }
            if (!isAvailable()) return@withLock null

            val args = argsFor(context)
            for (round in 0 until BIND_ROUNDS) {
                if (round > 0) {
                    // Drop the previous attempt before retrying, connected or not: Shizuku keys a
                    // user service by app + tag and answers a second bind for the same key with the
                    // record it already has — the one that just failed to deliver a binder. Leaving
                    // it in place makes every round time out on the same dead entry, which is what
                    // 「每轮都 10 秒超时、从不成功」 looks like. Passing `remove = true` asks
                    // Shizuku to throw the instance away so the next bind really starts it again.
                    //
                    // A first-round failure never bound anything, so this throws
                    // `IllegalArgumentException: conn or args is null`; that is expected here and
                    // only ever explains itself on the log.
                    runCatching { Shizuku.unbindUserService(args, connection, true) }
                        .onFailure { UpdateLog.w("Could not drop the user service: $it") }
                    delay(BIND_RETRY_DELAY_MS)
                    if (!runtimeAlive()) return@withLock null
                }
                val pending = CompletableDeferred<IBinder?>()
                pendingRef.set(pending)
                try {
                    val started = runCatching { Shizuku.bindUserService(args, connection) }
                    if (started.isFailure) {
                        val why = started.exceptionOrNull()
                        UpdateLog.installW("Shizuku 用户服务绑定未完成：$why")
                        // 「requires permission」不是"服务起不来"，是 Shizuku 认为本应用没被授权：
                        // 服务端 `enforceCallingPermission("addUserService")` 查到
                        // `clientRecord.allowed=false` 就抛这句。安装时至多询问一次；未授权后由更新页提示，
                        // 不在绑定重试里重复弹出 Shizuku 权限框。
                        if (isPermissionDenial(why) && runtimeAlive()) {
                            noteServerDenied()
                            if (InstallPermissionPolicy.shouldRequestDuringInstall(
                                    shizukuDenied = true,
                                    alreadyRequested = permissionRequestedThisAttempt,
                                )
                            ) {
                                permissionRequestedThisAttempt = true
                                withContext(Dispatchers.Main) { requestPermission() }
                                delay(PERMISSION_PROMPT_WAIT_MS)
                                if (!runtimeAlive()) return@withLock null
                            }
                            UpdateLog.installW("Shizuku 授权仍未完成；本次安装改走系统安装器")
                            return@withLock null
                        }
                    } else {
                        val bound = withTimeoutOrNull(BIND_TIMEOUT_MS) { pending.await() }
                        if (bound != null) {
                            binder = bound
                            return@withLock bound
                        }
                        UpdateLog.installW("Shizuku 用户服务连接超时（第 ${round + 1}/$BIND_ROUNDS 轮，${BIND_TIMEOUT_MS}ms）"
                        )
                    }
                } finally {
                    pendingRef.set(null)
                }
            }
            // Every round failed: remember it for the rest of this attempt so the next channel does
            // not spend the same wait again before falling through to root / the system installer.
            //
            // 「授权过了还是连不上」最先要看的一行：服务端版本、本端 tag/version、uid/ping。
            // 服务端的 user-service 进程没起来（被系统回收、无线调试断了）或用户服务类被
            // R8 改掉/删掉时，权限和历史都是好的，绑定照样超时。
            UpdateLog.installW(
                "Shizuku 用户服务没连上：${runtimeState()} " +
                    "tag=$USER_SERVICE_TAG version=$USER_SERVICE_VERSION"
            )
            bindGaveUp = true
            null
        }
    }

    /** Shizuku 现在长什么样，一句话；只在绑定失败时读，`getUid()` 在未授权时会抛。 */
    private fun runtimeState(): String = runCatching {
        "ping=${Shizuku.pingBinder()} uid=${Shizuku.getUid()} " +
            "clientVersion=${Shizuku.getVersion()} preV11=${Shizuku.isPreV11()}"
    }.getOrElse { "读不到 Shizuku 状态：${it.message ?: it}" }

    private fun argsFor(context: Context): Shizuku.UserServiceArgs =
        userServiceArgs ?: Shizuku.UserServiceArgs(ComponentName(context, UserService::class.java))
            .processNameSuffix("installer")
            .tag(USER_SERVICE_TAG)
            .version(USER_SERVICE_VERSION)
            .daemon(false)
            .also { userServiceArgs = it }

    /** Single-quotes [value] for `sh -c`, the quoting `pm install` needs for a path with spaces. */
    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
