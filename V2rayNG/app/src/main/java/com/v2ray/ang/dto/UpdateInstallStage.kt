package com.v2ray.ang.dto

/**
 * What the installer is doing right now, for the update dialog.
 *
 * Mirrors the steps the privileged install actually goes through, so the progress line can name the
 * one in flight instead of freezing on "downloading": a Shizuku install spends most of its time
 * staging bytes into `/data/local/tmp`, and that step is the only one that can report a percentage.
 */
enum class UpdateInstallStage {
    /** Checking the package, reading its size, deciding which channels apply. */
    PREPARING,

    /** Writing the package somewhere the installer context can read it. */
    STAGING,

    /** Pushing the bytes into `/data/local/tmp` in base64 chunks; the only counted stage. */
    PUSHING,

    /** `pm install` is running. */
    INSTALLING,

    /** `pm install` is running through `su`. */
    ROOT,

    /** Every privileged route was refused; the system installer was opened instead. */
    SYSTEM,
    ;

    companion object {
        /** Percentage value meaning "this stage cannot say how far along it is". */
        const val PROGRESS_UNKNOWN = -1
    }
}
