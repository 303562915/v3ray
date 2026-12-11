package com.v2ray.ang.ui.mobile.base

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/** 前景页滑走时缩小比例上限。 */
private const val FOREGROUND_MAX_SHRINK = 0.05f

/** 前景页最多滑出的宽度占比（露出上一层的量）。 */
private const val FOREGROUND_REVEAL = 0.55f

/** 背景页（上一层截图）的压暗比例上限。 */
private const val BACKGROUND_MAX_DIM = 0.45f

/** 前景页露出侧圆角半径。 */
private val FOREGROUND_CORNER = 28.dp

/**
 * X（Twitter）风格的预测性返回容器。
 *
 * 跨 Activity 返回时系统不会替我们露出上一层，所以这里把上一层 Activity 的截图
 * （[SwipeBackSnapshotStore]）画成背景层，当前页作为前景层随手势进度滑走并露出那一侧圆角，
 * 两层形成真实叠层。手势进度用 [Animatable.snapTo] 逐帧跟随手指（不引入延迟动画）；
 * 提交时先复位再调用 [onBack]，取消时弹簧回位。左右两侧由
 * [androidx.activity.BackEventCompat.swipeEdge] 区分，动画参数完全一致。
 *
 * 只有 Android 13（API 33）及以上才有预测性返回手势；低版本不注册回调、也不做变换。
 */
@Composable
internal fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var resetJob by remember { mutableStateOf<Job?>(null) }

    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var widthPx by remember { mutableIntStateOf(1) }
    var snapshot by remember { mutableStateOf<Bitmap?>(null) }

    // 预测性返回手势只在 API 33+ 可用；关闭开关或低版本时整体退化为无变换、无回调。
    val active = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    PredictiveBackHandler(enabled = active) { backEvents ->
        resetJob?.cancelAndJoin()
        resetJob = null
        try {
            backEvents.collect { event ->
                if (snapshot == null) {
                    snapshot = SwipeBackSnapshotStore.peek()
                }
                edge = event.swipeEdge
                progress.snapTo(event.progress)
            }
            // 手势提交（或旧版本按键返回）：先复位再执行返回，避免带着残影过渡。
            // 截图栈由 Activity 生命周期（onStop push / onResume pop）管理，这里不清空。
            progress.snapTo(0f)
            snapshot = null
            onBack()
        } finally {
            // 手势中途取消：handler 协程此刻已被取消，回弹放到屏幕自己的 scope 里跑。
            if (progress.value > 0f) {
                resetJob = scope.launch {
                    progress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                    snapshot = null
                }
            }
        }
    }

    // 前景圆角只出现在被露出的那一侧：左边缘返回露出左侧 → 左角圆角。
    val leadingShape = remember(edge) {
        if (edge == BackEventCompat.EDGE_RIGHT) {
            RoundedCornerShape(
                topStart = 0.dp, bottomStart = 0.dp,
                topEnd = FOREGROUND_CORNER, bottomEnd = FOREGROUND_CORNER,
            )
        } else {
            RoundedCornerShape(
                topEnd = 0.dp, bottomEnd = 0.dp,
                topStart = FOREGROUND_CORNER, bottomStart = FOREGROUND_CORNER,
            )
        }
    }
    // 露出方向：左边缘返回 → 前景向右滑（露出左侧）。
    val revealSign = if (edge == BackEventCompat.EDGE_RIGHT) -1f else 1f

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { widthPx = it.width },
    ) {
        snapshot?.let { bmp ->
            // 背景层：上一层页面的截图，随前景移开轻微放大（视差）并逐渐压暗。
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = progress.value
                        val bgScale = 1f + 0.06f * p
                        scaleX = bgScale
                        scaleY = bgScale
                    },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .graphicsLayer { alpha = BACKGROUND_MAX_DIM * progress.value }
            )
        }

        // 前景层：当前页面，随手势滑走 + 露出侧圆角。
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    val scale = 1f - FOREGROUND_MAX_SHRINK * p
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    translationX = revealSign * widthPx * FOREGROUND_REVEAL * p
                    shape = leadingShape
                    clip = p > 0f
                },
        ) {
            content()
        }
    }
}
