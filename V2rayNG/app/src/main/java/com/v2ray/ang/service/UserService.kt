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
 * without the system installer UI. Only command execution is exposed; the APK is staged under
 * `/data/local/tmp`, the one home `pm` (which runs inside system_server since Android 10) can read.
 *
 * Every command is a whole `/system/bin/sh -c` script: capping a copy, verifying its byte count and
 * running the install in one go is what the update path needs, and a bare argv array cannot say
 * that. The caller passes `arrayOf("/system/bin/sh", "-c", script)`; single commands still work.
 */
class UserService : Service() {

    private val binder = object : IUserService.Stub() {
        override fun destroy() {
            System.exit(0)
        }

        override fun exec(cmd: Array<out String>): String {
            if (cmd.isEmpty()) return "exit:1\n"
            return runCommand(cmd)
        }
    }

    /**
     * Runs [cmd] and answers `exit:<code>` plus everything it printed, stderr merged into stdout.
     *
     * `PATH` is set explicitly: Shizuku starts a user service outside any app's environment, so
     * without it a script cannot find `pm`, `cp` or `stat`. The output is drained before waiting —
     * a chatty script would otherwise fill the pipe and block on its own writer.
     */
    private fun runCommand(cmd: Array<out String>): String = try {
        val builder = ProcessBuilder(*cmd).redirectErrorStream(true)
        builder.environment()["PATH"] = SHELL_PATH
        val process = builder.start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        "exit:${process.waitFor()}\n$output"
    } catch (e: Exception) {
        LogUtil.e(AppConfig.TAG, "User service command failed", e)
        "exit:127\n$e"
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private companion object {
        const val SHELL_PATH = "/system/bin:/system/xbin:/vendor/bin"
    }
}
