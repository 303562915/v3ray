package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.enums.CountryPreset

/**
 * One country chip: how many profiles name that region, and the policy group that already serves
 * it (null when tapping the chip still has to create one).
 */
data class CountryPresetUi(
    val preset: CountryPreset,
    val nodeCount: Int,
    val policyGroupGuid: String?,
)

/**
 * Region shortcuts above the node list. Tapping a chip selects the policy group that balances the
 * profiles of that country, creating the group on first use.
 */
@Composable
fun CountryPresetBar(
    presets: List<CountryPresetUi>,
    selectedGuid: String?,
    onPresetClick: (preset: CountryPreset, label: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (presets.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEach { item ->
            CountryPresetChip(
                item = item,
                selected = item.policyGroupGuid != null && item.policyGroupGuid == selectedGuid,
                onPresetClick = onPresetClick
            )
        }
    }
}

@Composable
private fun CountryPresetChip(
    item: CountryPresetUi,
    selected: Boolean,
    onPresetClick: (preset: CountryPreset, label: String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(item.preset.labelRes)

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceContainerHigh)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = { onPresetClick(item.preset, label) }
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.preset.flag,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimary else colors.onSurface,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = if (selected) colors.onPrimary else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (item.nodeCount > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = item.nodeCount.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) colors.onPrimary.copy(alpha = 0.80f) else colors.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
