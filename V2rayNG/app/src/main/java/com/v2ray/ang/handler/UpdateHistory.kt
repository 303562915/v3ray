package com.v2ray.ang.handler

import com.v2ray.ang.dto.UpdateManifest

/**
 * 关于页那张「最近更新」要画的东西：`update.json` 里 CI 写进去的 `history`。
 *
 * 为什么读清单而不是 GitHub API：清单是 CI 每次构建前按最近几个正式版重新生成的静态文件，没有 API
 * 配额；而关于页是「想看看最近改了什么」的地方，不该因为出口 IP 的匿名额度被别人用光就空一片。
 *
 * 每个版本只留几条：这是「这次更新了什么」的答案，不是变更总账。
 */
data class UpdateHistoryEntry(
    val version: String,
    /** 开发版构建号；正式版为 0。 */
    val buildNumber: Int = 0,
    /** ISO 时间，原样保留；页面上只截 `MM-dd`。 */
    val publishedAt: String = "",
    /** 已经挑好的要点，最多 [UpdatePolicy.HISTORY_NOTES_PER_VERSION] 条。 */
    val notes: List<String> = emptyList(),
) {
    /** 卡片上那一行小标题：`2.4.10`，开发版是 `2.4.10 (dev 123)`。 */
    fun heading(): String = if (buildNumber > 0) "$version (dev $buildNumber)" else version
}

/** 这份清单里的历史条目，已经按「只留有要点的版本、最多 N 个」整理过。 */
fun UpdateManifest.historyEntries(
    versions: Int = UpdatePolicy.HISTORY_VERSIONS,
): List<UpdateHistoryEntry> =
    history.mapNotNull { item ->
        val version = item.versionName.trim()
        if (version.isEmpty()) return@mapNotNull null
        UpdateHistoryEntry(
            version = version,
            buildNumber = item.buildNumber,
            publishedAt = item.publishedAt,
            notes = UpdatePolicy.pickNotes(item.notes),
        )
    }
        .filter { it.notes.isNotEmpty() }
        .take(versions)
