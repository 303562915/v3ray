package com.v2ray.ang.ui.mobile.compose

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R

// Geometry of the settings lists, taken from the workspace's unicanta project
// (`ui/component/SettingsItem.kt`): narrow rows that sit inside a rounded card, small leading
// glyphs and smaller trailing controls, so a page fits in far fewer scrolls than a stock
// Material list.

/** Side inset of a group card from the screen edge. */
private val GroupInset = 17.dp

/** Corner radius of a group card. */
private val GroupCorner = 18.dp

/** Horizontal padding inside a row. */
private val RowPaddingH = 15.dp

/** Vertical padding inside a row. */
private val RowPaddingV = 9.dp

/** Shortest a row gets, so a tap target still feels like one. */
private val RowMinHeight = 44.dp

/** Leading glyph size. */
private val LeadingIcon = 19.dp

/** Gap between the leading glyph and the text. */
private val LeadingGap = 11.dp

/** Gap between the text and the trailing control. */
private val TrailingGap = 8.dp

/** Size of a trailing chevron. */
private val TrailingIcon = 18.dp

/** A switch is drawn at this fraction of its Material size. */
private const val SWITCH_SCALE = 0.78f

/**
 * Width cap on the current value printed at the end of a row.
 *
 * Taken from the reference settings list, which stops the value button from growing so a long
 * value never pushes the title out of view; widened here because two of the values are repository
 * paths that a 160dp single line would cut in half.
 */
private val ValueMaxWidth = 200.dp

/** Gap between a row's value and the glyph that says the value can be picked. */
private val ValuePickerGap = 2.dp

/** Size of that glyph. */
private val ValuePickerIcon = 16.dp

/** Opacity of disabled rows. */
private const val DISABLED_ALPHA = 0.4f

/** Thickness of the hairline between two rows. */
private val DividerThickness = 0.6.dp

/** The hairline is the outline tinted down, so it stays a hairline in both themes. */
private const val DIVIDER_ALPHA = 0.45f

/**
 * The label over a group of rows: small, quiet, and aligned with the row text below it.
 *
 * [topPadding] is the gap above the label. A group stacked under other content needs it; the
 * first group on a page can pass 0.
 */
@Composable
fun PreferenceGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    topPadding: Dp = 12.dp
) {
    Text(
        text = title,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = GroupInset + RowPaddingH,
                end = GroupInset + RowPaddingH,
                top = topPadding,
                bottom = 5.dp
            )
    )
}

/**
 * A settings group: its label, then the rows inside one rounded card.
 *
 * Rows draw their own hairline with their `divider` flag, so a card never needs a divider under
 * its last row. Callers that still spell the hairline out with [SettingsGroupDivider] keep
 * working unchanged.
 *
 * [modifier] applies to the whole group — the label and the card together, not to the card alone;
 * no caller needs the finer control yet, and guessing which one was meant would be worse than
 * saying it.
 */
@Composable
fun SettingsGroupCard(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            PreferenceGroupHeader(title = title)
        }
        val shape = RoundedCornerShape(GroupCorner)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = GroupInset)
                .flClashCardShadow(GroupCorner, subtle = true)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
                            MaterialTheme.colorScheme.surfaceContainerLow
                        )
                    ),
                    shape = shape
                )
                .border(
                    width = 0.7.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    shape = shape
                ),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            content = content
        )
    }
}

/**
 * Hairline between two rows of the same card, inset by the row's own side padding.
 *
 * Rows can draw this themselves through their `divider` flag; this stays public because pages
 * also place a hairline under content that is not a row (a theme preview, a swatch strip).
 */
@Composable
fun SettingsGroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = RowPaddingH),
        thickness = DividerThickness,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA)
    )
}

/**
 * The note under a group card: the one thing the rows above cannot say for themselves.
 *
 * The reference settings pages end a section with such a line rather than a tooltip, so a
 * consequence (a restart, a warning) is read before the row is tapped instead of after.
 */
@Composable
fun PreferenceGroupFooter(
    text: String,
    modifier: Modifier = Modifier,
    topPadding: Dp = 6.dp
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = GroupInset + RowPaddingH,
                end = GroupInset + RowPaddingH,
                top = topPadding,
                bottom = 2.dp
            )
    )
}

@Composable
fun CollapsiblePreferenceGroupHeader(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onExpandedChange(!expanded) }
            .padding(start = GroupInset + RowPaddingH, end = GroupInset + RowPaddingH, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painter = painterResource(R.drawable.ic_expand_more_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(TrailingIcon)
                .rotate(if (expanded) 180f else 0f)
        )
    }
}

/**
 * One settings row: optional leading [icon], [title] and [description], and an optional
 * [trailing] control. Clickable when [onClick] is given; a disabled row is drawn faded.
 *
 * [divider] draws the hairline under the row — leave it off for a group's last row, and off
 * everywhere the caller still spells the hairline out itself.
 */
@Composable
private fun SettingsItemRow(
    icon: Painter?,
    glyph: FlGlyph? = null,
    title: String,
    description: String?,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    divider: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else DISABLED_ALPHA)
                .then(
                    when {
                        onClick != null && onLongClick != null -> Modifier.combinedClickable(
                            enabled = enabled,
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                        onClick != null -> Modifier.clickable(enabled = enabled, onClick = onClick)
                        else -> Modifier
                    }
                )
                .heightIn(min = RowMinHeight)
                .padding(horizontal = RowPaddingH, vertical = RowPaddingV),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (glyph != null) {
                FlGlyphIcon(
                    glyph = glyph,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(LeadingIcon)
                )
                Spacer(modifier = Modifier.width(LeadingGap))
            } else if (icon != null) {
                Icon(
                    painter = icon,
                    contentDescription = null,
                    modifier = Modifier.size(LeadingIcon),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(LeadingGap))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!description.isNullOrEmpty()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                Spacer(modifier = Modifier.width(TrailingGap))
                Box(contentAlignment = Alignment.CenterEnd) { trailing() }
            }
        }
        if (divider) SettingsGroupDivider()
    }
}

/**
 * The switch every settings row draws: one size, one set of colours.
 *
 * It is decorative — the row around it is the one toggle — so it never takes a tap of its own.
 */
@Composable
private fun SettingsSwitch(checked: Boolean, enabled: Boolean) {
    val transition by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "settingsSwitchTransition"
    )
    val checkedTint = MaterialTheme.colorScheme.secondary
    val checkedThumb = MaterialTheme.colorScheme.onSecondary
    val trackColor = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.surfaceContainerHighest,
        checkedTint,
        transition
    )
    val thumbColor = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.outline,
        checkedThumb,
        transition
    )
    // Keep the 52×32 dp touch target; only the thumb/track drawing animates.
    Box(
        modifier = Modifier.size(width = 41.dp, height = 26.dp),
        contentAlignment = Alignment.Center
    ) {
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            modifier = Modifier
                .wrapContentSize(unbounded = true)
                .scale(SWITCH_SCALE),
            colors = SwitchDefaults.colors(
                checkedThumbColor = thumbColor,
                checkedTrackColor = trackColor,
                uncheckedThumbColor = thumbColor,
                uncheckedTrackColor = trackColor
            )
        )
    }
}

@Composable
fun SettingsEditItem(
    icon: Painter? = null,
    title: String,
    value: String,
    onValueChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isPassword: Boolean = false,
    keyboardNumber: Boolean = false,
    divider: Boolean = false
) {
    var showDialog by remember { mutableStateOf(false) }
    val description = if (isPassword) {
        if (value.isEmpty()) null else "******"
    } else {
        value.ifEmpty { null }
    }

    SettingsItemRow(
        icon = icon,
        title = title,
        description = description,
        enabled = enabled,
        onClick = if (enabled) {
            { showDialog = true }
        } else null,
        modifier = modifier,
        divider = divider
    )

    if (showDialog) {
        var text by remember { mutableStateOf(value) }
        InputDialog(
            title = title,
            fields = listOf(
                InputField(
                    label = title,
                    value = text,
                    visualTransformation = VisualTransformation.None
                )
            ),
            onFieldChange = { _, v -> text = v },
            confirmText = stringResource(R.string.action_ok),
            dismissText = stringResource(R.string.action_cancel),
            onConfirm = { showDialog = false; onValueChanged(text) },
            onDismiss = { showDialog = false }
        )
    }
}

/**
 * The value a pickable row currently holds, printed at the end of the row.
 *
 * It sits where the reference list puts its options value — after the title, in the quiet text
 * colour, capped in width — so the row reads as "name … value ⌄" instead of burying the value in
 * the subtitle, which is where a toggle keeps its explanation.
 */
@Composable
private fun SettingsValueText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
        modifier = Modifier.widthIn(max = ValueMaxWidth)
    )
}

@Composable
fun SettingsListItem(
    icon: Painter? = null,
    title: String,
    entries: List<String>,
    values: List<String>,
    selectedValue: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    divider: Boolean = false,
    optionSummaries: List<String>? = null
) {
    var showDialog by remember { mutableStateOf(false) }
    val options = entries.zip(values)
    val selectedOption = options.find { it.second == selectedValue } ?: options.firstOrNull()
    val summary = selectedOption?.first.orEmpty()

    SettingsItemRow(
        icon = icon,
        title = title,
        description = null,
        enabled = enabled,
        onClick = if (enabled) {
            { showDialog = true }
        } else null,
        modifier = modifier,
        divider = divider,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (summary.isNotEmpty()) {
                    SettingsValueText(summary)
                    Spacer(modifier = Modifier.width(ValuePickerGap))
                }
                Icon(
                    painter = painterResource(R.drawable.ic_expand_more_24dp),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(ValuePickerIcon)
                )
            }
        }
    )

    if (showDialog) {
        SelectListDialog(
            title = title,
            options = options,
            optionText = { it.first },
            selectedOption = selectedOption,
            onSelected = { option ->
                showDialog = false
                onSelected(option.second)
            },
            onDismiss = { showDialog = false },
            showRadio = true,
            optionSummary = optionSummaries?.let { summaries ->
                { option: Pair<String, String> ->
                    summaries.getOrNull(values.indexOf(option.second)).orEmpty()
                }
            }
        )
    }
}

@Composable
fun SettingsMenuItem(
    icon: Painter? = null,
    glyph: FlGlyph? = null,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** Shows a right chevron, marking the row as an entry to another screen. */
    showChevron: Boolean = false,
    /** Shows a small error-coloured dot at the row's end, for a state that still needs attention. */
    trailingDot: Boolean = false,
    divider: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    SettingsItemRow(
        icon = icon,
        glyph = glyph,
        title = title,
        description = subtitle,
        enabled = true,
        onClick = onClick,
        modifier = modifier,
        divider = divider,
        onLongClick = onLongClick,
        trailing = when {
            showChevron -> {
                {
                    Icon(
                        painter = painterResource(R.drawable.ic_expand_more_24dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(TrailingIcon)
                            .rotate(-90f)
                    )
                }
            }
            trailingDot -> {
                {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(MaterialTheme.colorScheme.error, CircleShape)
                    )
                }
            }
            else -> null
        }
    )
}

/**
 * A settings row with a switch. The whole row is the toggle, the way a touch target and a
 * screen reader both expect; the switch itself is only the picture of the state.
 */
@Composable
fun SettingsSwitchItem(
    icon: Painter? = null,
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    divider: Boolean = false
) {
    SettingsItemRow(
        icon = icon,
        title = title,
        description = summary,
        enabled = enabled,
        onClick = null,
        // A remote's d-pad focuses the row, and the editor focus keeps that focus across a
        // rebuild; both ride on the row because the row is the one toggle.
        modifier = modifier
            .then(LocalEditorFocus.current?.target() ?: Modifier)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            ),
        divider = divider,
        trailing = { SettingsSwitch(checked = checked, enabled = enabled) }
    )
}

/**
 * 一行里并排两个窄项（各占一半），给两个都只需一句标题的开关 / 选择用。参考 unicanta 关于页把
 * 「自动下载更新 + 安装前确认」并排的做法：一整行只放一个开关太费高度。
 *
 * 放在 [SettingsGroupCard] 里用：两半不带自己的底色（卡片已经给了），中间留一条缝；[divider]
 * 画这一行与下一行之间的发丝线。
 */
@Composable
fun ColumnScope.SettingsPairRow(
    divider: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RowMinHeight)
            .padding(horizontal = RowPaddingH, vertical = RowPaddingV),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
    if (divider) SettingsGroupDivider()
}

/**
 * [SettingsPairRow] 里的一半：标题 + 开关。整半可点（和 [SettingsSwitchItem] 一样，开关只是状态图）。
 */
@Composable
fun RowScope.SettingsPairSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .weight(1f)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        SettingsSwitch(checked = checked, enabled = true)
    }
}

/**
 * [SettingsPairRow] 里的一半：标题 + 当前取值 + 下拉箭头，点开选择对话框。
 * 与 [SettingsListItem] 同一套选项与对话框，只是宽度缩到半行。
 */
@Composable
fun RowScope.SettingsPairPicker(
    title: String,
    entries: List<String>,
    values: List<String>,
    selectedValue: String,
    onSelected: (String) -> Unit,
    optionSummaries: List<String>? = null,
) {
    var showDialog by remember { mutableStateOf(false) }
    val options = entries.zip(values)
    val selectedOption = options.find { it.second == selectedValue } ?: options.firstOrNull()
    val summary = selectedOption?.first.orEmpty()

    Row(
        modifier = Modifier
            .weight(1f)
            .clickable { showDialog = true },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 72.dp),
        )
        Spacer(Modifier.width(ValuePickerGap))
        Icon(
            painter = painterResource(R.drawable.ic_expand_more_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(ValuePickerIcon),
        )
    }

    if (showDialog) {
        SelectListDialog(
            title = title,
            options = options,
            optionText = { it.first },
            selectedOption = selectedOption,
            onSelected = { option ->
                showDialog = false
                onSelected(option.second)
            },
            onDismiss = { showDialog = false },
            showRadio = true,
            optionSummary = optionSummaries?.let { summaries ->
                { option: Pair<String, String> ->
                    summaries.getOrNull(values.indexOf(option.second)).orEmpty()
                }
            }
        )
    }
}
