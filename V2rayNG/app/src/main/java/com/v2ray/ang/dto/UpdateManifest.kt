package com.v2ray.ang.dto

import com.google.gson.annotations.SerializedName

/**
 * Rolling update manifest, published by `.github/workflows/build.yml`.
 *
 * One manifest per channel: a push to `master` rewrites the dev manifest and re-uploads the APKs,
 * so neither the version number nor the file name has to be guessed by the client.
 *
 * @param channel `dev` or `stable`; anything other than `stable` is treated as a pre-release.
 * @param version version name without the `v` prefix, e.g. `2.4.10`.
 * @param versionCode Android versionCode of that build.
 * @param tag git tag (or `dev`) the build came from, used for release page links.
 * @param files ABI to file name, e.g. `arm64-v8a` to `v3ray_2.4.10_arm64-v8a.apk`.
 * @param versionCodes ABI to the versionCode actually written into that APK.
 *
 *   The Gradle ABI-split config rewrites `versionCode` per split, so the injected
 *   `APP_VERSION_CODE` is not what the installed package reports. This map carries the real value
 *   read back from each APK, which is the only number that can be compared with
 *   `BuildConfig.VERSION_CODE` on the device.
 * @param sources ordered download roots; the image bed is listed first.
 * @param sha256 file name to SHA-256 hex, for integrity checks and CI verification.
 */
data class UpdateManifest(
    @SerializedName("channel")
    val channel: String = "dev",
    @SerializedName("version")
    val version: String = "",
    @SerializedName("versionCode")
    val versionCode: Int = 0,
    @SerializedName("tag")
    val tag: String = "",
    @SerializedName("notes")
    val notes: String? = null,
    @SerializedName("files")
    val files: Map<String, String> = emptyMap(),
    @SerializedName("versionCodes")
    val versionCodes: Map<String, Int> = emptyMap(),
    @SerializedName("sources")
    val sources: List<UpdateSource> = emptyList(),
    @SerializedName("sha256")
    val sha256: Map<String, String> = emptyMap(),
    /**
     * 最近几个版本的更新要点，CI 每次构建前重新生成。
     *
     * 关于页的「最近更新」画的就是它；没有这一栏时那张卡片不出现，而不是先画一个「正在加载」。
     */
    @SerializedName("history")
    val history: List<HistoryEntry> = emptyList(),
) {
    /**
     * One download root: the client appends `/<file name>` to [base].
     *
     * @param channel `imagebed` or `github`; unknown values are treated as GitHub.
     */
    data class UpdateSource(
        @SerializedName("channel")
        val channel: String = "github",
        @SerializedName("base")
        val base: String = "",
    )

    /**
     * One published version in [history]: its label, when it shipped and a few bullet points.
     *
     * The field names match what CI writes (`version_name` / `build_number` / `published_at` /
     * `notes`), the same shape the reference project's site JSON uses, so both writers can be read
     * by one parser.
     */
    data class HistoryEntry(
        @SerializedName("version_name")
        val versionName: String = "",
        @SerializedName("build_number")
        val buildNumber: Int = 0,
        @SerializedName("published_at")
        val publishedAt: String = "",
        @SerializedName("notes")
        val notes: String? = null,
    )
}
