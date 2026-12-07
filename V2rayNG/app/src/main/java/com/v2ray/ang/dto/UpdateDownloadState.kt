package com.v2ray.ang.dto

/**
 * State of the in-app update shown by the update screen.
 *
 * One object covers both halves of an update on purpose: from the user's side "downloading" and
 * "installing" are one wait, and the dialog has to stay up across the handover instead of going
 * blank while `pm install` runs.
 *
 * @param isDownloading true while the release APK is being fetched.
 * @param progressPercent 0..100 download progress, or
 *   [com.v2ray.ang.dto.UpdateProgress.PROGRESS_UNKNOWN] when the server announced no size — the
 *   dialog then draws an indeterminate bar instead of a frozen 0%.
 * @param failed true when the last download attempt ended without a usable package.
 * @param source channel currently being used (or last used) for the transfer.
 * @param stage which install step is running; null when no install is in flight.
 * @param stagePercent 0..100 for counted install stages,
 *   [UpdateInstallStage.PROGRESS_UNKNOWN] when the stage cannot say how far along it is.
 */
data class UpdateDownloadState(
    val isDownloading: Boolean = false,
    val progressPercent: Int = 0,
    val failed: Boolean = false,
    val source: UpdateChannel? = null,
    val stage: UpdateInstallStage? = null,
    val stagePercent: Int = UpdateInstallStage.PROGRESS_UNKNOWN,
) {
    /**
     * True while either half of the update is running.
     *
     * The dialog uses this to keep its buttons disabled and to refuse dismissal: closing it during
     * an install would leave a privileged `pm install` running with nothing on screen saying so.
     */
    val isBusy: Boolean get() = isDownloading || stage != null
}
