package com.v2ray.ang.ui.mobile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NodeFilter
import com.v2ray.ang.handler.NodeFilterRule
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer

/**
 * One node-filter rule on its own screen, reached from [NodeFilterActivity] and from its add button.
 *
 * A rule is identified by its label, so the label arrives as an intent extra and nothing else is
 * passed: a new rule is simply the page without it. The label stays editable, which is why saving
 * checks the label against the other rules before it writes anything. Validation happens in place —
 * a blank name, a name another rule already uses, or a pattern that does not compile keeps the page
 * open with the reason under the field.
 *
 * Saving appends a new rule or replaces the one whose label this page opened with; deleting removes
 * that one and closes. Both leave through [onClose], and the caller re-reads storage on the way
 * back, so nothing here has to report what changed.
 */
class NodeFilterRuleActivity : BaseComponentActivity() {
    companion object {
        /** Label of the rule being edited; absent when the page composes a new rule. */
        const val EXTRA_LABEL = "label"
    }

    @Composable
    override fun ScreenContent() {
        val editingLabel = remember { intent.getStringExtra(EXTRA_LABEL) }
        NodeFilterRuleScreen(editingLabel = editingLabel, onClose = { finish() })
    }

    /** The list page re-reads storage on return; a result code keeps that pattern honest. */
    override fun finish() {
        setResult(RESULT_OK)
        super.finish()
    }
}

@Composable
fun NodeFilterRuleScreen(editingLabel: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    // Read once: the page owns the snapshot it edits, and saving writes the whole list back.
    val rules = remember { MmkvManager.readNodeFilterRules() }
    val edited = remember(editingLabel) { rules.firstOrNull { it.label == editingLabel } }

    var label by rememberSaveable(editingLabel) { mutableStateOf(edited?.label.orEmpty()) }
    var pattern by rememberSaveable(editingLabel) { mutableStateOf(edited?.pattern.orEmpty()) }
    // Empty rather than null so the state stays a plain saveable String across a rotation.
    var labelError by rememberSaveable(editingLabel) { mutableStateOf("") }
    var patternError by rememberSaveable(editingLabel) { mutableStateOf("") }

    fun save() {
        val newLabel = label.trim()
        val newPattern = pattern.trim()
        val duplicate = rules.any { it.label == newLabel && it.label != editingLabel }
        val compileError = NodeFilter.compileError(newPattern)

        labelError = when {
            newLabel.isEmpty() ->
                context.getString(R.string.settings_node_filter_rule_label_empty)

            duplicate ->
                context.getString(R.string.settings_node_filter_rule_label_duplicate)

            else -> ""
        }
        patternError = compileError
            ?.let { context.getString(R.string.settings_node_filter_rule_invalid, it) }
            .orEmpty()
        if (labelError.isNotEmpty() || patternError.isNotEmpty()) return

        val updated = if (editingLabel == null) {
            rules + NodeFilterRule(label = newLabel, pattern = newPattern)
        } else {
            rules.map {
                if (it.label == editingLabel) {
                    it.copy(label = newLabel, pattern = newPattern)
                } else {
                    it
                }
            }
        }
        MmkvManager.saveNodeFilterRules(updated)
        onClose()
    }

    fun delete() {
        val target = editingLabel ?: return
        MmkvManager.saveNodeFilterRules(rules.filterNot { it.label == target })
        onClose()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(
                    if (editingLabel == null) {
                        R.string.settings_node_filter_add
                    } else {
                        R.string.settings_node_filter_rules
                    }
                ),
                onBackClick = onClose,
                actions = {
                    if (editingLabel != null) {
                        IconButton(onClick = { delete() }) {
                            Icon(
                                painterResource(R.drawable.ic_delete_24dp),
                                contentDescription = stringResource(R.string.settings_node_filter_delete)
                            )
                        }
                    }
                    IconButton(onClick = { save() }) {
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
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            OutlinedTextField(
                value = label,
                onValueChange = {
                    label = it
                    labelError = ""
                },
                label = { Text(stringResource(R.string.settings_node_filter_rule_label)) },
                singleLine = true,
                isError = labelError.isNotEmpty(),
                supportingText = labelError.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                colors = ruleFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
            OutlinedTextField(
                value = pattern,
                onValueChange = {
                    pattern = it
                    patternError = ""
                },
                label = { Text(stringResource(R.string.settings_node_filter_rule_regex)) },
                placeholder = { Text(stringResource(R.string.settings_node_filter_rule_regex_hint)) },
                singleLine = true,
                isError = patternError.isNotEmpty(),
                supportingText = patternError.takeIf { it.isNotEmpty() }?.let { { Text(it) } },
                colors = ruleFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
            NavigationBarsSpacer()
        }
    }
}

/** Field colours shared with the other forms of the app: no fill, accent cursor and selection. */
@Composable
private fun ruleFieldColors(): TextFieldColors {
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        cursorColor = MaterialTheme.colorScheme.secondary,
        selectionColors = TextSelectionColors(
            handleColor = MaterialTheme.colorScheme.secondary,
            backgroundColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
        )
    )
}
