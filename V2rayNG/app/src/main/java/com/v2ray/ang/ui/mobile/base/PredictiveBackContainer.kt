package com.v2ray.ang.ui.mobile.base

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.AbsoluteRoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/** Both Activity windows and the in-app settings stack use the same two-layer motion. */
internal class BackPreview {
    var progress by mutableFloatStateOf(0f)
    var exit by mutableFloatStateOf(0f)
    var hasCommitted = false
    var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    var visible by mutableStateOf(false)
}

@Composable
internal fun PredictiveBackGesture(
    enabled: Boolean,
    preview: BackPreview,
    onPreviewStart: () -> Unit = {},
    onCancel: () -> Unit = {},
    onBack: (previewShown: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var resetJob by remember { mutableStateOf<Job?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var pendingBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val cancelPreview by rememberUpdatedState(onCancel)

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                resetJob?.cancel()
                settleJob?.cancel()
                val commit = pendingBack
                pendingBack = null
                if (commit != null) {
                    commit()
                } else if (preview.visible && !preview.hasCommitted) {
                    cancelPreview()
                }
                preview.progress = 0f
                preview.exit = 0f
                preview.visible = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    PredictiveBackHandler(enabled = enabled) { events ->
        val previousCommit = pendingBack
        if (previousCommit != null) {
            settleJob?.cancel()
            pendingBack = null
            previousCommit()
        }
        val ignore = !enabled || preview.hasCommitted
        if (!ignore) {
            resetJob?.cancelAndJoin()
            resetJob = null
        }
        var completed = false
        try {
            events.collect { event ->
                if (!ignore) {
                    preview.edge = event.swipeEdge
                    if (!preview.visible) {
                        preview.visible = true
                        onPreviewStart()
                    }
                    preview.progress = event.progress.coerceIn(0f, 1f)
                }
            }
            completed = true
            if (!ignore) {
                // Commit exactly once, even if the window stops or another gesture arrives mid-slide.
                val shown = preview.visible
                pendingBack = { onBack(shown) }
                settleJob = scope.launch {
                    if (shown) {
                        animate(0f, 1f, animationSpec = tween(200, easing = LinearOutSlowInEasing)) { value, _ ->
                            preview.exit = value
                        }
                    }
                    val commit = pendingBack
                    pendingBack = null
                    commit?.invoke()
                }
            }
        } finally {
            if (!ignore && !completed && preview.visible) {
                resetJob = scope.launch {
                    animate(preview.progress, 0f, animationSpec = tween(190, easing = LinearOutSlowInEasing)) { value, _ ->
                        preview.progress = value
                    }
                    onCancel()
                    preview.visible = false
                    resetJob = null
                }
            }
        }
    }
}

internal fun predictiveBackTranslationFraction(progress: Float, exit: Float, fromRight: Boolean): Float {
    val direction = if (fromRight) -1f else 1f
    return direction * (0.40f * progress + exit)
}

internal fun Modifier.backPreviewForeground(preview: BackPreview) = graphicsLayer {
    val p = preview.progress
    val exit = preview.exit
    val fromRight = preview.edge == BackEventCompat.EDGE_RIGHT
    scaleX = 1f - 0.16f * p
    scaleY = scaleX
    translationX = size.width * predictiveBackTranslationFraction(p, exit, fromRight)
    translationY = size.height * 0.018f * p
    clip = p > 0f || exit > 0f
    if (clip) {
        val radius = 32.dp * (p * 4f).coerceIn(0f, 1f)
        shape = if (fromRight) {
            AbsoluteRoundedCornerShape(topRight = radius, bottomRight = radius)
        } else {
            AbsoluteRoundedCornerShape(topLeft = radius, bottomLeft = radius)
        }
    }
}

@Composable
internal fun BackPreviewScrim(preview: BackPreview) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (preview.progress * 0.50f).coerceAtMost(0.32f) * (1f - preview.exit)
            }
            .background(Color.Black)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
    )
}

@Composable
internal fun PredictiveBackContainer(
    onPreviewStart: () -> Unit,
    onCancel: () -> Unit,
    onBack: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val preview = remember { BackPreview() }
    PredictiveBackGesture(
        enabled = true,
        preview = preview,
        onPreviewStart = { onPreviewStart() },
        onCancel = { onCancel() },
        onBack = {
            preview.hasCommitted = true
            onBack(it)
        },
    )

    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (preview.visible) BackPreviewScrim(preview)
        Box(
            Modifier
                .fillMaxSize()
                .backPreviewForeground(preview)
                .background(MaterialTheme.colorScheme.surface)
        ) { content() }
    }
}
