package com.v2ray.ang.ui.mobile.compose

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The ring around a choice: a hairline when it is not picked, a weightier line when it is. */
private val CHOICE_RING = 1.dp
private val CHOICE_RING_SELECTED = 2.dp
private val CHOICE_RING_ALPHA = 0.6f

/**
 * Air between the ring and the sketch, and the corner the ring rounds to: the sketch's own 8dp
 * corner plus this air, so the line follows the screen it frames instead of a box of its own.
 */
private val CHOICE_RING_INSET = 2.dp
private val CHOICE_SHAPE = RoundedCornerShape(10.dp)

/** Space between choices, and between a sketch and its label. */
private val CHOICE_GAP = 14.dp
private val CHOICE_LABEL_GAP = 6.dp

/** Breathing room around the row, so a ring is never clipped by the card's own inset. */
private val GROUP_VERTICAL_PADDING = 8.dp

/** A title keeps the spacing the settings page's own section labels use. */
private val TITLE_TOP = 12.dp
private val TITLE_BOTTOM = 2.dp

/**
 * One option of a [PreviewChoiceGroup]: the value it stands for, its label, and the sketch that
 * shows what picking it would do.
 *
 * The sketch is a composable rather than an image because these previews are drawn from the
 * palette, not stored.
 */
data class PreviewChoice<T>(
    val value: T,
    val label: String,
    val thumb: @Composable () -> Unit,
)

/**
 * A row of [choices] above their sketches, the pattern FlClash's theme page uses so a choice can
 * be seen instead of only read.
 *
 * The picked option rings its sketch with a 2dp [MaterialTheme.colorScheme] primary line and
 * bolds its label; the rest keep a hairline and the muted label colour. The row wraps, so three
 * sketches still fit a narrow phone, and each option is one accessibility target that covers both
 * the sketch and the label and announces itself as a radio button.
 *
 * @param title the group's heading; an empty title takes no space at all, for a caller that already
 * labelled the group with the settings row above it.
 * @param value the option that is currently picked; picking another calls [onSelect].
 * @param inset side padding, so the row lines up with the settings rows around it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> PreviewChoiceGroup(
    title: String,
    value: T,
    choices: List<PreviewChoice<T>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    inset: Dp = 14.dp,
    /** FlClash's InfoHeader glyph, shown before the heading the way the reference theme page does. */
    glyph: FlGlyph? = null,
) {
    if (choices.isEmpty()) {
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (title.isNotEmpty()) {
            Row(
                modifier = Modifier.padding(
                    start = inset,
                    end = inset,
                    top = TITLE_TOP,
                    bottom = TITLE_BOTTOM
                ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (glyph != null) {
                    FlGlyphIcon(
                        glyph = glyph,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(horizontal = inset, vertical = GROUP_VERTICAL_PADDING),
            horizontalArrangement = Arrangement.spacedBy(CHOICE_GAP),
            verticalArrangement = Arrangement.spacedBy(CHOICE_GAP)
        ) {
            choices.forEach { choice ->
                PreviewChoiceCell(
                    label = choice.label,
                    selected = choice.value == value,
                    onSelect = { onSelect(choice.value) },
                    thumb = choice.thumb
                )
            }
        }
    }
}

/** One sketch and its label, ringed and tinted by whether it is the picked option. */
@Composable
private fun PreviewChoiceCell(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    thumb: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ring = if (selected) {
        scheme.primary
    } else {
        scheme.outlineVariant.copy(alpha = CHOICE_RING_ALPHA)
    }
    Column(
        modifier = Modifier
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .padding(CHOICE_RING_INSET),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .border(
                    width = if (selected) CHOICE_RING_SELECTED else CHOICE_RING,
                    color = ring,
                    shape = CHOICE_SHAPE
                )
                .padding(CHOICE_RING_INSET)
        ) {
            thumb()
        }
        Spacer(modifier = Modifier.height(CHOICE_LABEL_GAP))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = CHOICE_RING_INSET)
        )
    }
}
