package com.v2ray.ang.ui.mobile

import android.app.Activity
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.v2ray.ang.AppConfig.BUILTIN_OUTBOUND_TAGS
import com.v2ray.ang.AppConfig.TAG_PROXY
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.AppPolicyItem
import com.v2ray.ang.extension.nullIfBlank
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.FormDropdownField
import com.v2ray.ang.ui.mobile.compose.FormTextField
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.compose.ServerSelectListDialog
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar
import com.v2ray.ang.vm.AppPolicyEditViewModel
import kotlinx.coroutines.launch

private val APP_POLICY_NETWORK_OPTIONS = listOf("tcp", "udp", "tcp,udp")

class AppPolicyEditActivity : BaseComponentActivity() {
    private val viewModel: AppPolicyEditViewModel by viewModels()

    private val position by lazy { intent.getIntExtra("position", -1) }
    private val initial: AppPolicyItem? by lazy { viewModel.getPolicy(position) }
    private val selectablePolicies: List<AppPolicyItem> by lazy {
        viewModel.getSelectablePolicies(initial?.id)
    }
    private val outboundSuggestions: List<String> by lazy { viewModel.getOutboundSuggestions() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        observeViewModel()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.viewModelEvent.collect { event ->
                    when (event) {
                        is AppPolicyEditViewModel.AppPolicyEditViewModelEvent.SaveSuccess,
                        is AppPolicyEditViewModel.AppPolicyEditViewModelEvent.DeleteSuccess -> {
                            finish()
                        }
                    }
                }
            }
        }
    }

    @Composable
    override fun ScreenContent() {
        AppPolicyEditScreen(
            position = position,
            initial = initial,
            selectablePolicies = selectablePolicies,
            outboundSuggestions = outboundSuggestions,
            onBackClick = { finish() },
            onSave = { policy -> viewModel.savePolicy(position, policy) },
            onDelete = { viewModel.deletePolicy(position) }
        )
    }
}

@Composable
fun AppPolicyEditScreen(
    position: Int,
    initial: AppPolicyItem?,
    selectablePolicies: List<AppPolicyItem>,
    outboundSuggestions: List<String>,
    onBackClick: () -> Unit,
    onSave: (AppPolicyItem) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val appPickerTitle = stringResource(R.string.app_policy_apps_pick)
    val scrollState = rememberScrollState()
    val ready = SettingsManager.canConfigureAppPolicies() && SettingsManager.canUseAppPolicies()

    var remarks by rememberSaveable { mutableStateOf(initial?.remarks ?: "") }
    var isRemarksError by rememberSaveable { mutableStateOf(false) }
    var enabled by rememberSaveable { mutableStateOf(initial?.enabled ?: true) }
    var packages by rememberSaveable { mutableStateOf(ArrayList(initial?.packages.orEmpty())) }
    var includes by rememberSaveable { mutableStateOf(ArrayList(initial?.includes.orEmpty())) }
    var domainText by rememberSaveable { mutableStateOf(initial?.domain?.joinToString(",") ?: "") }
    var ipText by rememberSaveable { mutableStateOf(initial?.ip?.joinToString(",") ?: "") }
    var port by rememberSaveable { mutableStateOf(initial?.port ?: "") }
    var network by rememberSaveable { mutableStateOf(initial?.network ?: "tcp,udp") }
    var protocol by rememberSaveable { mutableStateOf(initial?.protocol?.joinToString(",") ?: "") }
    var outboundTag by rememberSaveable { mutableStateOf(initial?.outboundTag ?: TAG_PROXY) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showOutboundDialog by rememberSaveable { mutableStateOf(false) }
    var showIncludeDialog by rememberSaveable { mutableStateOf(false) }

    val outboundOptions = (BUILTIN_OUTBOUND_TAGS.toList() + outboundSuggestions).distinct()

    val appPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            packages = ArrayList(AppPickerActivity.getSelectedPackages(result.data))
        }
    }

    fun String.splitList(): List<String>? = nullIfBlank()
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.takeIf { it.isNotEmpty() }

    fun buildPolicy(): AppPolicyItem {
        val policy = initial?.copy() ?: AppPolicyItem()
        policy.apply {
            this.remarks = remarks
            this.enabled = enabled
            this.packages = packages.toList().takeIf { it.isNotEmpty() }
            this.includes = includes.toList().takeIf { it.isNotEmpty() }
            this.domain = domainText.splitList()
            this.ip = ipText.splitList()
            this.port = port.nullIfBlank()
            this.network = network.nullIfBlank()
            this.protocol = protocol.splitList()
            this.outboundTag = outboundTag.trim().ifEmpty { TAG_PROXY }
        }
        return policy
    }

    fun policyName(id: String): String {
        return selectablePolicies.firstOrNull { it.id == id }?.remarks?.takeIf { it.isNotBlank() } ?: id
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.app_policy_edit_title),
                onBackClick = onBackClick,
                actions = {
                    if (position >= 0) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(
                                painterResource(R.drawable.ic_delete_24dp),
                                contentDescription = stringResource(R.string.acc_delete)
                            )
                        }
                    }
                    IconButton(onClick = {
                        val remarksError = remarks.isBlank()
                        isRemarksError = remarksError
                        if (!remarksError) {
                            onSave(buildPolicy())
                        }
                    }) {
                        Icon(
                            painterResource(R.drawable.ic_fab_check),
                            contentDescription = stringResource(R.string.acc_save)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(scrollState)
                .verticalScrollbar(scrollState)
                .padding(vertical = 8.dp)
        ) {
            FormTextField(
                label = stringResource(R.string.sub_setting_remarks),
                value = remarks,
                onValueChange = { remarks = it },
                isError = isRemarksError
            )
            SettingsSwitchItem(
                title = stringResource(R.string.app_policy_enabled),
                summary = stringResource(when {
                    enabled && !ready -> R.string.policy_inactive
                    ready && (enabled || initial?.enabled == true) -> R.string.policy_restart_hint
                    else -> R.string.app_policy_enabled_summary
                }),
                checked = enabled,
                onCheckedChange = { enabled = it }
            )

            Text(
                text = stringResource(R.string.app_policy_apps),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            FormTextField(
                label = stringResource(R.string.app_policy_apps),
                value = packages.joinToString(", "),
                onValueChange = {},
                enabled = false,
                maxLines = 3
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = {
                        appPickerLauncher.launch(
                            AppPickerActivity.createIntent(
                                context = context,
                                selectedPackages = packages,
                                title = appPickerTitle
                            )
                        )
                    },
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_per_apps_24dp),
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(appPickerTitle)
                }
            }
            if (packages.isEmpty()) {
                Text(
                    text = stringResource(R.string.app_policy_all_apps),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            Text(
                text = stringResource(R.string.app_policy_includes),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (includes.isEmpty()) {
                Text(
                    text = stringResource(R.string.app_policy_includes_none),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            } else {
                includes.forEachIndexed { index, id ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${index + 1}. ${policyName(id)}",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            includes = includes.filterNot { it == id }.let { ArrayList(it) }
                        }) {
                            Icon(
                                painterResource(android.R.drawable.ic_menu_close_clear_cancel),
                                contentDescription = stringResource(R.string.acc_delete)
                            )
                        }
                    }
                }
            }
            TextButton(
                onClick = { showIncludeDialog = true },
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Icon(
                    painterResource(R.drawable.ic_add_24dp),
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.app_policy_includes_add))
            }
            Text(
                text = stringResource(R.string.app_policy_nested_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            Text(
                text = stringResource(R.string.app_policy_match),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            FormTextField(
                label = stringResource(R.string.routing_settings_domain),
                placeholder = stringResource(R.string.routing_settings_comma_tip),
                value = domainText,
                onValueChange = { domainText = it }
            )
            FormTextField(
                label = stringResource(R.string.routing_settings_ip),
                placeholder = stringResource(R.string.routing_settings_comma_tip),
                value = ipText,
                onValueChange = { ipText = it }
            )
            FormTextField(
                label = stringResource(R.string.routing_settings_port),
                value = port,
                onValueChange = { port = it }
            )
            FormTextField(
                label = stringResource(R.string.routing_settings_protocol),
                placeholder = stringResource(R.string.routing_settings_protocol_tip),
                value = protocol,
                onValueChange = { protocol = it }
            )
            FormDropdownField(
                label = stringResource(R.string.routing_settings_network),
                value = network,
                options = APP_POLICY_NETWORK_OPTIONS,
                onValueChange = { network = it }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FormDropdownField(
                    label = stringResource(R.string.routing_settings_outbound_tag),
                    placeholder = stringResource(R.string.app_policy_outbound_hint),
                    value = outboundTag,
                    options = outboundOptions,
                    editable = true,
                    onValueChange = { outboundTag = it },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showOutboundDialog = true }) {
                    Icon(
                        painterResource(R.drawable.ic_search_24dp),
                        contentDescription = stringResource(R.string.search_outbound)
                    )
                }
            }

            Spacer(modifier = Modifier.height(36.dp))
            NavigationBarsSpacer()
        }

        if (showDeleteConfirm) {
            DeleteConfirmDialog(
                message = stringResource(R.string.app_policy_delete_confirm),
                itemName = initial?.remarks.orEmpty(),
                onConfirm = onDelete,
                onDismiss = { showDeleteConfirm = false }
            )
        }
        if (showOutboundDialog) {
            ServerSelectListDialog(
                title = stringResource(R.string.routing_settings_outbound_tag),
                options = outboundOptions,
                selectedOption = outboundTag,
                onSelected = { selected ->
                    outboundTag = selected
                    showOutboundDialog = false
                },
                onDismiss = { showOutboundDialog = false }
            )
        }
        if (showIncludeDialog) {
            val available = selectablePolicies.filter { it.id !in includes }
            SelectListDialog(
                title = stringResource(R.string.app_policy_includes_add),
                options = available,
                optionText = { policy ->
                    policy.remarks?.takeIf { it.isNotBlank() } ?: policy.id
                },
                onSelected = { selected ->
                    includes = ArrayList(includes + selected.id)
                    showIncludeDialog = false
                },
                onDismiss = { showIncludeDialog = false }
            )
        }
    }
}
