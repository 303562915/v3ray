package com.v2ray.ang.ui.mobile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.handler.MmkvManager.rememberMmkvString
import com.v2ray.ang.handler.SubscriptionNoticeFilter
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity
import com.v2ray.ang.ui.mobile.compose.AppTopBar
import com.v2ray.ang.ui.mobile.compose.NavigationBarsSpacer
import com.v2ray.ang.ui.mobile.compose.SettingsGroupCard
import com.v2ray.ang.ui.mobile.compose.SettingsGroupDivider
import com.v2ray.ang.ui.mobile.compose.verticalScrollbar

/** List punctuation for the editable text, not copy: the rule layer splits on it too. */
private const val WORD_JOINER = "、"

/** Side padding of a block inside a group card, matching the shared settings rows. */
private val CardPaddingH = 14.dp

/** Vertical padding of a block inside a group card, matching the shared settings rows. */
private val CardPaddingV = 9.dp

/**
 * The notice-filter keywords on their own screen, opened from the advanced settings page.
 *
 * A dialog could not show the built-in table and the editor at once without scrolling inside a
 * half-height box, so this is a second-level page: the explanation, the read-only built-in table,
 * then the user's own keywords. Edits persist as they are typed through [rememberMmkvString]; the
 * raw text is what gets stored, and [SubscriptionNoticeFilter.parseExtraWords] does the splitting,
 * so a stray comma here can never change what the parser sees. Leaving is just back.
 *
 * The on/off switch stays on the advanced page on purpose: one setting, one place to change it.
 */
class NoticeFilterActivity : BaseComponentActivity() {

    @Composable
    override fun ScreenContent() {
        NoticeFilterPage(onBack = { finish() })
    }

    /**
     * The settings row reads its summary back once this page closes; the words themselves are
     * already in MMKV, so a plain [RESULT_OK] is all the caller needs. Overridden rather than done
     * at the toolbar only, so the system back key reports the same result.
     */
    override fun finish() {
        setResult(RESULT_OK)
        super.finish()
    }
}

@Composable
fun NoticeFilterPage(onBack: () -> Unit) {
    val scrollState = rememberScrollState()
    var words by rememberMmkvString(AppConfig.PREF_SUB_NOTICE_FILTER_WORDS, "")
    // Shown normalised so a stored "a,b c" reads as "a、b、c"; only what the user types is written back.
    var draft by remember {
        mutableStateOf(SubscriptionNoticeFilter.parseExtraWords(words).joinToString(WORD_JOINER))
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            AppTopBar(
                title = stringResource(R.string.settings_sub_notice_filter),
                onBackClick = onBack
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
            NoticeSummaryCard()
            BuiltinRulesCard()
            CustomWordsCard(
                draft = draft,
                onDraftChange = { text ->
                    draft = text
                    words = text
                },
                onReset = {
                    draft = ""
                    words = ""
                }
            )
            NavigationBarsSpacer()
        }
    }
}

/** What the filter is for, in the words the settings row already uses. */
@Composable
private fun NoticeSummaryCard() {
    SettingsGroupCard {
        Text(
            text = stringResource(R.string.settings_sub_notice_filter_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CardPaddingH, vertical = CardPaddingV)
        )
    }
}

/**
 * The built-in table, read-only: it is the guard that keeps a working node from being deleted as a
 * notice, so it is shown as it runs rather than left editable.
 */
@Composable
private fun BuiltinRulesCard() {
    val groups = remember { SubscriptionNoticeFilter.builtinKeywordGroups() }
    SettingsGroupCard(title = stringResource(R.string.settings_sub_notice_filter_builtin)) {
        groups.forEachIndexed { index, (groupName, keywords) ->
            if (index > 0) {
                SettingsGroupDivider()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CardPaddingH, vertical = CardPaddingV)
            ) {
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = keywords,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** The user's own keywords: typed, saved on every keystroke, reset back to the built-ins alone. */
@Composable
private fun CustomWordsCard(
    draft: String,
    onDraftChange: (String) -> Unit,
    onReset: () -> Unit
) {
    SettingsGroupCard(title = stringResource(R.string.settings_sub_notice_filter_words)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CardPaddingH, vertical = CardPaddingV)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                label = { Text(stringResource(R.string.settings_sub_notice_filter_words_hint)) },
                singleLine = false,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.settings_sub_notice_filter_words_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onReset) {
                Text(stringResource(R.string.settings_sub_notice_filter_words_reset))
            }
        }
    }
}
