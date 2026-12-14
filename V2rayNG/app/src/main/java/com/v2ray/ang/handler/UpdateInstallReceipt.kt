package com.v2ray.ang.handler

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.v2ray.ang.AppConfig
import org.json.JSONObject

/**
 * Persists the in-flight updater attempt before `pm install` can replace and kill this process.
 * The next process consumes the receipt once and compares the installed package version.
 */
internal object UpdateInstallReceipt {
    private const val KEY = "update_install_pending_receipt"

    fun begin(context: Context, version: String, source: String, fileName: String) {
        val versionCode = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }.getOrDefault(-1L)
        val receipt = createReceipt(version, source, fileName, versionCode, System.currentTimeMillis())
        val serializedReceipt = JSONObject()
            .put("version", receipt.version)
            .put("source", receipt.source)
            .put("file", receipt.fileName)
            .put("versionCode", receipt.versionCode)
            .put("startedAt", receipt.startedAt)
            .put("channel", "安装准备中")
        MmkvManager.encodeSettings(KEY, serializedReceipt.toString())
        UpdateLog.installI("安装尝试已持久化 version=$version source=$source file=$fileName")
    }

    internal data class ReceiptData(
        val version: String,
        val source: String,
        val fileName: String,
        val versionCode: Long,
        val startedAt: Long,
        val channel: String = "未知通道",
    )

    internal fun createReceipt(
        version: String,
        source: String,
        fileName: String,
        versionCode: Long,
        startedAt: Long,
        channel: String = "未知通道",
    ): ReceiptData = ReceiptData(
        version = version,
        source = source,
        fileName = fileName,
        versionCode = versionCode,
        startedAt = startedAt,
        channel = channel,
    )

    internal fun confirmsInstall(
        expectedVersion: String,
        actualVersion: String,
        startedVersionCode: Long,
        actualVersionCode: Long,
        updatedAt: Long,
        startedAt: Long,
    ): Boolean = actualVersion == expectedVersion && (
        startedVersionCode < 0L || actualVersionCode > startedVersionCode ||
            updatedAt >= startedAt - 2_000L
        )

    fun updateChannel(channel: String) {
        val raw = MmkvManager.decodeSettingsString(KEY) ?: return
        val receipt = runCatching { JSONObject(raw) }.getOrNull() ?: return
        receipt.put("channel", channel)
        MmkvManager.encodeSettings(KEY, receipt.toString())
        UpdateLog.installI("开始尝试安装通道：$channel")
    }

    fun finishWithoutInstall(channel: String) {
        val raw = MmkvManager.decodeSettingsString(KEY) ?: return
        val receipt = runCatching { JSONObject(raw) }.getOrNull() ?: return
        UpdateLog.installW("已交给$channel，等待系统确认 version=${receipt.optString("version")}")
        MmkvManager.encodeSettings(KEY, "")
    }

    fun finish(context: Context) {
        val raw = MmkvManager.decodeSettingsString(KEY) ?: return
        val receipt = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val expected = receipt.optString("version")
        val source = receipt.optString("source")
        val file = receipt.optString("file")
        val channel = receipt.optString("channel", "未知通道")
        val startedAt = receipt.optLong("startedAt", 0L)
        val startedVersionCode = receipt.optLong("versionCode", -1L)
        val installed = runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val actualVersion = info.versionName.orEmpty()
            val actualVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val updatedAt = info.lastUpdateTime
            confirmsInstall(
                expectedVersion = expected,
                actualVersion = actualVersion,
                startedVersionCode = startedVersionCode,
                actualVersionCode = actualVersionCode,
                updatedAt = updatedAt,
                startedAt = startedAt,
            )
        }.getOrDefault(false)

        if (expected.isBlank()) {
            MmkvManager.encodeSettings(KEY, "")
            return
        }
        // A mismatch leaves the receipt pending: the system installer may still be awaiting the
        // user's confirmation, and this launch is not the final outcome. Consume only once the
        // target version (or a package replacement after the start marker) is observable.
        if (installed) {
            MmkvManager.encodeSettings(KEY, "")
            UpdateGate.clearFailure(expected)
            UpdateGate.clearSkipped()
            MmkvManager.encodeSettings(AppConfig.PREF_UPDATE_AVAILABLE, "")
            UpdateLog.installI("上次安装确认成功：$expected；实际安装通道：$channel；source=$source file=$file；耗时约 ${(System.currentTimeMillis() - startedAt).coerceAtLeast(0L)} ms")
        } else if (!receipt.optBoolean("pendingLogged", false)) {
            receipt.put("pendingLogged", true)
            MmkvManager.encodeSettings(KEY, receipt.toString())
            UpdateLog.installW("上次安装结果待确认：$expected；最后尝试通道：$channel；当前版本仍未确认完成，source=$source file=$file")
        }
    }
}
