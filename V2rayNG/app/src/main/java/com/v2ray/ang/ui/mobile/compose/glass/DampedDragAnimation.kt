package com.v2ray.ang.ui.mobile.compose.glass

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The continuous selection of a glass dock, with the press and settle motion that goes with it.
 *
 * Ported from [Kyant0/AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)
 * (`com.kyant.backdrop.catalog.utils.DampedDragAnimation`, tag 2.0.2), the driver behind the
 * reference `LiquidBottomTabs`. Deliberate differences from that source:
 *
 *  - it calls an `expect suspend fun awaitFrame()` because it is `commonMain`; this app is
 *    Android-only, so [release] waits on the Compose frame clock directly;
 *  - it stamps velocity with `kotlin.time.Clock`, which needs a newer stdlib than this module
 *    targets; `SystemClock.uptimeMillis` is the same monotonic millisecond base the pointer
 *    events carry;
 *  - the finger tracks the pill **one to one** while it is down ([snapValue]) instead of the
 *    destination re-targeting a spring on every move. A spring chasing a moving pointer always
 *    lags one frame behind it, which reads as the selection "not following" the hand; the spring
 *    is kept for the settle after the finger lifts, where it belongs.
 *
 * [value] is the selection in slot units and stays continuous, so a drag reads as a fraction
 * between two destinations and the host can draw its pill anywhere in between.
 */
class DampedDragAnimation(
    private val animationScope: CoroutineScope,
    val initialValue: Float,
    val valueRange: ClosedRange<Float>,
    val visibilityThreshold: Float,
    val initialScale: Float,
    val pressedScale: Float,
    val onDragStarted: DampedDragAnimation.(position: Offset) -> Unit,
    val onDragStopped: DampedDragAnimation.() -> Unit,
    /** The finger's travel since the previous move, in this node's coordinates. */
    val onDrag: DampedDragAnimation.(size: IntSize, dragAmount: Offset) -> Unit,
) {

    private val valueAnimationSpec = spring(0.9f, 1600f, visibilityThreshold)
    private val velocityAnimationSpec = spring(0.5f, 300f, visibilityThreshold * 10f)
    private val pressProgressAnimationSpec = spring(1f, 1000f, 0.001f)
    private val scaleXAnimationSpec = spring(0.6f, 250f, 0.001f)
    private val scaleYAnimationSpec = spring(0.7f, 250f, 0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val velocityAnimation = Animatable(0f, 5f)
    private val dragValue = mutableFloatStateOf(initialValue)
    private val dragVelocity = mutableFloatStateOf(0f)
    private val isDragging = mutableStateOf(false)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleXAnimation = Animatable(initialScale, 0.001f)
    private val scaleYAnimation = Animatable(initialScale, 0.001f)

    private val mutatorMutex = MutatorMutex()
    private val velocityTracker = VelocityTracker()

    val value: Float get() = if (isDragging.value) dragValue.floatValue else valueAnimation.value
    val progress: Float
        get() = (value - valueRange.start) /
            (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val targetValue: Float get() = if (isDragging.value) dragValue.floatValue else valueAnimation.targetValue
    val pressProgress: Float get() = pressProgressAnimation.value
    val scaleX: Float get() = scaleXAnimation.value
    val scaleY: Float get() = scaleYAnimation.value
    val velocity: Float get() = if (isDragging.value) dragVelocity.floatValue else velocityAnimation.value

    val modifier: Modifier = Modifier.pointerInput(Unit) {
        inspectDragGestures(
            onDragStart = { down ->
                onDragStarted(down.position)
                isDragging.value = true
                dragValue.floatValue = valueAnimation.value
                press()
            },
            onDragEnd = {
                onDragStopped()
                release()
            },
            onDragCancel = {
                onDragStopped()
                release()
            }
        ) { change, dragAmount ->
            onDrag(size, dragAmount)
        }
    }

    fun press() {
        velocityTracker.resetTracking()
        animationScope.launch {
            launch { pressProgressAnimation.animateTo(1f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(pressedScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(pressedScale, scaleYAnimationSpec) }
        }
    }

    fun release() {
        animationScope.launch {
            // One frame first: a travel animation started in the same turn registers its target
            // here, so the press is not released against a target that is about to change.
            withFrameNanos { }
            if (value != targetValue) {
                val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
                snapshotFlow { valueAnimation.value }
                    .filter { abs(it - valueAnimation.targetValue) < threshold }
                    .first()
            }
            launch { pressProgressAnimation.animateTo(0f, pressProgressAnimationSpec) }
            launch { scaleXAnimation.animateTo(initialScale, scaleXAnimationSpec) }
            launch { scaleYAnimation.animateTo(initialScale, scaleYAnimationSpec) }
        }
    }

    /**
     * Puts the selection exactly where the finger is, with no animation: the pill is under the
     * finger on the same frame it moves. Velocity is still sampled so the pill keeps its stretch
     * through the settle after the release.
     */
    fun snapValue(value: Float) {
        if (!isDragging.value) {
            isDragging.value = true
            dragValue.floatValue = valueAnimation.value
        }
        val target = value.coerceIn(valueRange)
        velocityTracker.addPosition(SystemClock.uptimeMillis(), Offset(target, 0f))
        val range = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
        val velocity = velocityTracker.calculateVelocity().x / range
        dragValue.floatValue = target
        dragVelocity.floatValue = velocity
    }

    fun animateToValue(value: Float) {
        animationScope.launch {
            mutatorMutex.mutate {
                val targetValue = value.coerceIn(valueRange)
                if (isDragging.value) {
                    valueAnimation.snapTo(dragValue.floatValue)
                    velocityAnimation.snapTo(dragVelocity.floatValue)
                    isDragging.value = false
                } else {
                    press()
                }
                launch { valueAnimation.animateTo(targetValue, valueAnimationSpec) }
                if (velocity != 0f) {
                    launch { velocityAnimation.animateTo(0f, velocityAnimationSpec) }
                }
                release()
            }
        }
    }
}
