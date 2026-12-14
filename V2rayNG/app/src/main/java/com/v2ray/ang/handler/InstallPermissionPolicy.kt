package com.v2ray.ang.handler

/** Decisions for avoiding duplicate privilege prompts during one automatic install attempt. */
internal object InstallPermissionPolicy {
    /** Clear Shizuku service denial prompts once; subsequent denial is an installer fallback. */
    fun shouldRequestDuringInstall(shizukuDenied: Boolean, alreadyRequested: Boolean): Boolean =
        shizukuDenied && !alreadyRequested
}
