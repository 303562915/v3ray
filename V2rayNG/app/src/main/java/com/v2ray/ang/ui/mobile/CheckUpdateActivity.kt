package com.v2ray.ang.ui.mobile

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.dto.UpdateChannel
import com.v2ray.ang.dto.UpdateInstallStage
import com.v2ray.ang.handler.ShizukuInstaller
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsMenuItem
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.VersionInfoBlock
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.util.Utils
import com.v2ray.ang.vm.CheckUpdateViewModel

class CheckUpdateActivity : BaseComponentActivity() {

    private val viewModel: CheckUpdateViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            viewModel.checkForUpdates()
        }
    }

    @Composable
    override fun ScreenContent() {
        CheckUpdateScreen(viewModel = viewModel, onBackClick = { finish() })
    }
}

@Composable
fun CheckUpdateScreen(
    viewModel: CheckUpdateViewModel,
    onBackClick: () -> Unit
) {
    val context = LocalContext.current

    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val checkPreRelease by viewModel.checkPreRelease.collectAsStateWithLifecycle()
    val showUpdateDialog by viewModel.showUpdateDialog.collectAsStateWithLifecycle()
    val updateResult by viewModel.updateResult.collectAsStateWithLifecycle()
    val downloadState by viewModel.downloadState.collectAsStateWithLifecycle()
    val installAccess by viewModel.installAccess.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.update_check_for_update),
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
            SettingsSwitchItem(
                icon = painterResource(R.drawable.ic_source_code_24dp),
                title = stringResource(R.string.update_check_pre_release),
                checked = checkPreRelease,
                onCheckedChange = { viewModel.toggleCheckPreRelease(it) }
            )
            SettingsMenuItem(
                icon = painterResource(R.drawable.ic_check_update_24dp),
                title = stringResource(R.string.update_check_for_update),
                onClick = { viewModel.checkForUpdates() }
            )
            VersionInfoBlock(versionText = viewModel.versionText)
            NavigationBarsSpacer()
        }
    }

    if (showUpdateDialog && updateResult != null) {
        val result = updateResult!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissUpdateDialog() },
            title = { Text(stringResource(R.string.update_new_version_found, result.latestVersion ?: "")) },
            text = {
                Column {
                    if (downloadState.isBusy) {
                        val known = if (downloadState.isDownloading) {
                            downloadState.progressPercent
                        } else {
                            downloadState.stagePercent
                        }
                        if (known >= 0) {
                            LinearProgressIndicator(
                                progress = { known / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // A stage that cannot count its steps gets an indeterminate bar:
                            // a bar frozen at 0% through the longest step reads as "stuck".
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            text = if (downloadState.isDownloading) {
                                stringResource(R.string.update_downloading, downloadState.progressPercent)
                            } else {
                                installStageText(downloadState.stage, downloadState.stagePercent)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    } else {
                        val scrollState = rememberScrollState()
                        Text(
                            text = result.releaseNotes.orEmpty(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState)
                                .verticalScrollbar(scrollState)
                        )
                    }
                    // Which mirror is serving the package: image bed first, GitHub when it fails.
                    val channelResId = when (downloadState.source ?: result.source) {
                        UpdateChannel.IMAGE_BED -> R.string.update_source_image_bed
                        UpdateChannel.GITHUB -> R.string.update_source_github
                        null -> null
                    }
                    if (channelResId != null) {
                        Text(
                            text = stringResource(R.string.update_source_line, stringResource(channelResId)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                    // Which route the install will take, before the tap. Reuses the settings
                    // row's four states, so "the update went to the system installer" has a
                    // reason on screen and, when it is a missing grant, a place to fix it.
                    if (!downloadState.isBusy) {
                        val accessResId = when (installAccess) {
                            ShizukuInstaller.Access.READY -> R.string.shizuku_state_ready
                            ShizukuInstaller.Access.UNAUTHORIZED -> R.string.shizuku_state_unauthorized
                            ShizukuInstaller.Access.NOT_RUNNING -> R.string.shizuku_state_not_running
                            ShizukuInstaller.Access.MISSING -> R.string.shizuku_state_missing
                            null -> null
                        }
                        if (accessResId != null) {
                            Text(
                                text = stringResource(accessResId),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (installAccess == ShizukuInstaller.Access.READY) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .clickable(
                                        enabled = installAccess == ShizukuInstaller.Access.UNAUTHORIZED
                                    ) { viewModel.requestInstallAccess() }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !downloadState.isBusy,
                    onClick = { viewModel.downloadAndInstallUpdate() }
                ) {
                    Text(
                        if (downloadState.failed) {
                            stringResource(R.string.update_retry)
                        } else {
                            stringResource(R.string.update_now)
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !downloadState.isBusy,
                    onClick = {
                        viewModel.dismissUpdateDialog()
                        result.downloadUrl?.let { Utils.openUri(context, it) }
                    }
                ) {
                    Text(stringResource(R.string.update_open_with_browser))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }
}

/**
 * The line under the progress bar while the package is being installed.
 *
 * Stages that cannot report progress fall back to the preparing text: at that point the question is
 * "is anything happening", not "how far".
 */
@Composable
private fun installStageText(stage: UpdateInstallStage?, percent: Int): String = when (stage) {
    UpdateInstallStage.PUSHING ->
        stringResource(R.string.install_stage_pushing, percent.coerceIn(0, 100))

    UpdateInstallStage.INSTALLING,
    UpdateInstallStage.SYSTEM -> stringResource(R.string.install_stage_installing)

    UpdateInstallStage.ROOT -> stringResource(R.string.install_stage_root)

    // Preparing and staging are the same wait from the user's side: bytes are being put in
    // place for the installer.
    else -> stringResource(R.string.install_stage_staging)
}
