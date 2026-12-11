package com.v2ray.ang.ui.mobile.base

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Both Activity windows and the in-app settings stack use the same two-layer motion. */
internal class BackPreview {
    var progress by mutableFloatStateOf(0f)
    var exit by mutableFloatStateOf(0f)
    var hasCommitted = false
    var widthPx = 0
    var trackingGesture = false
    var edge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    var visible by mutableStateOf(false)
}

@Composable
internal fun PredictiveBackGesture(
    enabled: Boolean,
    preview: BackPreview,
    canHandleBack: () -> Boolean = { true },
    onPreviewStart: () -> Unit = {},
    onCancel: () -> Unit = {},
    onBack: (previewShown: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var resetJob by remember { mutableStateOf<Job?>(null) }
    var settleJob by remember { mutableStateOf<Job?>(null) }
    var pendingBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycle = lifecycleOwner.lifecycle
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
                preview.trackingGesture = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val owner = LocalOnBackPressedDispatcherOwner.current ?: return
    val canHandle by rememberUpdatedState(canHandleBack)
    val startPreview by rememberUpdatedState(onPreviewStart)
    val completeBack by rememberUpdatedState(onBack)
    val callback = remember(owner, preview) {
        object : OnBackPressedCallback(enabled) {
            private var touchStartX = 0f
            private var dragStart = 0f

            private fun flushPendingBack() {
                val commit = pendingBack ?: return
                settleJob?.cancel()
                pendingBack = null
                commit()
            }

            override fun handleOnBackStarted(backEvent: BackEventCompat) {
                flushPendingBack()
                if (preview.hasCommitted || !canHandle()) return
                resetJob?.cancel()
                if (!preview.visible || preview.edge != backEvent.swipeEdge) preview.progress = 0f
                preview.exit = 0f
                touchStartX = backEvent.touchX
                preview.edge = backEvent.swipeEdge
                preview.trackingGesture = true
                dragStart = preview.progress
                if (!preview.visible) {
                    preview.visible = true
                    startPreview()
                }
            }

            override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                if (preview.trackingGesture) {
                    preview.progress = backDragFraction(
                        touchStartX, backEvent.touchX, preview.widthPx,
                        fromRight = preview.edge == BackEventCompat.EDGE_RIGHT,
                        initialFraction = dragStart,
                    )
                }
            }

            override fun handleOnBackPressed() {
                flushPendingBack()
                if (preview.hasCommitted) return
                if (!canHandle()) {
                    isEnabled = false
                    owner.onBackPressedDispatcher.onBackPressed()
                    return
                }
                resetJob?.cancel()
                val showedPreview = preview.visible && (preview.trackingGesture || preview.progress > 0f)
                preview.trackingGesture = false
                if (!showedPreview) {
                    if (preview.visible) cancelPreview()
                    preview.visible = false
                    completeBack(false)
                    return
                }
                pendingBack = { completeBack(true) }
                settleJob = scope.launch {
                    animate(0f, 1f, animationSpec = tween(280, easing = FastOutSlowInEasing)) { value, _ ->
                        preview.exit = value
                    }
                    val commit = pendingBack
                    pendingBack = null
                    commit?.invoke()
                }
            }

            override fun handleOnBackCancelled() {
                if (!preview.trackingGesture) return
                preview.trackingGesture = false
                resetJob?.cancel()
                resetJob = scope.launch {
                    animate(preview.progress, 0f, animationSpec = tween(150, easing = LinearOutSlowInEasing)) { value, _ ->
                        preview.progress = value
                    }
                    cancelPreview()
                    preview.visible = false
                }
            }
        }
    }
    SideEffect { callback.isEnabled = enabled }
    DisposableEffect(owner, lifecycle, callback) {
        owner.onBackPressedDispatcher.addCallback(lifecycleOwner, callback)
        onDispose { callback.remove() }
    }
}

/** Use physical travel: system back progress is tuned for triggering Back, not page geometry. */
internal fun backDragFraction(
    startX: Float,
    touchX: Float,
    widthPx: Int,
    fromRight: Boolean,
    initialFraction: Float = 0f,
): Float {
    if (widthPx <= 0 || !startX.isFinite() || !touchX.isFinite()) return initialFraction
    val travel = if (fromRight) startX - touchX else touchX - startX
    // Reach the full preview after a third of the viewport, without using Android's trigger progress.
    return (initialFraction + travel / (widthPx * 0.32f)).coerceIn(0f, 1f)
}

internal fun predictiveBackTranslationFraction(progress: Float, exit: Float, fromRight: Boolean): Float {
    val direction = if (fromRight) -1f else 1f
    val drag = progress * (0.07f + 0.15f * progress * progress)
    return direction * (drag + (1f - drag) * exit)
}

internal fun backCardProgress(drag: Float, exit: Float): Float {
    return drag + (1f - drag) * exit
}

internal fun backCardScale(progress: Float): Float = 1f - 0.10f * progress

internal fun backCardCornerDp(progress: Float): Float = 34f * progress

internal fun Modifier.backPreviewBounds(preview: BackPreview) = onSizeChanged {
    preview.widthPx = it.width
}

internal fun Modifier.backPreviewForeground(preview: BackPreview) = graphicsLayer {
    val p = preview.progress
    val exit = preview.exit
    val fromRight = preview.edge == BackEventCompat.EDGE_RIGHT
    val card = backCardProgress(p, exit)
    scaleX = backCardScale(card)
    scaleY = scaleX
    transformOrigin = TransformOrigin.Center
    translationX = size.width * predictiveBackTranslationFraction(p, exit, fromRight)
    clip = card > 0f
    if (clip) {
        val radius = backCardCornerDp(card).dp
        shape = if (fromRight) {
            AbsoluteRoundedCornerShape(topRight = radius, bottomRight = radius)
        } else {
            AbsoluteRoundedCornerShape(topLeft = radius, bottomLeft = radius)
        }
    }
}

internal fun Modifier.backPreviewBackground(preview: BackPreview) = graphicsLayer {
    val p = backCardProgress(preview.progress, preview.exit)
    scaleX = 0.96f + 0.04f * p
    scaleY = scaleX
    val direction = if (preview.edge == BackEventCompat.EDGE_RIGHT) 1f else -1f
    translationX = direction * size.width * 0.015f * (1f - p)
}

@Composable
internal fun BackPreviewScrim(preview: BackPreview) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val p = backCardProgress(preview.progress, preview.exit)
                val alpha = 0.32f * (p * 8f).coerceAtMost(1f) * (1f - p)
                if (alpha > 0f) drawRect(Color.Black, alpha = alpha)
            }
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

    Box(Modifier.fillMaxSize().backPreviewBounds(preview).clipToBounds()) {
        if (preview.visible) BackPreviewScrim(preview)
        Box(
            Modifier
                .fillMaxSize()
                .backPreviewForeground(preview)
                .background(MaterialTheme.colorScheme.surface)
        ) { content() }
    }
}
