package com.v2ray.ang.ui.mobile.server

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.AppConfig.BUILTIN_OUTBOUND_TAGS
import com.v2ray.ang.AppConfig.TAG_PROXY
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.PolicyGroupCriteria
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.BalancerStrategyType
import com.v2ray.ang.enums.CountryPreset
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.enums.IpQuality
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.extension.toast
import com.v2ray.ang.extension.toastSuccess
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SwitchLog
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.DeleteConfirmDialog
import com.v2ray.ang.ui.mobile.compose.FormDropdownField
import com.v2ray.ang.ui.mobile.compose.FormTextField
import com.v2ray.ang.ui.mobile.compose.FlagIcon
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.ServerSelectListDialog
import com.v2ray.ang.ui.mobile.compose.SettingsSwitchItem

class ServerGroupActivity : BaseComponentActivity() {

    private val editGuid by lazy { intent.getStringExtra("guid").orEmpty() }
    private val isRunning by lazy {
        intent.getBooleanExtra("isRunning", false)
                && editGuid.isNotEmpty()
                && editGuid == MmkvManager.getSelectServer()
    }
    private val subscriptionId by lazy { intent.getStringExtra("subscriptionId") }
    private val subIds = mutableListOf<String>()
    private val subDisplay = mutableListOf<String>()
    private lateinit var fallbackSuggestions: List<String>

    private lateinit var initialRemarks: String
    private lateinit var initialFilter: String
    private lateinit var initialCriteria: String
    private var initialType: Int = 0
    private var initialSubIndex: Int = 0
    private var initialTestOutbounds: Boolean = false
    private lateinit var initialFallbackTag: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val config = MmkvManager.decodeServerConfig(editGuid)
        populateSubscriptionSpinner()
        fallbackSuggestions = (
                BUILTIN_OUTBOUND_TAGS + SettingsManager.getProfileRemarks(
                    excludeConfigTypes = setOf(
                        EConfigType.CUSTOM,
                        EConfigType.CUSTOM_OUTBOUND,
                        EConfigType.POLICYGROUP,
                        EConfigType.PROXYCHAIN,
                    )
                )
                ).filter { it != TAG_PROXY }

        initialRemarks = config?.remarks ?: ""
        initialFilter = config?.policyGroupFilter ?: ""
        initialCriteria = config?.policyGroupCriteria ?: ""
        initialType = config?.policyGroupType?.toIntOrNull()
            ?: MmkvManager.decodeSettingsString(AppConfig.PREF_POLICY_GROUP_DEFAULT_TYPE)
                ?.toIntOrNull()
                ?.takeIf { it in BalancerStrategyType.entries.indices }
            ?: BalancerStrategyType.LEAST_PING.policyGroupTypeIndex
        initialTestOutbounds = config == null || config.policyGroupTestOutbounds != false ||
                !BalancerStrategyType.from(config.policyGroupType).supportsObservatory
        initialFallbackTag = config?.policyGroupFallbackTag.orEmpty()
        initialSubIndex = if (config != null) {
            subIds.indexOf(config.policyGroupSubscriptionId ?: "").let { if (it >= 0) it else 0 }
        } else if (subscriptionId.isNotNullEmpty()) {
            subIds.indexOf(subscriptionId).let { if (it >= 0) it else 0 }
        } else 0
    }

    @Composable
    override fun ScreenContent() {
        ServerGroupScreen(
            editGuid = editGuid,
            isRunning = isRunning,
            subDisplay = subDisplay,
            subIds = subIds,
            initialRemarks = initialRemarks,
            initialFilter = initialFilter,
            initialCriteria = initialCriteria,
            initialType = initialType,
            initialSubIndex = initialSubIndex,
            initialTestOutbounds = initialTestOutbounds,
            initialFallbackTag = initialFallbackTag,
            fallbackSuggestions = fallbackSuggestions,
            onBackClick = { finish() },
            onSave = { remarks, filter, criteria, typeIdx, subIdx, testOutbounds, fallbackTag ->
                saveServer(remarks, filter, criteria, typeIdx, subIdx, testOutbounds, fallbackTag)
            },
            onDelete = { deleteServer() }
        )
    }

    private fun saveServer(
        remarks: String,
        filter: String,
        criteria: String,
        typeIdx: Int,
        subIdx: Int,
        testOutbounds: Boolean,
        fallbackTag: String,
    ): Boolean {
        if (remarks.isBlank()) {
            return false
        }

        val config =
            MmkvManager.decodeServerConfig(editGuid)
                ?: ProfileItem.create(EConfigType.POLICYGROUP)

        config.remarks = remarks.trim()
        config.policyGroupFilter = filter.trim()
        config.policyGroupCriteria = criteria.trim().takeIf { it.isNotEmpty() }
        config.policyGroupType = typeIdx.toString()
        config.policyGroupSubscriptionId =
            subIds.getOrNull(subIdx)
        config.policyGroupTestOutbounds = testOutbounds
        config.policyGroupFallbackTag = fallbackTag.trim().takeIf { it.isNotEmpty() }

        if (
            config.subscriptionId.isEmpty() &&
            !subscriptionId.isNullOrEmpty()
        ) {
            config.subscriptionId = subscriptionId.orEmpty()
        }

        val typeDisplay =
            stringArrayPolicyGroupType()
                .getOrNull(typeIdx)
                .orEmpty()

        config.description = buildString {
            append(typeDisplay)
            append(" - ")
            append(subDisplay.getOrNull(subIdx).orEmpty())
            append(" - ")
            append(config.policyGroupFilter)
            PolicyGroupCriteria.fromJson(config.policyGroupCriteria)?.let { parsed ->
                append(" - ")
                append(parsed.describe())
            }
        }

        val savedGuid = MmkvManager.encodeServerConfig(
            editGuid,
            config
        )

        SwitchLog.strategy(
            "${config.remarks} → $typeDisplay (${BalancerStrategyType.from(config.policyGroupType).policyGroupType})"
        )

        toastSuccess(R.string.toast_success)

        ProfileEditorResult.run {
            finishSaved(
                guid = savedGuid,
                restartService = isRunning
            )
        }

        return true
    }

    private fun deleteServer(): Boolean {
        if (editGuid.isEmpty()) {
            return false
        }

        if (editGuid == MmkvManager.getSelectServer()) {
            toast(R.string.toast_action_not_allowed)
            return false
        }

        MmkvManager.removeServer(editGuid)

        ProfileEditorResult.run {
            finishDeleted(editGuid)
        }

        return true
    }

    private fun populateSubscriptionSpinner() {
        val subs = MmkvManager.decodeSubscriptions()
        subIds.clear()
        subDisplay.clear()
        subDisplay.add(getString(R.string.filter_config_all))
        subIds.add("")
        subs.forEach { sub ->
            val name = when {
                sub.subscription.remarks.isNotBlank() -> sub.subscription.remarks
                else -> sub.guid
            }
            subDisplay.add(name)
            subIds.add(sub.guid)
        }
    }

    private fun stringArrayPolicyGroupType(): Array<String> =
        resources.getStringArray(R.array.policy_group_type)
}

@Composable
fun ServerGroupScreen(
    editGuid: String,
    isRunning: Boolean,
    subDisplay: List<String>,
    subIds: List<String>,
    initialRemarks: String,
    initialFilter: String,
    initialCriteria: String,
    initialType: Int,
    initialSubIndex: Int,
    initialTestOutbounds: Boolean,
    initialFallbackTag: String,
    fallbackSuggestions: List<String>,
    onBackClick: () -> Unit,
    onSave: (String, String, String, Int, Int, Boolean, String) -> Boolean,
    onDelete: () -> Unit
) {
    val typeEntries = stringArrayResource(R.array.policy_group_type).toList()
    val mbpsEntries = stringArrayResource(R.array.policy_group_mbps_entries).toList()
    val mbpsValues = stringArrayResource(R.array.policy_group_mbps_values).map { it.toIntOrNull() ?: 0 }
    val delayEntries = stringArrayResource(R.array.policy_group_delay_entries).toList()
    val delayValues = stringArrayResource(R.array.policy_group_delay_values).map { it.toIntOrNull() ?: 0 }
    val lineTypeLabels = stringArrayResource(R.array.line_type_entries).toList()

    var remarks by rememberSaveable { mutableStateOf(initialRemarks) }
    var isRemarksError by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var criteriaJson by rememberSaveable { mutableStateOf(initialCriteria) }
    var typeValue by rememberSaveable { mutableStateOf(typeEntries.getOrNull(initialType).orEmpty()) }
    var subValue by rememberSaveable { mutableStateOf(subDisplay.getOrNull(initialSubIndex).orEmpty()) }
    var testOutbounds by rememberSaveable { mutableStateOf(initialTestOutbounds) }
    var fallbackTag by rememberSaveable { mutableStateOf(initialFallbackTag) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showFallbackDialog by rememberSaveable { mutableStateOf(false) }
    val showDelete = editGuid.isNotEmpty() && !isRunning
    val selectedType = typeEntries.indexOf(typeValue).coerceAtLeast(0).toString()
    val supportsObservatory = BalancerStrategyType.from(selectedType).supportsObservatory

    // The criteria lives in one string so a rotation keeps it without a custom saver.
    val criteria = PolicyGroupCriteria.fromJson(criteriaJson) ?: PolicyGroupCriteria()
    fun updateCriteria(block: (PolicyGroupCriteria) -> PolicyGroupCriteria) {
        val next = block(criteria)
        criteriaJson = if (next.isEmpty()) "" else next.toJson()
    }
    val selectedMbpsIndex = mbpsValues.indexOf(criteria.minMbps).coerceAtLeast(0)
    val selectedDelayIndex = delayValues.indexOf(criteria.maxDelayMs).coerceAtLeast(0)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = EConfigType.POLICYGROUP.toString(),
                onBackClick = onBackClick,
                actions = {
                    if (showDelete) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(painterResource(R.drawable.ic_delete_24dp), contentDescription = stringResource(R.string.acc_delete))
                        }
                    }
                    IconButton(onClick = {
                        val remarksErr = remarks.isBlank()
                        isRemarksError = remarksErr

                        val hasError = remarksErr
                        if (!hasError) {
                            val typeIdx = typeEntries.indexOf(typeValue).coerceAtLeast(0)
                            val subIdx = subDisplay.indexOf(subValue).coerceAtLeast(0)
                            onSave(remarks, filter, criteriaJson, typeIdx, subIdx, testOutbounds, fallbackTag)
                        }
                    }) {
                        Icon(painterResource(R.drawable.ic_fab_check), contentDescription = stringResource(R.string.acc_save))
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
                .padding(vertical = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            FormTextField(
                label = stringResource(R.string.server_lab_remarks),
                value = remarks,
                onValueChange = { remarks = it },
                isError = isRemarksError
            )
            FormDropdownField(
                label = stringResource(R.string.title_policy_group_type),
                value = typeValue,
                options = typeEntries,
                onValueChange = { typeValue = it }
            )
            FormDropdownField(
                label = stringResource(R.string.title_policy_group_subscription_id),
                value = subValue,
                options = subDisplay,
                onValueChange = { subValue = it }
            )
            FormTextField(stringResource(R.string.title_policy_group_subscription_filter), filter, { filter = it })
            // What the conditions can actually see right now: bandwidth and line type come only
            // from the probe, so a group asking for ">= 20 Mbit/s" has to say how many of its
            // candidates were ever probed — otherwise an empty group looks like a bug. The rows
            // below reuse the numbers the node page already stores per GUID; nothing is measured
            // here, it is the same shared record.
            val criteriaStats = remember(subValue, filter, criteria) {
                val selectedSubId = subIds.getOrNull(subDisplay.indexOf(subValue)).orEmpty()
                val all = MmkvManager.decodeAllServerList().mapNotNull { guid ->
                    MmkvManager.decodeServerConfig(guid)?.let { guid to it }
                }
                val regex = filter.takeIf { it.isNotBlank() }
                    ?.let { runCatching { Regex(it) }.getOrNull() }
                val candidates = all.filter { (_, profile) ->
                    (selectedSubId.isBlank() || profile.subscriptionId == selectedSubId) &&
                        (regex == null || regex.containsMatchIn(profile.remarks))
                }
                val probes = candidates.associate { (guid, _) -> guid to MmkvManager.decodeServerProbe(guid) }
                val matched = if (criteria.isEmpty()) {
                    candidates.size
                } else {
                    candidates.count { (guid, profile) ->
                        criteria.matches(
                            remarks = profile.remarks,
                            probe = probes[guid],
                            delayMillis = MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis ?: 0L,
                        )
                    }
                }
                val rows = candidates.map { (guid, profile) ->
                    val probe = probes[guid]
                    PolicyMemberRow(
                        remarks = profile.remarks,
                        delayMillis = probe?.delayMillis?.takeIf { it > 0L }
                            ?: MmkvManager.decodeServerAffiliationInfo(guid)?.testDelayMillis
                                ?.takeIf { it > 0L }
                            ?: 0L,
                        downMbps = probe?.downMbps ?: 0.0,
                    )
                }.sortedWith(compareBy({ it.downMbps <= 0.0 }, { it.delayMillis.takeIf { d -> d > 0L } ?: Long.MAX_VALUE }))
                PolicyCriteriaStats(
                    candidates = candidates.size,
                    probed = probes.values.count { it != null },
                    matched = matched,
                    rows = rows,
                )
            }
            Text(
                text = stringResource(
                    R.string.policy_group_criteria_stats,
                    criteriaStats.probed,
                    criteriaStats.candidates,
                    criteriaStats.matched,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 2.dp)
            )
            val memberNoData = stringResource(R.string.policy_group_member_no_data)
            criteriaStats.rows.take(POLICY_MEMBER_ROWS).forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = row.remarks,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (row.delayMillis > 0L) {
                            stringResource(R.string.server_test_delay_value, row.delayMillis)
                        } else {
                            memberNoData
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (row.downMbps > 0.0) {
                            stringResource(R.string.server_probe_speed_value, row.downMbps / 8.0)
                        } else {
                            memberNoData
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            PolicyGroupCriteriaSection(
                criteria = criteria,
                lineTypeLabels = lineTypeLabels,
                mbpsEntries = mbpsEntries,
                selectedMbpsIndex = selectedMbpsIndex,
                delayEntries = delayEntries,
                selectedDelayIndex = selectedDelayIndex,
                onToggleLineType = { name ->
                    updateCriteria { current -> current.copy(lineTypes = current.lineTypes.toggled(name)) }
                },
                onToggleCountry = { name ->
                    updateCriteria { current -> current.copy(countries = current.countries.toggled(name)) }
                },
                onSelectMbps = { index ->
                    updateCriteria { it.copy(minMbps = mbpsValues.getOrElse(index) { 0 }) }
                },
                onSelectDelay = { index ->
                    updateCriteria { it.copy(maxDelayMs = delayValues.getOrElse(index) { 0 }) }
                },
                onApplyTemplate = { template ->
                    updateCriteria { template.applyTo(it) }
                },
            )
            if (supportsObservatory) {
                SettingsSwitchItem(
                    title = stringResource(R.string.title_policy_group_test_outbounds),
                    checked = testOutbounds,
                    onCheckedChange = { testOutbounds = it }
                )
                if (testOutbounds) {
                    // What "it did not switch" actually means: the probe decides health on a
                    // schedule, and Xray only picks the next node for *new* connections.
                    val probeInterval = remember {
                        MmkvManager.decodeSettingsString(
                            AppConfig.PREF_OBSERVATORY_LEAST_PING_INTERVAL
                        )?.takeIf { it.isNotBlank() } ?: AppConfig.OBSERVATORY_LEAST_PING_INTERVAL
                    }
                    Text(
                        text = stringResource(R.string.policy_group_probe_interval_hint, probeInterval),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    val fallbackLabel = stringResource(R.string.title_policy_group_fallback)
                    val fallbackDisplay = fallbackTag.ifBlank { stringResource(R.string.server_proxy_chain_member_unselected) }
                    Text(
                        text = fallbackLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .semantics {
                                    contentDescription = fallbackLabel
                                    stateDescription = fallbackDisplay
                                }
                                .clickable(role = Role.Button) { showFallbackDialog = true },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ) {
                            Text(
                                text = fallbackDisplay,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (fallbackTag.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (fallbackTag.isBlank()) FontWeight.Normal else FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clearAndSetSemantics {}
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        IconButton(onClick = { fallbackTag = "" }) {
                            Icon(
                                painterResource(R.drawable.ic_delete_24dp),
                                contentDescription = "${stringResource(R.string.logcat_clear)}, $fallbackLabel"
                            )
                        }
                    }
                }
                NavigationBarsSpacer()
            }
        }
    }

    if (showDeleteConfirm) {
        DeleteConfirmDialog(
            message = stringResource(R.string.confirm_delete_policy_group),
            itemName = initialRemarks,
            onConfirm = onDelete,
            onDismiss = { showDeleteConfirm = false }
        )
    }
    if (showFallbackDialog && supportsObservatory && testOutbounds) {
        ServerSelectListDialog(
            title = stringResource(R.string.title_policy_group_fallback),
            options = fallbackSuggestions,
            selectedOption = fallbackTag,
            onSelected = {
                fallbackTag = it
                showFallbackDialog = false
            },
            onDismiss = { showFallbackDialog = false }
        )
    }
}

/** Chip order of the line-type row; the stored value is the [IpQuality] name. */
private val LINE_TYPE_CRITERIA = listOf(
    IpQuality.Residential,
    IpQuality.Datacenter,
    IpQuality.Mobile,
    IpQuality.Proxy,
)

/**
 * One-tap combinations of the conditions, mirroring what the groups are actually used for: a
 * streaming group needs throughput and nothing else, a "residential only" group needs the line
 * type that some services demand, and a gaming group cares about delay above all.
 */
private enum class PolicyGroupTemplate(@StringRes val labelRes: Int) {
    Streaming(R.string.policy_group_template_streaming),
    Residential(R.string.policy_group_template_residential),
    Gaming(R.string.policy_group_template_gaming),
    ;

    fun applyTo(criteria: PolicyGroupCriteria): PolicyGroupCriteria = when (this) {
        Streaming -> criteria.copy(minMbps = 20, maxDelayMs = 0)
        Residential -> criteria.copy(
            lineTypes = listOf(IpQuality.Residential.name),
            minMbps = 5,
            maxDelayMs = 0,
        )

        Gaming -> criteria.copy(maxDelayMs = 100)
    }
}

private fun List<String>.toggled(value: String): List<String> =
    if (contains(value)) filterNot { it == value } else this + value

/**
 * The probe conditions of a policy group.
 *
 * A condition only ever selects nodes that were probed: the section therefore says so, and leaves
 * the remarks regex above as the way to filter nodes nobody has measured.
 */
@Composable
private fun PolicyGroupCriteriaSection(
    criteria: PolicyGroupCriteria,
    lineTypeLabels: List<String>,
    mbpsEntries: List<String>,
    selectedMbpsIndex: Int,
    delayEntries: List<String>,
    selectedDelayIndex: Int,
    onToggleLineType: (String) -> Unit,
    onToggleCountry: (String) -> Unit,
    onSelectMbps: (Int) -> Unit,
    onSelectDelay: (Int) -> Unit,
    onApplyTemplate: (PolicyGroupTemplate) -> Unit,
) {
    val titleStyle = MaterialTheme.typography.titleSmall
    val summaryStyle = MaterialTheme.typography.bodySmall
    val summaryColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(stringResource(R.string.title_policy_group_criteria), style = titleStyle)
        Text(
            stringResource(R.string.summary_policy_group_criteria),
            style = summaryStyle,
            color = summaryColor
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PolicyGroupTemplate.entries.forEach { template ->
                TextButton(onClick = { onApplyTemplate(template) }) {
                    Text(stringResource(template.labelRes))
                }
            }
        }

        Text(stringResource(R.string.title_policy_group_line_types), style = titleStyle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LINE_TYPE_CRITERIA.forEachIndexed { index, quality ->
                FilterChip(
                    selected = criteria.lineTypes.contains(quality.name),
                    onClick = { onToggleLineType(quality.name) },
                    label = { Text(lineTypeLabels.getOrElse(index) { quality.name }) }
                )
            }
        }

        FormDropdownField(
            label = stringResource(R.string.title_policy_group_min_mbps),
            value = mbpsEntries.getOrElse(selectedMbpsIndex) { mbpsEntries.firstOrNull().orEmpty() },
            options = mbpsEntries,
            onValueChange = { label -> onSelectMbps(mbpsEntries.indexOf(label).coerceAtLeast(0)) }
        )
        FormDropdownField(
            label = stringResource(R.string.title_policy_group_max_delay),
            value = delayEntries.getOrElse(selectedDelayIndex) { delayEntries.firstOrNull().orEmpty() },
            options = delayEntries,
            onValueChange = { label -> onSelectDelay(delayEntries.indexOf(label).coerceAtLeast(0)) }
        )

        Text(stringResource(R.string.title_policy_group_countries), style = titleStyle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CountryPreset.entries.forEach { preset ->
                FilterChip(
                    selected = criteria.countries.contains(preset.name),
                    onClick = { onToggleCountry(preset.name) },
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FlagIcon(
                                code = preset.isoCode,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(preset.labelRes))
                        }
                    }
                )
            }
        }
    }
}

/** One candidate row of the policy group editor: the numbers already stored for it. */
private data class PolicyMemberRow(
    val remarks: String,
    val delayMillis: Long,
    val downMbps: Double,
)

/** The editor's coverage summary plus the rows it lists. */
private data class PolicyCriteriaStats(
    val candidates: Int,
    val probed: Int,
    val matched: Int,
    val rows: List<PolicyMemberRow>,
)

/** How many candidate rows the editor lists before the section gets too tall to scan. */
private const val POLICY_MEMBER_ROWS = 20
