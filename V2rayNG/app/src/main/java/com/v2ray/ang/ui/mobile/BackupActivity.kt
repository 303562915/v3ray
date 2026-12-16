package com.v2ray.ang.ui.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.WebDavConfig
import com.v2ray.ang.extension.toast
import com.v2ray.ang.handler.BackupCloudShare
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.base.HelperBaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.ConfirmDialog
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.InputDialog
import com.v2ray.ang.ui.mobile.compose.InputField
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.vm.BackupViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class BackupLocation(@StringRes val labelRes: Int) {
    Local(R.string.backup_location_local),
    WebDav(R.string.backup_location_webdav)
}

/** How a backup leaves this device: a local QR code, or a code stored on the cloud. */
enum class ShareMethod(@StringRes val labelRes: Int) {
    Lan(R.string.backup_share_via_lan),
    Cloud(R.string.backup_share_via_cloud)
}

/** How a backup arrives: scan either code, or type the cloud one. */
enum class ReceiveMethod(@StringRes val labelRes: Int) {
    Scan(R.string.backup_receive_via_scan),
    Code(R.string.backup_receive_via_code)
}

class BackupActivity : HelperBaseComponentActivity() {

    private val viewModel: BackupViewModel by viewModels()
    private var lanShareQrCode by mutableStateOf<Bitmap?>(null)
    private var pendingLanShare by mutableStateOf<String?>(null)
    private var pendingCloudScan by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeViewModel()
        // The code list is cheap to fetch and the row shows how many this install uploaded.
        viewModel.refreshCloudShares()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.viewModelEvent.collect { event ->
                    when (event) {
                        is BackupViewModel.BackupViewModelEvent.ShareFile -> {
                            handleShareFile(event.filePath)
                        }

                        is BackupViewModel.BackupViewModelEvent.RestoreSuccess -> {
                            SettingsManager.initApp(this@BackupActivity)
                        }

                        is BackupViewModel.BackupViewModelEvent.LanShareReady -> {
                            lanShareQrCode = event.qrCode
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        viewModel.stopLanBackupShare()
        lanShareQrCode?.recycle()
        lanShareQrCode = null
        super.onDestroy()
    }

    /** Copies the share code, so it can be pasted on another device instead of read out loud. */
    private fun copyCloudShareCode(code: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.backup_cloud_group), code))
        toast(R.string.backup_cloud_copied)
    }

    @Composable
    override fun ScreenContent() {
        val cloudShareIssue by viewModel.cloudShareIssue.collectAsStateWithLifecycle()
        BackupScreen(
            isLoadingState = viewModel.isLoading,
            webDavConfigState = viewModel.webDavConfig,
            pendingLanShare = pendingLanShare,
            onLanRestoreConfirm = { qr -> viewModel.receiveLanBackupShare(qr, cacheDir) },
            // The scanned text lives in the activity; the screen only reads it, so clearing it has
            // to go back through this callback instead of assigning to the parameter.
            onConsumeLanShare = { pendingLanShare = null },
            onBackupOptionSelected = { location ->
                when (location) {
                    BackupLocation.Local -> backupViaLocal()
                    BackupLocation.WebDav -> viewModel.backupViaWebDav(cacheDir, getString(R.string.app_name))
                }
            },
            onShareClick = { viewModel.startLanBackupShare(cacheDir, getString(R.string.app_name)) },
            onReceiveLanShare = { launchQRCodeScanner { qr ->
                val scanned = qr?.trim().orEmpty()
                // One scanner for both transports: the cloud dialog prints the same six digits as a
                // QR, so a clean LAN share URI keeps its confirm dialog while an all-digit code goes
                // to the import dialog. Anything else is not a backup code at all.
                val lanUri = runCatching { android.net.Uri.parse(scanned) }.getOrNull()
                val isLanShare = lanUri?.scheme == "v3ray-backup" && lanUri.host == "share"
                val cloudCode = BackupCloudShare.normalizeCode(scanned)
                when {
                    isLanShare -> pendingLanShare = scanned
                    cloudCode != null -> pendingCloudScan = cloudCode
                    scanned.isNotEmpty() -> toast(R.string.backup_code_unrecognized)
                }
            } },
            lanShareQrCode = lanShareQrCode,
            onDismissLanShare = {
                viewModel.stopLanBackupShare()
                lanShareQrCode?.recycle()
                lanShareQrCode = null
            },
            cloudSharesState = viewModel.cloudShares,
            cloudShareIssue = cloudShareIssue,
            onCloudUpload = { days -> viewModel.uploadBackupToCloud(cacheDir, getString(R.string.app_name), days) },
            onCloudImport = { code -> viewModel.importFromCloud(code, cacheDir) },
            onCloudListOpen = { viewModel.refreshCloudShares() },
            onCloudDelete = { share -> viewModel.deleteCloudShare(share) },
            onCloudDismiss = { viewModel.dismissCloudShareIssue() },
            onCloudCopy = { code -> copyCloudShareCode(code) },
            pendingCloudScan = pendingCloudScan,
            onCloudScanConsumed = { pendingCloudScan = null },
            onRestoreOptionSelected = { location ->
                when (location) {
                    BackupLocation.Local -> restoreViaLocal()
                    BackupLocation.WebDav -> viewModel.restoreViaWebDav(cacheDir)
                }
            },
            onCleanupProfiles = viewModel::cleanupProfileStorage,
            onWebDavSave = { config -> viewModel.saveWebDavConfig(config) },
            onBackClick = { finish() }
        )
    }

    private fun handleShareFile(filePath: String) {
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("application/zip")
                    .setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .putExtra(
                        Intent.EXTRA_STREAM,
                        FileProvider.getUriForFile(
                            this,
                            BuildConfig.APPLICATION_ID + ".cache",
                            File(filePath)
                        )
                    ),
                getString(R.string.title_configuration_share)
            )
        )
    }

    private fun backupViaLocal() {
        val appName = getString(R.string.app_name)
        val defaultFileName = viewModel.generateBackupFileName(appName)

        launchCreateDocument(defaultFileName) { uri ->
            if (uri != null) {
                viewModel.exportBackupToUri(cacheDir, appName, uri)
            }
        }
    }

    private fun restoreViaLocal() {
        launchFileChooser { uri ->
            if (uri != null) {
                viewModel.restoreFromUri(cacheDir, uri)
            }
        }
    }
}

@Composable
fun BackupScreen(
    isLoadingState: StateFlow<Boolean>,
    webDavConfigState: StateFlow<WebDavConfig?>,
    pendingLanShare: String?,
    onLanRestoreConfirm: (String) -> Unit,
    onConsumeLanShare: () -> Unit,
    onBackupOptionSelected: (BackupLocation) -> Unit,
    onShareClick: () -> Unit,
    onReceiveLanShare: () -> Unit,
    lanShareQrCode: Bitmap?,
    onDismissLanShare: () -> Unit,
    cloudSharesState: StateFlow<List<BackupCloudShare.Share>>,
    cloudShareIssue: BackupViewModel.CloudShareIssue?,
    onCloudUpload: (Int) -> Unit,
    onCloudImport: (String) -> Unit,
    onCloudListOpen: () -> Unit,
    onCloudDelete: (BackupCloudShare.Share) -> Unit,
    onCloudDismiss: () -> Unit,
    onCloudCopy: (String) -> Unit,
    pendingCloudScan: String?,
    onCloudScanConsumed: () -> Unit,
    onRestoreOptionSelected: (BackupLocation) -> Unit,
    onCleanupProfiles: () -> Unit,
    onWebDavSave: (WebDavConfig) -> Unit,
    onBackClick: () -> Unit
) {
    val isLoading by isLoadingState.collectAsState()
    val currentWebDavConfig by webDavConfigState.collectAsState()
    val cloudShares by cloudSharesState.collectAsState()
    var showBackupDialog by remember { mutableStateOf(false) }
    var pendingShare by remember { mutableStateOf<String?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showCleanupDialog by remember { mutableStateOf(false) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    var showCloudImportDialog by remember { mutableStateOf(false) }
    var showCloudListDialog by remember { mutableStateOf(false) }
    var showShareMethodDialog by remember { mutableStateOf(false) }
    var showReceiveMethodDialog by remember { mutableStateOf(false) }
    var showCloudTtlDialog by remember { mutableStateOf(false) }
    var cloudCodeInput by remember { mutableStateOf("") }
    var pendingCloudDelete by remember { mutableStateOf<BackupCloudShare.Share?>(null) }

    val webDavSummary = currentWebDavConfig?.baseUrl
    LaunchedEffect(pendingShare) {
        pendingShare?.let(onLanRestoreConfirm)
        pendingShare = null
    }
    // A scanned cloud code lands here: fill the import field so the same OK button still confirms
    // the restore, instead of a scan silently overwriting the configuration.
    LaunchedEffect(pendingCloudScan) {
        val scanned = pendingCloudScan ?: return@LaunchedEffect
        cloudCodeInput = scanned
        showCloudImportDialog = true
        onCloudScanConsumed()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.title_configuration_backup_restore),
                onBackClick = onBackClick,
                isLoading = isLoading
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
        ) {
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_backup_24dp),
                title = stringResource(R.string.title_configuration_backup),
                onClick = { showBackupDialog = true },
                divider = true,
            )
            // Sharing is one entry, not one per transport: the picker decides between the LAN QR
            // (both phones on the same network) and the cloud code (any network, a row on Appwrite).
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_share_24dp),
                title = stringResource(R.string.backup_share),
                onClick = { showShareMethodDialog = true },
                divider = true,
            )
            // Receiving is one entry too: a scan accepts both the LAN QR and the cloud code, and the
            // typed code path is there for a phone whose camera is unavailable.
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_restore_24dp),
                title = stringResource(R.string.backup_receive),
                onClick = { showReceiveMethodDialog = true },
                divider = true,
            )
            // Managing the uploaded codes needs its own row: a restart would otherwise force a new
            // upload just to reach the list and delete an old entry.
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_qr_code_24dp),
                title = stringResource(R.string.backup_cloud_my_codes),
                subtitle = if (cloudShares.isEmpty()) {
                    stringResource(R.string.backup_cloud_empty)
                } else {
                    cloudShares.size.toString()
                },
                onClick = {
                    onCloudListOpen()
                    showCloudListDialog = true
                },
                divider = true,
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_restore_24dp),
                title = stringResource(R.string.title_configuration_restore),
                onClick = { showRestoreDialog = true },
                divider = true,
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_delete_24dp),
                title = stringResource(R.string.title_profile_storage_cleanup),
                subtitle = stringResource(R.string.summary_profile_storage_cleanup),
                onClick = { showCleanupDialog = true }
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_settings_24dp),
                title = stringResource(R.string.title_webdav_config_setting),
                subtitle = webDavSummary,
                onClick = { showWebDavDialog = true }
            )
            NavigationBarsSpacer()
        }
    }

    if (pendingLanShare != null) {
        ConfirmDialog(
            title = stringResource(R.string.backup_lan_receive),
            message = stringResource(R.string.backup_lan_restore_confirm),
            onConfirm = {
                pendingShare = pendingLanShare
                onConsumeLanShare()
            },
            onDismiss = onConsumeLanShare
        )
    }

    if (lanShareQrCode != null) {
        Dialog(onDismissRequest = onDismissLanShare) {
            androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.backup_lan_share_title), style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(12.dp))
                    Image(
                        bitmap = lanShareQrCode!!.asImageBitmap(),
                        contentDescription = stringResource(R.string.acc_qr_code),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.backup_lan_share_hint))
                    TextButton(onClick = onDismissLanShare) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        }
    }

    if (cloudShareIssue != null) {
        CloudShareCodeDialog(
            issue = cloudShareIssue,
            onCopy = { onCloudCopy(cloudShareIssue.code) },
            onOpenList = {
                onCloudDismiss()
                onCloudListOpen()
                showCloudListDialog = true
            },
            onDismiss = onCloudDismiss
        )
    }

    if (showCloudImportDialog) {
        InputDialog(
            title = stringResource(R.string.backup_cloud_import),
            fields = listOf(
                InputField(
                    label = stringResource(R.string.backup_cloud_code_label),
                    value = cloudCodeInput
                )
            ),
            onFieldChange = { _, value -> cloudCodeInput = value.filter { it in '0'..'9' }.take(6) },
            confirmText = stringResource(R.string.action_ok),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = {
                showCloudImportDialog = false
                onCloudImport(cloudCodeInput)
                cloudCodeInput = ""
            },
            onDismiss = {
                showCloudImportDialog = false
                // A cancelled import must not leave the previous code in the field.
                cloudCodeInput = ""
            }
        )
    }

    if (showCloudListDialog) {
        CloudSharesSheet(
            shares = cloudShares,
            onDelete = { share -> pendingCloudDelete = share },
            onDismiss = { showCloudListDialog = false }
        )
    }

    pendingCloudDelete?.let { share ->
        DeleteConfirmDialog(
            message = stringResource(R.string.backup_cloud_delete_confirm),
            onConfirm = {
                pendingCloudDelete = null
                onCloudDelete(share)
            },
            onDismiss = { pendingCloudDelete = null }
        )
    }

    if (showShareMethodDialog) {
        SelectListDialog(
            title = stringResource(R.string.backup_share),
            options = ShareMethod.entries,
            optionText = { stringResource(it.labelRes) },
            onSelected = { method ->
                showShareMethodDialog = false
                when (method) {
                    ShareMethod.Lan -> onShareClick()
                    ShareMethod.Cloud -> showCloudTtlDialog = true
                }
            },
            onDismiss = { showShareMethodDialog = false }
        )
    }

    if (showReceiveMethodDialog) {
        SelectListDialog(
            title = stringResource(R.string.backup_receive),
            options = ReceiveMethod.entries,
            optionText = { stringResource(it.labelRes) },
            onSelected = { method ->
                showReceiveMethodDialog = false
                when (method) {
                    ReceiveMethod.Scan -> onReceiveLanShare()
                    ReceiveMethod.Code -> showCloudImportDialog = true
                }
            },
            onDismiss = { showReceiveMethodDialog = false }
        )
    }

    if (showCloudTtlDialog) {
        // The code stops working on its own after this many days; nothing else has to be remembered.
        SelectListDialog(
            title = stringResource(R.string.backup_cloud_ttl_title),
            options = BackupCloudShare.TTL_DAYS,
            optionText = { days -> stringResource(R.string.backup_cloud_ttl_days, days) },
            onSelected = { days ->
                showCloudTtlDialog = false
                onCloudUpload(days)
            },
            onDismiss = { showCloudTtlDialog = false }
        )
    }

    if (showBackupDialog) {
        SelectListDialog(
            title = stringResource(R.string.title_configuration_backup),
            options = BackupLocation.entries,
            optionText = { stringResource(it.labelRes) },
            onSelected = { location ->
                showBackupDialog = false
                onBackupOptionSelected(location)
            },
            onDismiss = { showBackupDialog = false }
        )
    }
    if (showRestoreDialog) {
        SelectListDialog(
            title = stringResource(R.string.title_configuration_restore),
            options = BackupLocation.entries,
            optionText = { stringResource(it.labelRes) },
            onSelected = { location ->
                showRestoreDialog = false
                onRestoreOptionSelected(location)
            },
            onDismiss = { showRestoreDialog = false }
        )
    }
    if (showCleanupDialog) {
        DeleteConfirmDialog(
            message = stringResource(R.string.message_profile_storage_cleanup),
            onConfirm = onCleanupProfiles,
            onDismiss = { showCleanupDialog = false }
        )
    }
    if (showWebDavDialog) {
        WebDavInputDialog(
            initialConfig = currentWebDavConfig,
            onSave = {
                showWebDavDialog = false
                onWebDavSave(it)
            },
            onDismiss = { showWebDavDialog = false }
        )
    }
}

@Composable
private fun WebDavInputDialog(
    initialConfig: WebDavConfig?,
    onSave: (WebDavConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf(initialConfig?.baseUrl ?: "") }
    var username by remember { mutableStateOf(initialConfig?.username ?: "") }
    var password by remember { mutableStateOf(initialConfig?.password ?: "") }
    var remotePath by remember { mutableStateOf(initialConfig?.remoteBasePath ?: "/") }

    val fields = listOf(
        InputField(
            label = stringResource(R.string.title_webdav_url),
            value = url
        ),
        InputField(
            label = stringResource(R.string.title_webdav_user),
            value = username
        ),
        InputField(
            label = stringResource(R.string.title_webdav_pass),
            value = password,
            visualTransformation = VisualTransformation.None
        ),
        InputField(
            label = stringResource(R.string.title_webdav_remote_path),
            value = remotePath
        )
    )

    InputDialog(
        title = stringResource(R.string.title_webdav_config_setting),
        fields = fields,
        onFieldChange = { index, value ->
            when (index) {
                0 -> url = value
                1 -> username = value
                2 -> password = value
                3 -> remotePath = value
            }
        },
        confirmText = stringResource(R.string.menu_item_save_config),
        dismissText = stringResource(R.string.action_cancel),
        onConfirm = {
            onSave(
                WebDavConfig(
                    baseUrl = url.trim(),
                    username = username.trim().ifEmpty { null },
                    password = password,
                    remoteBasePath = remotePath.trim().ifEmpty { AppConfig.WEBDAV_BACKUP_DIR }
                )
            )
        },
        onDismiss = onDismiss
    )
}

/**
 * Shows the six-digit code plus its QR form.
 *
 * Both carry the same value: typing the code is the fallback for a device that cannot scan, and the
 * QR is only there to save typing on the other phone.
 */
@Composable
private fun CloudShareCodeDialog(
    issue: BackupViewModel.CloudShareIssue,
    onCopy: () -> Unit,
    onOpenList: () -> Unit,
    onDismiss: () -> Unit
) {
    val code = issue.code
    val qrCode = issue.qrCode
    val expiresAt = issue.expiresAt
    // The bitmap is owned by the screen that draws it: recycling it here, after the Image has left
    // the composition, is the only moment that cannot race a draw.
    DisposableEffect(qrCode) {
        onDispose { qrCode?.takeIf { !it.isRecycled }?.recycle() }
    }
    Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.backup_cloud_code_label), style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                Text(code, style = MaterialTheme.typography.displaySmall)
                if (qrCode != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Image(
                        bitmap = qrCode.asImageBitmap(),
                        contentDescription = code,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.backup_cloud_expires_at, formatShareDate(expiresAt)),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.backup_cloud_code_hint),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row {
                    TextButton(onClick = onCopy) {
                        Text(stringResource(R.string.backup_cloud_copy))
                    }
                    TextButton(onClick = onOpenList) {
                        Text(stringResource(R.string.backup_cloud_my_codes))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.action_close))
                    }
                }
            }
        }
    }
}

/**
 * Appwrite hands back `$createdAt` as an ISO-8601 UTC timestamp; the list shows it in the local
 * format and time zone, so two phones in different zones read the same share the same way.
 */
private fun formatShareDate(createdAt: String): String {
    if (createdAt.isBlank()) return ""
    val isoPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )
    val utc = TimeZone.getTimeZone("UTC")
    for (pattern in isoPatterns) {
        val parser = SimpleDateFormat(pattern, Locale.US).apply { timeZone = utc }
        val parsed = runCatching { parser.parse(createdAt) }.getOrNull() ?: continue
        return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(parsed)
    }
    return createdAt.take(10)
}

/** Same rendering for an epoch millis instant, used by the expiry line. */
private fun formatShareDate(epochMillis: Long): String {
    if (epochMillis <= 0) return ""
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))
}

/** Lists the shares this install uploaded as a sheet, with a delete action per row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CloudSharesSheet(
    shares: List<BackupCloudShare.Share>,
    onDelete: (BackupCloudShare.Share) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.backup_cloud_my_codes),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_close))
                }
            }
            if (shares.isEmpty()) {
                Text(
                    text = stringResource(R.string.backup_cloud_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    shares.forEach { share ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(share.code, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = stringResource(
                                        R.string.backup_cloud_share_meta,
                                        formatShareDate(share.createdAt),
                                        share.size / 1024
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                val expiryText = when {
                                    BackupCloudShare.isExpired(share) ->
                                        stringResource(R.string.backup_cloud_code_expired)
                                    share.expiresAt > 0 -> stringResource(
                                        R.string.backup_cloud_expires_at,
                                        formatShareDate(share.expiresAt)
                                    )
                                    else -> null
                                }
                                if (expiryText != null) {
                                    Text(text = expiryText, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            IconButton(onClick = { onDelete(share) }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete_24dp),
                                    contentDescription = stringResource(R.string.action_delete)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
