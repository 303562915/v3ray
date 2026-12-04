package com.v2ray.ang.ui.mobile.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A pill: the groove and its thumb both round to half their height. */
private val SEGMENT_STADIUM: Shape = RoundedCornerShape(percent = 50)

private val SEGMENT_HEIGHT = 38.dp

/** The groove's inner padding, kept on every side of the thumb. */
private val SEGMENT_INSET = 4.dp

/** How far the thumb is lifted out of its groove. */
private val SEGMENT_SHADOW = 5.dp

/**
 * FlClash's segmented control, learned from the workspace's unicanta project
 * (`ui/fl/FlSegmentedControl.kt`): a groove on the page with the selected choice on a thumb that
 * slides between slots and casts a soft shadow, so a switch between a few values reads as one
 * control instead of a row of tabs.
 *
 * The order of [segments] is the order of the slots; [selectedIndex] picks which one the thumb
 * stands on, and a change slides it across.
 *
 * [position] is where the thumb stands, in slots: a caller that follows a drag passes the
 * fractional position and the thumb stops between two slots with it. It defaults to
 * [selectedIndex], for a control with nothing to follow.
 */
@Composable
fun SegmentedControl(
    segments: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Side inset of the groove; 0 when the caller already keeps the control off the edges. */
    insetHorizontal: Dp = 16.dp,
    position: Float = selectedIndex.toFloat()
) {
    if (segments.isEmpty()) {
        return
    }
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.isDark
    // A groove under the page, and a thumb lifted out of it with a shadow.
    val track = if (dark) scheme.surfaceContainerLow else scheme.surfaceContainerHighest
    val thumb = if (dark) scheme.surfaceContainerHigh else scheme.surfaceBright
    val selectedTint = scheme.onSurface
    val unselectedTint = scheme.onSurfaceVariant
    val stand by animateFloatAsState(
        targetValue = position.coerceIn(0f, (segments.size - 1).toFloat()),
        animationSpec = tween(durationMillis = 220),
        label = "segment-thumb"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = insetHorizontal, vertical = 8.dp)
            .height(SEGMENT_HEIGHT)
            .drawBehind {
                drawRoundRect(
                    color = track,
                    cornerRadius = CornerRadius(size.height / 2f)
                )
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val slot: Dp = maxWidth / segments.size
            Box(
                modifier = Modifier
                    .offset(x = slot * stand + SEGMENT_INSET, y = SEGMENT_INSET)
                    .width(slot - SEGMENT_INSET * 2)
                    .height(SEGMENT_HEIGHT - SEGMENT_INSET * 2)
                    .shadow(elevation = SEGMENT_SHADOW, shape = SEGMENT_STADIUM, clip = false)
                    .clip(SEGMENT_STADIUM)
                    .background(thumb)
            )
        }
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            segments.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val animated by animateColorAsState(
                    targetValue = if (selected) selectedTint else unselectedTint,
                    animationSpec = tween(durationMillis = 180),
                    label = "segment-tint"
                )
                val color = if (enabled) animated else animated.copy(alpha = 0.38f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics(mergeDescendants = true) {
                            this.selected = selected
                        }
                        .clickable(enabled = enabled, role = Role.Tab) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = color,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
