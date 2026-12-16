package com.v2ray.ang.handler

import com.google.gson.JsonObject
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Cloud backup sharing over Appwrite: the row is the directory entry (share code, file id,
 * checksum, owner) and the storage file is the backup zip itself.
 *
 * Everything here is anonymous. The project's `shares` table and backup bucket have to grant
 * create/read/delete to any, which is what makes a six-digit code enough for another device to
 * fetch the backup; the owner device id only decides which shares the list screen shows.
 */
object BackupCloudShare {

    /** Appwrite free plan caps a request body, and a backup this large belongs on the LAN anyway. */
    const val MAX_FILE_BYTES = 5L * 1024 * 1024

    /** A share code is exactly this many ASCII digits. */
    const val CODE_LENGTH = 6

    /** A code is six digits, so a handful of collisions is expected; more means the server is off. */
    private const val CODE_ATTEMPTS = 6

    /** The validity offered to the user, in days; the first one is the default. */
    val TTL_DAYS = listOf(1, 3, 7, 30)

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val ZIP_MEDIA_TYPE = "application/zip".toMediaType()

    data class Share(
        val rowId: String,
        val code: String,
        val fileId: String,
        val sha256: String,
        val size: Long,
        val createdAt: String,
        /** Epoch millis after which the code stops working; 0 keeps an old row valid forever. */
        val expiresAt: Long = 0L,
    )

    class TooLargeException : IOException("backup exceeds the cloud share limit")

    /** The code resolved to a row that is past its date; the row is left for its owner to prune. */
    class ExpiredException : IOException("cloud share expired")

    /**
     * The Appwrite side is missing a database, table, bucket or permission.
     *
     * It has its own type because the user has something to do about it (finish the console setup),
     * while a generic failure only tells them to retry.
     */
    class NotConfiguredException : IOException("cloud share backend is not configured")

    private fun isNotConfigured(code: Int): Boolean = code == 401 || code == 403 || code == 404

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Uploads [file] and returns the share the new row describes.
     *
     * The row carries its own expiry so a receiver can reject a stale code without asking the
     * owner's device, and so the owner's list can prune it later.
     * A failed row write rolls the file back, so a stray blob never outlives its directory entry.
     */
    fun upload(file: File, deviceId: String, ttlDays: Int, now: Long = System.currentTimeMillis()): Share {
        if (file.length() <= 0) throw IOException("empty backup")
        if (file.length() > MAX_FILE_BYTES) throw TooLargeException()
        val expiresAt = now + ttlDays.coerceAtLeast(1) * DAY_MILLIS
        val hash = sha256(file)
        var lastError: Exception? = null
        repeat(CODE_ATTEMPTS) {
            val code = randomCode()
            if (find(code) != null) return@repeat
            val fileId = UUID.randomUUID().toString().replace("-", "")
            // Whatever fails between here and the row write has to remove the blob again: an
            // orphaned file has no row pointing at it and no screen that could delete it.
            try {
                if (!uploadFile(fileId, file)) throw IOException("upload rejected")
                val row = createRow(code, fileId, hash, file.length(), deviceId, expiresAt)
                    ?: throw IOException("row rejected")
                return Share(row, code, fileId, hash, file.length(), "", expiresAt)
            } catch (e: Exception) {
                deleteFileQuietly(fileId)
                if (e is NotConfiguredException) throw e
                lastError = e
                return@repeat
            }
        }
        throw lastError ?: IOException("no share code available")
    }

    /** Whether [share] is past its date; a row without an expiry never is. */
    fun isExpired(share: Share, now: Long = System.currentTimeMillis()): Boolean =
        share.expiresAt > 0 && share.expiresAt <= now

    /**
     * The six ASCII digits a code consists of, or null when [input] is not one.
     *
     * Written out by hand instead of `Char.isDigit()`: the latter also accepts full-width and
     * Arabic-Indic digits, which then query a code that cannot exist.
     */
    fun normalizeCode(input: String?): String? {
        val trimmed = input?.trim().orEmpty()
        if (trimmed.length != CODE_LENGTH) return null
        if (!trimmed.all { it in '0'..'9' }) return null
        return trimmed
    }

    /** The share a code points at, or null when the code is unknown. */
    fun find(code: String): Share? {
        val query = JsonUtil.toJson(
            mapOf("method" to "equal", "attribute" to "code", "values" to listOf(code))
        )
        return queryRows(query).firstOrNull()
    }

    /** Shares uploaded by this install, newest first. */
    fun list(deviceId: String): List<Share> {
        val query = JsonUtil.toJson(
            mapOf("method" to "equal", "attribute" to "deviceId", "values" to listOf(deviceId))
        )
        val order = JsonUtil.toJson(mapOf("method" to "orderDesc", "attribute" to "\$createdAt"))
        // The default page is 25 rows; ask for more so an older code stays reachable and deletable.
        val limit = JsonUtil.toJson(mapOf("method" to "limit", "values" to listOf(100)))
        return queryRows(query, order, limit)
    }

    /** Downloads [code] into [target] and verifies it against the checksum stored with the row. */
    fun download(code: String, target: File): Share? {
        val share = find(code) ?: return null
        if (isExpired(share)) throw ExpiredException()
        val request = baseRequest(downloadUrl(share.fileId)).get().build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (isNotConfigured(response.code)) throw NotConfiguredException()
                    LogUtil.w(AppConfig.TAG, "Cloud share download failed, code=${response.code}")
                    return null
                }
                val body = response.body ?: return null
                // The row is anonymous-writable, so its file can be any size: cap the download the
                // same way the upload is capped instead of trusting the sender.
                if (body.contentLength() > MAX_FILE_BYTES) {
                    LogUtil.w(AppConfig.TAG, "Cloud share is larger than the limit")
                    return null
                }
                var total = 0L
                target.outputStream().use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_FILE_BYTES) throw IOException("cloud share exceeds the limit")
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to download cloud share", e)
            target.delete()
            return null
        }
        if (!sha256(target).equals(share.sha256, ignoreCase = true)) {
            LogUtil.w(AppConfig.TAG, "Cloud share checksum mismatch")
            target.delete()
            return null
        }
        return share
    }

    /** Removes the directory entry first: an orphaned file is retryable, a dangling row is not. */
    fun delete(share: Share): Boolean {
        val rowDeleted = try {
            client.newCall(baseRequest(rowUrl(share.rowId)).delete().build()).execute().use { response ->
                if (isNotConfigured(response.code) && response.code != 404) throw NotConfiguredException()
                response.isSuccessful || response.code == 404
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to delete the cloud share row", e)
            false
        }
        val fileDeleted = deleteFile(share.fileId)
        return rowDeleted && fileDeleted
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun randomCode(): String = (100_000 + Random.nextInt(900_000)).toString()

    private fun uploadFile(fileId: String, file: File): Boolean {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("fileId", fileId)
            .addFormDataPart("file", file.name, file.asRequestBody(ZIP_MEDIA_TYPE))
            .build()
        val request = baseRequest(
            "${AppConfig.BACKUP_CLOUD_BASE_URL}/storage/buckets/${AppConfig.BACKUP_CLOUD_BUCKET_ID}/files"
        ).post(body).build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    if (isNotConfigured(response.code)) throw NotConfiguredException()
                    LogUtil.w(AppConfig.TAG, "Cloud share upload failed, code=${response.code}")
                }
                response.isSuccessful
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to upload cloud share file", e)
            false
        }
    }

    private fun createRow(
        code: String,
        fileId: String,
        hash: String,
        size: Long,
        deviceId: String,
        expiresAt: Long
    ): String? {
        val data = JsonObject().apply {
            addProperty("code", code)
            addProperty("fileId", fileId)
            addProperty("sha256", hash)
            addProperty("size", size)
            addProperty("deviceId", deviceId)
            addProperty("expiresAt", expiresAt)
        }
        val payload = JsonObject().apply {
            addProperty("rowId", "unique()")
            add("data", data)
        }
        val request = baseRequest(rowsUrl())
            .post(JsonUtil.toJson(payload).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string()
                if (!response.isSuccessful) {
                    if (isNotConfigured(response.code)) throw NotConfiguredException()
                    LogUtil.w(AppConfig.TAG, "Cloud share row rejected, code=${response.code}")
                    return null
                }
                JsonUtil.parseString(text)?.getAsJsonPrimitive("\$id")?.asString
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to create cloud share row", e)
            null
        }
    }

    private fun queryRows(vararg queries: String): List<Share> {
        val builder = rowsUrl().toHttpUrl().newBuilder()
        queries.forEach { builder.addQueryParameter("queries[]", it) }
        val request = baseRequest(builder.build().toString()).get().build()
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string()
                if (!response.isSuccessful) {
                    if (isNotConfigured(response.code)) throw NotConfiguredException()
                    LogUtil.w(AppConfig.TAG, "Cloud share query failed, code=${response.code}")
                    return emptyList()
                }
                val rows = JsonUtil.parseString(text)?.getAsJsonArray("rows") ?: return emptyList()
                rows.mapNotNull { element ->
                    element.takeIf { it.isJsonObject }?.asJsonObject?.let(::parseShare)
                }
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to query cloud shares", e)
            emptyList()
        }
    }

    /**
     * Reads a row into a share, tolerating nulls.
     *
     * A row written before a column existed comes back with that column set to null; Gson's
     * `getAsJsonPrimitive` throws a ClassCastException on a JSON null, which would make the whole
     * list look empty instead of skipping one field.
     */
    internal fun parseShare(json: JsonObject): Share? {
        val rowId = json.stringOrNull("\$id") ?: return null
        val code = json.stringOrNull("code") ?: return null
        val fileId = json.stringOrNull("fileId") ?: return null
        return Share(
            rowId = rowId,
            code = code,
            fileId = fileId,
            sha256 = json.stringOrNull("sha256").orEmpty(),
            size = json.longOrNull("size") ?: 0L,
            createdAt = json.stringOrNull("\$createdAt").orEmpty(),
            expiresAt = json.longOrNull("expiresAt") ?: 0L,
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    private fun JsonObject.longOrNull(key: String): Long? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong

    private fun deleteFile(fileId: String): Boolean {
        val request = baseRequest(
            "${AppConfig.BACKUP_CLOUD_BASE_URL}/storage/buckets/${AppConfig.BACKUP_CLOUD_BUCKET_ID}/files/$fileId"
        ).delete().build()
        return try {
            client.newCall(request).execute().use { response ->
                if (isNotConfigured(response.code) && response.code != 404) throw NotConfiguredException()
                if (!response.isSuccessful && response.code != 404) {
                    LogUtil.w(AppConfig.TAG, "Cloud share file delete failed, code=${response.code}")
                }
                response.isSuccessful || response.code == 404
            }
        } catch (e: NotConfiguredException) {
            throw e
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "Failed to delete cloud share file", e)
            false
        }
    }

    /** Rollback path: a missing bucket is expected here and must not mask the original failure. */
    private fun deleteFileQuietly(fileId: String) {
        try {
            deleteFile(fileId)
        } catch (e: Exception) {
            LogUtil.w(AppConfig.TAG, "Left a cloud share file behind: ${e.message}")
        }
    }

    private fun rowsUrl(): String =
        "${AppConfig.BACKUP_CLOUD_BASE_URL}/tablesdb/${AppConfig.BACKUP_CLOUD_DATABASE_ID}" +
            "/tables/${AppConfig.BACKUP_CLOUD_TABLE_ID}/rows"

    private fun rowUrl(rowId: String): String = "${rowsUrl()}/$rowId"

    private fun downloadUrl(fileId: String): String =
        "${AppConfig.BACKUP_CLOUD_BASE_URL}/storage/buckets/${AppConfig.BACKUP_CLOUD_BUCKET_ID}" +
            "/files/$fileId/download"

    private fun baseRequest(url: String): Request.Builder =
        Request.Builder().url(url).header("X-Appwrite-Project", AppConfig.BACKUP_CLOUD_PROJECT_ID)
}
