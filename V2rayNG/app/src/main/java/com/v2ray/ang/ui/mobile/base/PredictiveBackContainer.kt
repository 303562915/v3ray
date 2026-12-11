package com.v2ray.ang.ui.mobile.base

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
    var startProgress = 0f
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
                preview.startProgress = backEvent.progress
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
                    val fraction = normalizedBackProgress(backEvent.progress, preview.startProgress)
                    preview.progress = dragStart + (1f - dragStart) * fraction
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
                    animate(0f, 1f, animationSpec = tween(160, easing = LinearOutSlowInEasing)) { value, _ ->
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

internal fun normalizedBackProgress(progress: Float, start: Float): Float =
    ((progress - start) / (1f - start).coerceAtLeast(0.001f)).coerceIn(0f, 1f)

internal fun predictiveBackTranslationFraction(progress: Float, exit: Float, fromRight: Boolean): Float {
    val direction = if (fromRight) -1f else 1f
    val drag = 0.40f * progress * (0.25f + 0.75f * progress)
    return direction * (drag + (1f - drag) * exit)
}

private val rightBackShape = AbsoluteRoundedCornerShape(topRight = 28.dp, bottomRight = 28.dp)
private val leftBackShape = AbsoluteRoundedCornerShape(topLeft = 28.dp, bottomLeft = 28.dp)

internal fun Modifier.backPreviewForeground(preview: BackPreview) = graphicsLayer {
    val p = preview.progress
    val exit = preview.exit
    val fromRight = preview.edge == BackEventCompat.EDGE_RIGHT
    scaleX = 1f - 0.12f * p * p
    scaleY = scaleX
    translationX = size.width * predictiveBackTranslationFraction(p, exit, fromRight)
    translationY = size.height * 0.012f * p * p
    shape = if (fromRight) rightBackShape else leftBackShape
    clip = p >= 0.04f || exit > 0f
}

@Composable
internal fun BackPreviewScrim(preview: BackPreview) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val p = preview.progress
                val alpha = (p * (0.22f + 0.24f * p)).coerceAtMost(0.32f) * (1f - preview.exit)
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
