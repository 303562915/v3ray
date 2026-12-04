package com.v2ray.ang.ui.mobile

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.MmkvManager.rememberNodeFilterRules
import com.v2ray.ang.handler.NodeFilter
import com.v2ray.ang.handler.NodeFilterRule
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsBottomPadding
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsGroupDivider
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar

/** Horizontal padding inside a rule row, matching the shared settings rows. */
private val RuleRowPaddingH = 14.dp

/** Vertical padding inside a rule row, matching the shared settings rows. */
private val RuleRowPaddingV = 9.dp

/** Shortest a rule row gets, so a tap target still feels like one. */
private val RuleRowMinHeight = 44.dp

/** Gap between the rule text and its switch. */
private val RuleTrailingGap = 8.dp

/** A switch is drawn at this fraction of its Material size, as the shared settings rows do. */
private const val SWITCH_SCALE = 0.78f

/** Room left under the last rule so the add button never covers it. */
private val FabClearance = 72.dp

/**
 * The node-filter rules on their own screen, opened from the advanced settings page.
 *
 * The list is the whole setting: each row is one label + regular expression, the switch on the row
 * turns that one rule off without deleting it, and tapping the row opens the rule editor. Adding
 * is the FAB, resetting to the built-in table is the action in the toolbar. Leaving is just back.
 *
 * The list is re-read from storage whenever the editor returns, because this activity survives
 * being covered: the composition is not rebuilt, so nothing else would pick up the edit.
 */
class NodeFilterActivity : BaseComponentActivity() {

    @Composable
    override fun ScreenContent() {
        NodeFilterScreen(onBack = { finish() })
    }

    /**
     * The settings row reads its count back once this page closes, so the caller only needs a
     * result code. Overridden rather than done at the toolbar alone, so the system back key reports
     * the same result.
     */
    override fun finish() {
        setResult(RESULT_OK)
        super.finish()
    }
}

@Composable
fun NodeFilterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val rulesState = rememberNodeFilterRules()

    fun refresh() {
        rulesState.value = MmkvManager.readNodeFilterRules()
    }

    val ruleEditorLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { refresh() }

    fun openEditor(label: String?) {
        ruleEditorLauncher.launch(
            Intent(context, NodeFilterRuleActivity::class.java).apply {
                if (label != null) putExtra(NodeFilterRuleActivity.EXTRA_LABEL, label)
            }
        )
    }

    val listState = rememberLazyListState()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.settings_node_filter),
                onBackClick = onBack,
                actions = {
                    TextButton(
                        onClick = {
                            MmkvManager.saveNodeFilterRules(NodeFilter.defaultRules())
                            refresh()
                        }
                    ) {
                        Text(stringResource(R.string.settings_node_filter_reset))
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { openEditor(null) },
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(
                    painterResource(R.drawable.ic_add_24dp),
                    contentDescription = stringResource(R.string.settings_node_filter_add)
                )
            }
        }
    ) { innerPadding ->
        val rules = rulesState.value
        if (rules.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.settings_node_filter_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScrollbar(listState),
                contentPadding = NavigationBarsBottomPadding()
            ) {
                item {
                    SettingsGroupCard {
                        rules.forEachIndexed { index, rule ->
                            NodeFilterRuleRow(
                                rule = rule,
                                onEdit = { openEditor(rule.label) },
                                onToggle = {
                                    MmkvManager.saveNodeFilterRules(
                                        rules.map {
                                            if (it.label == rule.label) {
                                                it.copy(enabled = !it.enabled)
                                            } else {
                                                it
                                            }
                                        }
                                    )
                                    refresh()
                                },
                                divider = index < rules.lastIndex
                            )
                        }
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(FabClearance))
                }
            }
        }
    }
}

/**
 * One rule: its label, its regular expression underneath, and the switch that turns it off.
 *
 * This is not `SettingsSwitchItem` on purpose — that row is one toggle over its whole width, which
 * would take away the tap that opens the editor. Here the row opens the editor and only the switch
 * flips the rule; the geometry and the switch drawing follow the shared settings row so the two
 * lists look the same.
 */
@Composable
private fun NodeFilterRuleRow(
    rule: NodeFilterRule,
    onEdit: () -> Unit,
    onToggle: () -> Unit,
    divider: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RuleRowMinHeight)
            .clickable(onClick = onEdit)
            .padding(horizontal = RuleRowPaddingH, vertical = RuleRowPaddingV),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rule.label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = rule.pattern,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(RuleTrailingGap))
        Box(
            modifier = Modifier.size(width = 41.dp, height = 26.dp),
            contentAlignment = Alignment.Center
        ) {
            Switch(
                checked = rule.enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier
                    .wrapContentSize(unbounded = true)
                    .scale(SWITCH_SCALE),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                    checkedTrackColor = MaterialTheme.colorScheme.secondary
                )
            )
        }
    }
    if (divider) SettingsGroupDivider()
}
