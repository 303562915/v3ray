package com.v2ray.ang.handler

import android.content.pm.PackageManager
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

/**
 * Silent APK installation through Shizuku.
 *
 * Shizuku runs a process with shell identity, so `pm install` succeeds without the system
 * installer UI. The package is streamed into `/data/local/tmp` first because the app's private
 * cache is not readable by the shell user.
 *
 * Everything here is best-effort: when Shizuku is missing, stopped or unauthorized, callers fall
 * back to the normal system installer.
 */
object ShizukuInstaller {

    /** Permission request code used by the update screen. */
    const val PERMISSION_REQUEST_CODE = 4210

    private const val STAGING_PATH = "/data/local/tmp/v3ray_update.apk"
    private const val STAGING_PATH_OLD = "/data/local/tmp/v3ray_update_old.apk"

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
     * Install [apkFile] silently.
     *
     * @return true only when `pm install` reported success.
     */
    suspend fun install(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext false
        if (!hasPermission()) return@withContext false

        runCatching {
            stagePackage(file)
            val result = runCommand(
                arrayOf("pm", "install", "-r", "-t", "--staged-ready-timeout", "0", STAGING_PATH)
            )
            val success = result.contains("Success", ignoreCase = true)
            if (success) {
                // The previous package id is gone after an update; drop the old staging copy too.
                runCommand(arrayOf("rm", "-f", STAGING_PATH))
                runCommand(arrayOf("rm", "-f", STAGING_PATH_OLD))
            } else {
                LogUtil.w(AppConfig.TAG, "Shizuku pm install reported: ${result.take(240)}")
            }
            success
        }.getOrElse {
            LogUtil.e(AppConfig.TAG, "Shizuku install failed", it)
            false
        }
    }

    /** Stream the APK to a shell-readable path. */
    private fun stagePackage(file: File) {
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", "cat > $STAGING_PATH"),
            null,
            null
        )
        file.inputStream().use { input ->
            process.outputStream.use { output ->
                input.copyTo(output, DEFAULT_BUFFER_SIZE)
                output.flush()
            }
        }
        val exit = process.waitFor()
        if (exit != 0) {
            val error = process.errorStream.bufferedReader().readText().trim()
            throw IllegalStateException("staging failed (exit=$exit) $error")
        }
    }

    private fun runCommand(command: Array<String>): String {
        val process = Shizuku.newProcess(command, null, null)
        val stdout = process.inputStream.bufferedReader().readText()
        val stderr = process.errorStream.bufferedReader().readText()
        process.waitFor()
        return (stdout + stderr).trim()
    }
}
