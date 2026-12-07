package com.v2ray.ang.ui.mobile

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.vm.CheckUpdateViewModel

/**
 * 「安装前确认」的那一个对话框：包已经下完，只等一次点头。
 *
 * 关于页不再有「发现新版本」的对话框 —— 更新这件事的画面是那张卡片（进度、速度、线路、失败原因
 * 都在上面），弹窗只在**需要用户回答**的时候出现。这与参考项目的分工一致：卡片是状态，对话框是
 * 决策。
 */
@Composable
fun UpdateDialog(viewModel: CheckUpdateViewModel) {
    val pending by viewModel.pendingConfirm.collectAsStateWithLifecycle()
    val ready = pending ?: return

    AlertDialog(
        onDismissRequest = { viewModel.postponePending() },
        title = { Text(stringResource(R.string.update_new_version_found, ready.version)) },
        text = { Text(stringResource(R.string.update_auto_install_confirm)) },
        confirmButton = {
            TextButton(onClick = { viewModel.installPending() }) {
                Text(stringResource(R.string.update_now))
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.postponePending() }) {
                Text(stringResource(R.string.update_later))
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}
