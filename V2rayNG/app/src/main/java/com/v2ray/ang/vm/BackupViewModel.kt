package com.v2ray.ang.vm

import android.app.Application
import android.net.Uri
import com.tencent.mmkv.MMKV
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.WebDavConfig
import com.v2ray.ang.handler.BackupCloudShare
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.handler.WebDavManager
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.QRCodeDecoder
import com.v2ray.ang.util.ZipUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

class BackupViewModel(application: Application) : BaseViewModel(application) {

    private val _webDavConfig = MutableStateFlow(MmkvManager.decodeWebDavConfig())
    val webDavConfig: StateFlow<WebDavConfig?> = _webDavConfig.asStateFlow()

    sealed interface BackupViewModelEvent : ViewModelEvent {
        data class ShareFile(val filePath: String) : BackupViewModelEvent
        object RestoreSuccess : BackupViewModelEvent
        data class LanShareReady(val qrCode: android.graphics.Bitmap) : BackupViewModelEvent
    }

    /** The code a finished upload produced, plus its QR form and how long it stays valid. */
    data class CloudShareIssue(
        val code: String,
        val qrCode: android.graphics.Bitmap?,
        /** Epoch millis the code stops working at; the dialog shows it so the user knows. */
        val expiresAt: Long,
    )

    private val _cloudShares = MutableStateFlow<List<BackupCloudShare.Share>>(emptyList())
    val cloudShares: StateFlow<List<BackupCloudShare.Share>> = _cloudShares.asStateFlow()

    // The issued code is UI state, not an event: a rotation or a trip to the camera must not lose a
    // code that already exists on the server, and a rendezvous channel would suspend or drop it.
    private val _cloudShareIssue = MutableStateFlow<CloudShareIssue?>(null)
    val cloudShareIssue: StateFlow<CloudShareIssue?> = _cloudShareIssue.asStateFlow()

    private var cloudUploading = false
    private var cloudListJob: Job? = null

    fun saveWebDavConfig(config: WebDavConfig) {
        MmkvManager.encodeWebDavConfig(config)
        _webDavConfig.value = config
        toastSuccess(R.string.toast_success)
    }

    override fun onCleared() {
        stopLanBackupShare()
        val issue = _cloudShareIssue.value
        _cloudShareIssue.value = null
        issue?.qrCode?.takeIf { !it.isRecycled }?.recycle()
        super.onCleared()
    }

    /** The dialog owns the bitmap once it is on screen; dropping the state is the view model's job. */
    fun dismissCloudShareIssue() {
        _cloudShareIssue.value = null
    }

    fun cleanupProfileStorage() {
        launchLoading {
            try {
                val removed = withContext(Dispatchers.IO) {
                    MmkvManager.removeOrphanedServerProfiles()
                }
                if (removed == null) {
                    toastError(R.string.toast_profile_storage_cleanup_skipped)
                } else {
                    toastSuccess(getString(R.string.toast_profile_storage_cleanup, removed))
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to clean up profile storage", e)
                toastError(R.string.toast_failure)
            }
        }
    }

    fun generateBackupFileName(appName: String): String {
        val dateFormatted = SimpleDateFormat(
            "yyyy-MM-dd-HH-mm-ss",
            Locale.getDefault()
        ).format(System.currentTimeMillis())
        return "${appName}_${dateFormatted}.zip"
    }

    private data class LanShareState(
        val server: ServerSocket,
        val qrCode: android.graphics.Bitmap,
        var client: Socket? = null,
        val file: File,
        /** The job accepting the one transfer this share allows; canceled when the share stops. */
        var transferJob: Job? = null,
    )

    private val lanShareLock = Any()
    private var lanShareState: LanShareState? = null
    private val receiveLock = Any()
    private var receiveJob: Job? = null
    private var receiveInProgress = false
    private var shareJob: Job? = null
    private var shareStarting = false

    fun shareBackup(cacheDir: File, appName: String) {
        launchLoading {
            val ret = withContext(Dispatchers.IO) { backupConfigurationToCache(cacheDir, appName) }
            if (ret.first) {
                _viewModelEvent.send(BackupViewModelEvent.ShareFile(ret.second))
            } else {
                toastError(R.string.toast_failure)
            }
        }
    }

    /**
     * Uploads the configuration backup and shows the code another device can type in.
     *
     * The zip is temporary: it lives only until the upload finishes, whether that succeeds or not.
     */
    fun uploadBackupToCloud(cacheDir: File, appName: String, ttlDays: Int = BackupCloudShare.TTL_DAYS.first()) {
        // One upload at a time: the picker closes right after the choice, so a second tap would
        // otherwise build, send and register a second copy of the same backup.
        if (cloudUploading || _isLoading.value) return
        cloudUploading = true
        launchLoading {
            var zipFile: File? = null
            try {
                val ret = withContext(Dispatchers.IO) { backupConfigurationToCache(cacheDir, appName) }
                if (!ret.first) {
                    toastError(R.string.toast_failure)
                    return@launchLoading
                }
                val zip = File(ret.second)
                zipFile = zip
                val share = withContext(Dispatchers.IO) { BackupCloudShare.upload(zip, deviceId(), ttlDays) }
                val qrCode = withContext(Dispatchers.Default) { QRCodeDecoder.createQRCode(share.code, 600) }
                // The code exists on the server from here on: publish it before touching the list,
                // so a failing list refresh can never hide a share the user already paid for.
                _cloudShareIssue.value = CloudShareIssue(share.code, qrCode, share.expiresAt)
                try {
                    _cloudShares.value = withContext(Dispatchers.IO) { BackupCloudShare.list(deviceId()) }
                } catch (e: Exception) {
                    LogUtil.w(AppConfig.TAG, "Uploaded the cloud share but could not refresh the list")
                }
            } catch (e: BackupCloudShare.TooLargeException) {
                toastError(R.string.backup_cloud_too_large)
            } catch (e: BackupCloudShare.NotConfiguredException) {
                toastError(R.string.backup_cloud_not_ready)
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to upload the backup to the cloud", e)
                toastError(R.string.toast_failure)
            } finally {
                zipFile?.delete()
                cloudUploading = false
            }
        }
    }

    /** Reloads the codes this install uploaded; the list screen calls this when it opens. */
    fun refreshCloudShares() {
        // A refresh that started earlier must not land after a delete and put the row back.
        cloudListJob?.cancel()
        cloudListJob = viewModelScope.launch {
            val list = try {
                withContext(Dispatchers.IO) { BackupCloudShare.list(deviceId()) }
            } catch (e: BackupCloudShare.NotConfiguredException) {
                emptyList()
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to load the cloud share list", e)
                return@launch
            }
            val now = System.currentTimeMillis()
            val live = list.filterNot { BackupCloudShare.isExpired(it, now) }
            _cloudShares.value = live
            // The table is anonymous-writable, so nobody else prunes this device's dead rows: do it
            // here, best effort, and keep the list itself free of expired codes.
            val expired = list.filter { BackupCloudShare.isExpired(it, now) }
            if (expired.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    expired.forEach { share -> runCatching { BackupCloudShare.delete(share) } }
                }
            }
        }
    }

    /** Downloads the backup a code points at, verifies it, and restores it in place. */
    fun importFromCloud(code: String, cacheDir: File) {
        val normalized = BackupCloudShare.normalizeCode(code)
        if (normalized == null) {
            toastError(R.string.backup_cloud_code_invalid)
            return
        }
        // Restoring replaces every MMKV root, so it shares the LAN receiver's exclusion: two
        // restores interleaved would apply half of each backup.
        synchronized(receiveLock) {
            if (receiveInProgress || _isLoading.value || shareJob?.isActive == true) return
            receiveInProgress = true
        }
        launchLoading {
            var target: File? = null
            try {
                val download = File(cacheDir, "cloud_${System.currentTimeMillis()}.zip")
                target = download
                val share = withContext(Dispatchers.IO) { BackupCloudShare.download(normalized, download) }
                if (share == null) {
                    toastError(R.string.backup_cloud_code_invalid)
                    return@launchLoading
                }
                if (performRestore(cacheDir, download)) {
                    toastSuccess(R.string.toast_success)
                    _viewModelEvent.send(BackupViewModelEvent.RestoreSuccess)
                } else {
                    toastError(R.string.toast_failure)
                }
            } catch (e: BackupCloudShare.ExpiredException) {
                toastError(R.string.backup_cloud_code_expired)
            } catch (e: BackupCloudShare.NotConfiguredException) {
                toastError(R.string.backup_cloud_not_ready)
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to import the cloud backup", e)
                toastError(R.string.toast_failure)
            } finally {
                target?.delete()
                synchronized(receiveLock) { receiveInProgress = false }
            }
        }
    }

    fun deleteCloudShare(share: BackupCloudShare.Share) {
        cloudListJob?.cancel()
        launchLoading {
            try {
                val deleted = withContext(Dispatchers.IO) { BackupCloudShare.delete(share) }
                _cloudShares.value = withContext(Dispatchers.IO) { BackupCloudShare.list(deviceId()) }
                if (deleted) toastSuccess(R.string.toast_success) else toastError(R.string.toast_failure)
            } catch (e: BackupCloudShare.NotConfiguredException) {
                toastError(R.string.backup_cloud_not_ready)
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "Failed to delete the cloud share", e)
                toastError(R.string.toast_failure)
            }
        }
    }

    /**
     * Stable per-install id used only to list this device's own uploads.
     *
     * Derived from ANDROID_ID instead of stored settings: the settings MMKV instance travels inside
     * a backup, and a restored backup would otherwise adopt the other phone's id — showing its
     * codes here and letting this phone delete them.
     */
    private fun deviceId(): String {
        val androidId = runCatching {
            android.provider.Settings.Secure.getString(
                app.contentResolver,
                android.provider.Settings.Secure.ANDROID_ID
            )
        }.getOrNull()
        if (!androidId.isNullOrBlank() && androidId != "9774d56d682e549c") {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest((androidId + app.packageName).toByteArray())
            return digest.joinToString("") { "%02x".format(it) }.take(32)
        }
        // Some ROMs hand out no ANDROID_ID; fall back to a stored id and accept that it can travel
        // inside a backup (only the owner-device filter is affected).
        MmkvManager.decodeSettingsString(AppConfig.PREF_BACKUP_CLOUD_DEVICE_ID)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        val created = UUID.randomUUID().toString()
        MmkvManager.encodeSettings(AppConfig.PREF_BACKUP_CLOUD_DEVICE_ID, created)
        return created
    }

    fun startLanBackupShare(cacheDir: File, appName: String) {
        stopLanBackupShare()
        if (_isLoading.value) return
        synchronized(lanShareLock) {
            if (shareStarting) return
            shareStarting = true
            val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                // Read outside the lock: a suspension point may not sit inside a critical section.
                val self = kotlinx.coroutines.currentCoroutineContext()[Job]
                try {
                    startLanBackupShareInternal(cacheDir, appName)
                } finally {
                    synchronized(lanShareLock) {
                        if (shareJob === self) {
                            shareStarting = false
                            shareJob = null
                        }
                    }
                }
            }
            shareJob = job
            job.start()
        }
    }

    private suspend fun startLanBackupShareInternal(cacheDir: File, appName: String) {
        var backupFile: File? = null
        try {
            val file = withContext(Dispatchers.IO) {
                val result = backupConfigurationToCache(cacheDir, appName)
                if (!result.first) throw IOException("Unable to create configuration backup")
                File(result.second)
            }
            backupFile = file
            withContext(Dispatchers.IO) { createLanShare(file) }
            val qrCode = synchronized(lanShareLock) { lanShareState?.qrCode } ?: return
            _viewModelEvent.send(BackupViewModelEvent.LanShareReady(qrCode))
        } catch (e: Exception) {
            stopLanBackupShare()
            LogUtil.e(AppConfig.TAG, "Failed to start LAN backup share", e)
            toastError(R.string.toast_failure)
            if (backupFile != null && synchronized(lanShareLock) { lanShareState?.file != backupFile }) backupFile?.delete()
        }
    }

    fun receiveLanBackupShare(qrText: String, cacheDir: File) {
        if (qrText.length > 2048) {
            toastError(R.string.toast_failure)
            return
        }
        val uri = runCatching { Uri.parse(qrText) }.getOrNull()
        if (uri?.scheme != "v3ray-backup" || uri.host != "share") {
            toastError(R.string.toast_failure)
            return
        }
        val host = uri.getQueryParameter("host") ?: run { toastError(R.string.toast_failure); return }
        val port = uri.getQueryParameter("port")?.toIntOrNull() ?: run { toastError(R.string.toast_failure); return }
        val token = uri.getQueryParameter("token") ?: run { toastError(R.string.toast_failure); return }
        val expectedHash = uri.getQueryParameter("sha256") ?: run { toastError(R.string.toast_failure); return }
        if (port !in 1..65535 || token.length !in 16..128 || !expectedHash.matches(Regex("[a-fA-F0-9]{64}"))) {
            toastError(R.string.toast_failure)
            return
        }

        synchronized(receiveLock) {
            if (receiveInProgress || _isLoading.value || shareJob?.isActive == true) return
            receiveInProgress = true
            val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                _isLoading.value = true
                try {
                    val hostAddress = host.removePrefix("[").removeSuffix("]")
                    if (hostAddress.length !in 1..45) {
                        toastError(R.string.toast_failure)
                        return@launch
                    }
                    if (hostAddress.contains(":") && (!hostAddress.matches(Regex("[0-9a-fA-F:]+")) || runCatching { InetAddress.getByName(hostAddress) }.getOrNull() !is Inet6Address)) {
                        toastError(R.string.toast_failure)
                        return@launch
                    }
                    if (!hostAddress.contains(":") && (hostAddress.split(".").size != 4 || hostAddress.split(".").any { part -> part.toIntOrNull()?.let { it !in 0..255 } != false })) {
                        toastError(R.string.toast_failure)
                        return@launch
                    }
                    val target = File(cacheDir, "lan_restore_${UUID.randomUUID()}.zip")
                    var receivedBytes = 0L
                    try {
                        val declaredSize = withContext(Dispatchers.IO) {
                            val urlHost = if (hostAddress.contains(":")) "[$hostAddress]" else hostAddress
                            val connection = URL("http://$urlHost:$port/backup").openConnection() as HttpURLConnection
                            connection.connectTimeout = 5_000
                            connection.readTimeout = 30_000
                            connection.requestMethod = "GET"
                            connection.setRequestProperty("Authorization", "Bearer $token")
                            try {
                                if (connection.responseCode != 200) throw IOException("LAN backup server returned ${connection.responseCode}")
                                val headerSize = connection.getHeaderFieldLong("Content-Length", -1L)
                                if (headerSize !in 1..(128L * 1024 * 1024)) throw IOException("Invalid LAN backup size")
                                connection.inputStream.use { input -> target.outputStream().use { output ->
                                    val buffer = ByteArray(16 * 1024)
                                    var total = 0L
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        if (total > 128L * 1024 * 1024) throw IOException("LAN backup exceeds size limit")
                                        output.write(buffer, 0, count)
                                    }
                                    receivedBytes = total
                                } }
                                val digest = target.inputStream().use { stream ->
                                    val hash = MessageDigest.getInstance("SHA-256")
                                    val buffer = ByteArray(16 * 1024)
                                    while (true) {
                                        val count = stream.read(buffer)
                                        if (count < 0) break
                                        hash.update(buffer, 0, count)
                                    }
                                    hash.digest().joinToString("") { "%02x".format(it) }
                                }
                                if (!digest.equals(expectedHash, ignoreCase = true)) throw IOException("LAN backup checksum mismatch")
                                // The try block is this lambda's expression, so its value is the
                                // declared size; the finally clause only closes the connection.
                                headerSize
                            } finally {
                                connection.disconnect()
                            }
                        }
                        if (receivedBytes != declaredSize) throw IOException("LAN backup content length mismatch")
                        if (performRestore(cacheDir, target)) {
                            toastSuccess(R.string.toast_success)
                            _viewModelEvent.send(BackupViewModelEvent.RestoreSuccess)
                        } else toastError(R.string.toast_failure)
                    } catch (e: Exception) {
                        LogUtil.e(AppConfig.TAG, "Failed to receive LAN backup", e)
                        toastError(R.string.toast_failure)
                    } finally {
                        target.delete()
                    }
                } finally {
                    _isLoading.value = false
                    synchronized(receiveLock) {
                        receiveInProgress = false
                        receiveJob = null
                    }
                }
            }
            receiveJob = job
            job.start()
        }
    }

    fun stopLanBackupShare() {
        synchronized(lanShareLock) {
            shareStarting = false
            shareJob?.cancel()
            shareJob = null
            lanShareState?.transferJob?.cancel()
            lanShareState?.client?.close()
            lanShareState?.server?.close()
            lanShareState?.file?.delete()
            lanShareState = null
        }
    }

    private fun createLanShare(file: File): LanShareState {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList() ?: emptyList()
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        val hostAddress = try {
            interfaces.asSequence()
            .filter { it.isUp && !it.isLoopback && !it.name.startsWith("tun", ignoreCase = true) }
            .flatMap { network ->
                val wifi = network.name.startsWith("wlan", true) || network.name.startsWith("wifi", true)
                (network.inetAddresses?.toList() ?: emptyList()).asSequence().filterIsInstance<Inet4Address>()
                    .filter { it.isSiteLocalAddress && !it.isLinkLocalAddress }
                    .map { address -> (if (wifi) 0 else 1) to address }
            }.sortedBy { it.first }.map { it.second }.firstOrNull()
            ?: throw SocketException("No LAN IPv4 address")
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        val server = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(hostAddress, 0), 1)
                soTimeout = 120_000
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        val token = UUID.randomUUID().toString()
        val host = hostAddress.hostAddress
        val hash = try {
            file.inputStream().use { stream ->
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        } catch (e: Exception) {
            server.close()
            file.delete()
            throw e
        }
        val qrText = "v3ray-backup://share?host=${URLEncoder.encode(host, "UTF-8")}&port=${server.localPort}&token=$token&sha256=$hash"
        val qr = try {
            com.v2ray.ang.util.QRCodeDecoder.createQRCode(qrText, 600)
        } catch (e: Exception) {
            server.close()
            file.delete()
            throw IOException("Unable to generate share QR code", e)
        } ?: run {
            server.close()
            file.delete()
            throw IOException("Unable to generate share QR code")
        }
        val state = LanShareState(server, qr, file = file)
        synchronized(lanShareLock) {
            if (shareJob?.isActive != true) {
                server.close()
                file.delete()
                throw IOException("LAN share request was canceled")
            }
            lanShareState?.let { previous ->
                previous.transferJob?.cancel()
                previous.client?.close()
                previous.server.close()
                previous.file.delete()
            }
            lanShareState = state
        }
        val transferJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                // accept() and the transfer itself block the calling thread. Running them on the
                // main dispatcher (viewModelScope's default) froze the whole window before the QR
                // code could be drawn, so a tap on "share over LAN" looked like it did nothing.
                // runInterruptible keeps the 120 s timeout and cancellation able to break the block.
                withTimeout(120_000) {
                    val conn = kotlinx.coroutines.runInterruptible(Dispatchers.IO) { server.accept() }
                    conn.use { socket ->
                        synchronized(lanShareLock) {
                            val current = lanShareState?.takeIf { it.server === server }
                            if (current == null) socket.close() else current.client = socket
                        }
                        if (!socket.isClosed) withTimeout(120_000) {
                            kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                                serveBackup(socket, file, token)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "LAN backup transfer ended", e)
            } finally {
                server.close()
                synchronized(lanShareLock) {
                    if (lanShareState?.server === server) {
                        lanShareState?.client?.close()
                        lanShareState = null
                    }
                }
                file.delete()
            }
        }
        val activeState = state.copy(transferJob = transferJob)
        synchronized(lanShareLock) { lanShareState = activeState }
        transferJob.start()
        return activeState
    }

    private fun serveBackup(socket: Socket, file: File, expectedToken: String) {
        socket.soTimeout = 10_000
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readHttpLine(input) ?: return
        if (requestLine.length > 2048) return
        val authValues = mutableListOf<String>()
        var headerCount = 0
        var headerBytes = 0
        while (true) {
            val line = readHttpLine(input) ?: return
            headerBytes += line.length
            if (headerBytes > 8192) return
            if (line.isEmpty()) break
            headerCount++
            if (headerCount > 64) return
            if (line.startsWith("Authorization:", ignoreCase = true)) {
                authValues += line.substringAfter(":").trim()
            }
        }
        val auth = authValues.singleOrNull()
        val authorized = requestLine == "GET /backup HTTP/1.1" && auth == "Bearer $expectedToken"
        val output = socket.getOutputStream()
        if (!authorized) {
            output.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            return
        }
        output.write("HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: ${file.length()}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
        file.inputStream().use { it.copyTo(output) }
        output.flush()
    }

    private fun readHttpLine(input: BufferedInputStream): String? {
        val bytes = java.io.ByteArrayOutputStream()
        while (bytes.size() <= 2048) {
            val value = input.read()
            if (value < 0) return if (bytes.size() == 0) null else bytes.toString(Charsets.US_ASCII.name())
            if (value == '\n'.code) {
                val line = bytes.toByteArray().toString(Charsets.US_ASCII)
                return line.removeSuffix("\r")
            }
            bytes.write(value)
        }
        throw IOException("HTTP header line exceeds limit")
    }

    fun exportBackupToUri(cacheDir: File, appName: String, targetUri: Uri) {
        launchLoading {
            withContext(Dispatchers.IO) {
                var cacheFile: File? = null
                try {
                    val ret = backupConfigurationToCache(cacheDir, appName)
                    if (!ret.first) {
                        toastError(R.string.toast_failure)
                        return@withContext
                    }
                    cacheFile = File(ret.second)
                    app.contentResolver.openOutputStream(targetUri)?.use { output ->
                        cacheFile.inputStream().use { input ->
                            input.copyTo(output)
                        }
                    } ?: throw IOException("Unable to open output stream for targetUri: $targetUri")

                    toastSuccess(R.string.toast_success)
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Failed to copy backup to Uri", e)
                    toastError(R.string.toast_failure)
                } finally {
                    cacheFile?.delete()
                }
            }
        }
    }

    fun restoreFromUri(cacheDir: File, uri: Uri) {
        launchLoading {
            withContext(Dispatchers.IO) {
                var tempFile: File? = null
                try {
                    tempFile = File(cacheDir.absolutePath, "${System.currentTimeMillis()}.zip")
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        tempFile.outputStream().use { fileOut ->
                            input.copyTo(fileOut)
                        }
                    } ?: throw IOException("Unable to open input stream for Uri: $uri")

                    val success = performRestore(cacheDir, tempFile)
                    if (success) {
                        toastSuccess(R.string.toast_success)
                        _viewModelEvent.send(BackupViewModelEvent.RestoreSuccess)
                    } else {
                        toastError(R.string.toast_failure)
                    }
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "Error during file restore from Uri", e)
                    toastError(R.string.toast_failure)
                } finally {
                    tempFile?.delete()
                }
            }
        }
    }

    fun backupViaWebDav(cacheDir: File, appName: String) {
        val config = _webDavConfig.value
        if (config == null || (config.baseUrl.isEmpty())) {
            toastError(R.string.title_webdav_config_setting_unknown)
            return
        }

        launchLoading {
            var tempFile: File? = null
            try {
                val ret = withContext(Dispatchers.IO) { backupConfigurationToCache(cacheDir, appName) }
                if (!ret.first) {
                    toastError(R.string.toast_failure)
                    return@launchLoading
                }

                tempFile = File(ret.second)
                WebDavManager.init(config)

                val ok = try {
                    WebDavManager.uploadFile(tempFile, AppConfig.WEBDAV_BACKUP_FILE_NAME)
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "WebDAV upload error", e)
                    false
                }

                if (ok) {
                    toastSuccess(R.string.toast_success)
                } else {
                    toastError(R.string.toast_failure)
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "WebDAV backup error", e)
                toastError(R.string.toast_failure)
            } finally {
                tempFile?.delete()
            }
        }
    }

    fun restoreViaWebDav(cacheDir: File) {
        val config = _webDavConfig.value
        if (config == null || (config.baseUrl.isEmpty())) {
            toastError(R.string.title_webdav_config_setting_unknown)
            return
        }

        launchLoading {
            var target: File? = null
            try {
                target = File(cacheDir, "download_${System.currentTimeMillis()}.zip")
                WebDavManager.init(config)
                val ok = WebDavManager.downloadFile(AppConfig.WEBDAV_BACKUP_FILE_NAME, target)
                if (!ok) {
                    toastError(R.string.toast_failure)
                    return@launchLoading
                }

                if (performRestore(cacheDir, target)) {
                    toastSuccess(R.string.toast_success)
                    _viewModelEvent.send(BackupViewModelEvent.RestoreSuccess)
                } else {
                    toastError(R.string.toast_failure)
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "WebDAV download error", e)
                toastError(R.string.toast_failure)
            } finally {
                target?.delete()
            }
        }
    }

    private fun backupConfigurationToCache(cacheDir: File, appName: String): Pair<Boolean, String> =
        synchronized(backupLock) { backupConfigurationToCacheLocked(cacheDir, appName) }

    private val backupLock = Any()

    private fun backupConfigurationToCacheLocked(cacheDir: File, appName: String): Pair<Boolean, String> {
        val dateFormatted = SimpleDateFormat(
            "yyyy-MM-dd-HH-mm-ss",
            Locale.getDefault()
        ).format(System.currentTimeMillis())
        val folderName = "${appName}_$dateFormatted"
        val backupDir = cacheDir.absolutePath + "/$folderName"
        val outputZipFilePath = "${cacheDir.absolutePath}/$folderName.zip"

        val count = MMKV.backupAllToDirectory(backupDir)
        if (count <= 0) {
            return Pair(false, "")
        }

        return if (ZipUtil.zipFromFolder(backupDir, outputZipFilePath)) {
            Pair(true, outputZipFilePath)
        } else {
            File(outputZipFilePath).delete()
            File(backupDir).deleteRecursively()
            Pair(false, "")
        }
    }

    private suspend fun performRestore(cacheDir: File, zipFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val backupDir = File(cacheDir, "restore_${System.nanoTime()}")
            try {
                if (!ZipUtil.unzipToFolder(zipFile, backupDir.absolutePath)) {
                    return@withContext false
                }

                val count = MMKV.restoreAllFromDirectory(backupDir.absolutePath)
                SettingsChangeManager.makeSetupGroupTab()
                SettingsChangeManager.makeRestartService()
                count > 0
            } finally {
                backupDir.deleteRecursively()
            }
        }
}
