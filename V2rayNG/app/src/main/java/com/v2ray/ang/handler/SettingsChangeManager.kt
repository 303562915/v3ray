package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages global flags for actions triggered by setting changes.
 * Uses AtomicBoolean for thread-safe consume operations.
 *
 * The in-process flags below cannot cross a process boundary. Subscription updates that run from
 * WorkManager and [com.v2ray.ang.service.SubscriptionUpdateService] live in `:tasks`, so anything a
 * node-list owner has to notice is additionally written to MMKV (multi-process mode) and read back
 * by the UI: a timestamp for "the stored nodes changed", and the id of a profile that was just
 * saved and has never been downloaded.
 */
object SettingsChangeManager {

    /** MMKV key: [System.currentTimeMillis] of the last write that changed the stored node set. */
    private const val KEY_NODES_CHANGED_AT = "pref_nodes_changed_at_v1"

    /** MMKV key: the subscription id a save registered for an immediate download. */
    private const val KEY_PENDING_SUB_UPDATE = "pref_pending_sub_update_v1"

    private val restartService = AtomicBoolean(false)
    private val setupGroupTab = AtomicBoolean(false)

    // Keys that affect only UI behavior and do not require core service restart.
    private val uiOnlyKeys = setOf(
        AppConfig.PREF_CONFIRM_REMOVE,
        AppConfig.PREF_DOUBLE_COLUMN_DISPLAY,
        AppConfig.PREF_GROUP_ALL_DISPLAY,
        AppConfig.PREF_LANGUAGE,
        AppConfig.PREF_UI_MODE_NIGHT,
        AppConfig.PREF_DYNAMIC_COLOR,
        AppConfig.PREF_IS_BOOTED,
        // 只决定新建策略组时预填哪种负载策略，不改变已生成的运行时配置。
        AppConfig.PREF_POLICY_GROUP_DEFAULT_TYPE,
    )

    /**
     * Called when a setting value changes.
     * Triggers service restart if the key is not UI-only, and always refreshes UI tabs.
     */
    fun notifySettingChanged(key: String) {
        if (key !in uiOnlyKeys) {
            makeRestartService()
        }
        makeSetupGroupTab()
    }

    fun makeRestartService() {
        restartService.set(true)
    }

    /**
     * Atomically consumes the restart flag.
     * @return true if a restart was requested, false otherwise.
     */
    fun consumeRestartService(): Boolean =
        restartService.compareAndSet(true, false)

    fun makeSetupGroupTab() {
        setupGroupTab.set(true)
    }

    /**
     * Atomically consumes the setup-group-tab flag.
     * @return true if UI refresh was requested, false otherwise.
     */
    fun consumeSetupGroupTab(): Boolean =
        setupGroupTab.compareAndSet(true, false)

    /**
     * Records that the stored node set changed, so a UI process that was not the writer can notice.
     *
     * Written to MMKV rather than a static field because a subscription update may run in another
     * process; the reader compares the value against the one it saw last.
     */
    fun markNodesChanged() {
        MmkvManager.encodeSettings(KEY_NODES_CHANGED_AT, System.currentTimeMillis())
    }

    /** The last [markNodesChanged] timestamp, or 0 when nothing has been marked yet. */
    fun nodesChangedAt(): Long = MmkvManager.decodeSettingsLong(KEY_NODES_CHANGED_AT, 0L)

    /**
     * Registers a subscription that was just saved and has never been downloaded.
     *
     * Importing a profile only stores its name and URL; the nodes arrive on the next update. The
     * main screen consumes this when it comes back to the front, so a fresh import shows its nodes
     * instead of an empty list until the user finds the update command.
     *
     * The value is a comma-joined id list rather than a single slot: importing two profiles in a row
     * (or saving one while another is still queued) must not drop the first download.
     */
    fun markSubscriptionAwaitingUpdate(subId: String) {
        if (subId.isBlank() || subId.contains(PENDING_SEPARATOR)) return
        val pending = pendingSubscriptionUpdates()
        if (subId in pending) return
        MmkvManager.encodeSettings(
            KEY_PENDING_SUB_UPDATE,
            (pending + subId).joinToString(PENDING_SEPARATOR)
        )
    }

    /** Ids waiting for their first download, in registration order. */
    fun pendingSubscriptionUpdates(): List<String> =
        MmkvManager.decodeSettingsString(KEY_PENDING_SUB_UPDATE)
            .orEmpty()
            .split(PENDING_SEPARATOR)
            .filter { it.isNotBlank() }

    /**
     * Takes every pending id and clears the queue.
     * @return the ids to update now; empty when nothing is pending.
     */
    fun consumePendingSubscriptionUpdates(): List<String> {
        val pending = pendingSubscriptionUpdates()
        if (pending.isNotEmpty()) MmkvManager.encodeSettings(KEY_PENDING_SUB_UPDATE, "")
        return pending
    }

    /** Subscription ids are UUIDs, so a comma cannot appear inside one. */
    private const val PENDING_SEPARATOR = ","
}
