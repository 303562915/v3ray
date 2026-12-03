package com.v2ray.ang.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.v2ray.ang.IUserService
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.AppConfig

/**
 * User service bound through Shizuku.
 *
 * The process runs with the identity Shizuku was started with, so `pm install` works there
 * without the system installer UI. Only command execution is exposed; the APK itself is staged on
 * the external files directory, which that identity can read.
 */
class UserService : Service() {

    private val binder = object : IUserService.Stub() {
        override fun destroy() {
            System.exit(0)
        }

        override fun exec(cmd: Array<out String>): String {
            if (cmd.isEmpty()) return "exit:1"
            return try {
                val process = Runtime.getRuntime().exec(cmd)
                val stdout = process.inputStream.bufferedReader().use { it.readText() }
                val stderr = process.errorStream.bufferedReader().use { it.readText() }
                val code = process.waitFor()
                "exit:$code\n${stdout.trim()}\n${stderr.trim()}"
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "User service command failed", e)
                "exit:1\n${e.message.orEmpty()}"
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder
}
