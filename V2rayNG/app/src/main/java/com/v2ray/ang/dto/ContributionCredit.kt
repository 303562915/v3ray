package com.v2ray.ang.dto

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil

/**
 * 贡献榜上的一位：名字、一句"贡献了什么"、以及可选的主页链接。
 *
 * 这一栏是致谢，不是记账：榜由作者维护在 `assets/contributors.json` 里，客户端只读。
 * 想上榜的人扫「赞赏码」赞助后告诉作者，由作者补进来——客户端没有提交入口。
 */
data class ContributionCredit(
    val name: String,
    val note: String? = null,
    val url: String? = null
)

object ContributionCreditsParser {

    private val gson = Gson()

    fun parse(json: String): List<ContributionCredit> {
        if (json.isBlank()) return emptyList()

        return try {
            val type = object : TypeToken<List<ContributionCredit>>() {}.type
            gson.fromJson<List<ContributionCredit>>(json, type).orEmpty()
                .filter { it.name.isNotBlank() }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to parse contributors.json", e)
            emptyList()
        }
    }
}
