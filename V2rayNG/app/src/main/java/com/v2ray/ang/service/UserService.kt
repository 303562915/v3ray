package com.v2ray.ang.service

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.IUserService
import com.v2ray.ang.util.LogUtil

/**
 * The privileged half of [com.v2ray.ang.handler.ShizukuInstaller].
 *
 * Shizuku starts this class in a process of its own, with the identity it was started with (shell,
 * or root when Shizuku runs as root), which is what lets `pm install` run without the system
 * installer UI.
 *
 * **It is a [android.os.Binder], not an `android.app.Service`.** Shizuku's user-service protocol
 * wants the instance it creates to *be* the binder it hands back to the app, so a `Service`
 * subclass is never delivered: `onServiceConnected` never fires and every call afterwards looks like
 * a timeout. That is exactly what a device log showed — two bind rounds "did not connect in 5 s",
 * then every channel reporting "no reply", and the update dropped to the system installer. The class
 * therefore extends the AIDL stub, which already is a Binder, and keeps a no-argument constructor
 * for Shizuku to call.
 *
 * Every command is a whole `/system/bin/sh -c` script: capping a copy, verifying its byte count and
 * running the install in one go is what the update path needs, and a bare argv array cannot say
 * that. The caller passes `arrayOf("/system/bin/sh", "-c", script)`; single commands still work.
 */
class UserService(
    @Suppress("UNUSED_PARAMETER") context: Context?,
) : IUserService.Stub() {

    /** Shizuku instantiates the class itself; versions before v13 hand over a Context instead. */
    constructor() : this(null)

    override fun destroy() {
        System.exit(0)
    }

    override fun exec(cmd: Array<out String>): String {
        if (cmd.isEmpty()) return "exit:1\n"
        return runCommand(cmd)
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

    private companion object {
        const val SHELL_PATH = "/system/bin:/system/xbin:/vendor/bin"
    }
}
