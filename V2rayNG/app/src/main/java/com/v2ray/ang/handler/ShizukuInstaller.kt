package com.v2ray.ang.handler

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.v2ray.ang.AppConfig
import com.v2ray.ang.IUserService
import com.v2ray.ang.service.UserService
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.coroutines.resume

/**
 * Silent APK installation through Shizuku.
 *
 * Shizuku runs a user service with the identity it was started with (shell, or root when Shizuku
 * runs as root), so `pm install` succeeds there without the system installer UI. The package is
 * staged on the app's external files directory because that identity can read it, unlike the
 * private cache.
 *
 * Everything here is best-effort: when Shizuku is missing, stopped or unauthorized, callers fall
 * back to the normal system installer.
 */
object ShizukuInstaller {

    /** Permission request code used by the update screen. */
    const val PERMISSION_REQUEST_CODE = 4210

    private const val USER_SERVICE_TAG = "v3ray_installer"
    private const val USER_SERVICE_VERSION = 1
    private const val STAGED_FILE_NAME = "v3ray_update.apk"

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
     * Install [file] silently.
     *
     * @return true only when `pm install` reported success.
     */
    suspend fun install(context: Context, file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext false
        if (!hasPermission()) return@withContext false

        val staged = stagePackage(context, file) ?: return@withContext false
        val result = runCommand(
            context,
            arrayOf("pm", "install", "-r", "-t", staged.absolutePath)
        )
        val success = result?.contains("Success", ignoreCase = true) == true
        if (success) {
            runCatching { staged.delete() }
        } else {
            LogUtil.w(AppConfig.TAG, "Shizuku install output: ${result?.take(240)}")
        }
        success
    }

    /** Copy the APK somewhere the Shizuku identity can read. */
    private fun stagePackage(context: Context, file: File): File? = runCatching {
        val dir = File(context.getExternalFilesDir(null), "update").apply { mkdirs() }
        val target = File(dir, STAGED_FILE_NAME)
        file.copyTo(target, overwrite = true)
        target
    }.getOrElse {
        LogUtil.e(AppConfig.TAG, "Failed to stage the update package", it)
        null
    }

    private suspend fun runCommand(context: Context, command: Array<String>): String? =
        suspendCancellableCoroutine { continuation ->
            val args = Shizuku.UserServiceArgs(
                ComponentName(context, UserService::class.java)
            )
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
}
