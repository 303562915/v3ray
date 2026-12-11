package com.v2ray.ang.ui.mobile.base

import android.os.Build
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/** 预测性返回时内容缩放比例上限（最终缩放 = 1 - 该值）。 */
private const val PREDICTIVE_BACK_MAX_SHRINK = 0.12f

/** 预测性返回时内容淡出的最大比例。 */
private const val PREDICTIVE_BACK_MAX_FADE = 0.25f

/** 预测性返回时圆角最大半径。 */
private val PREDICTIVE_BACK_MAX_CORNER = 32.dp

/** 预测性返回时向拖拽边再轻推的距离，叠加在缩放之上，让页面像从那条边「抽走」。 */
private val PREDICTIVE_BACK_EDGE_NUDGE = 28.dp

/**
 * X（Twitter）风格的预测性返回容器。
 *
 * 用系统预测性返回手势的进度（[androidx.activity.BackEventCompat.progress]）实时驱动整页的
 * 缩放 + 圆角 + 阴影 + 淡出，露出上一层页面。与普通「居中缩放」不同，这里把缩放轴心锚到
 * [androidx.activity.BackEventCompat.swipeEdge]（手指拖拽的那条边）和 [androidx.activity.BackEventCompat.touchY]
 * （手指在屏幕高度上的位置），页面从你拖的那条边「缩走」，而不是朝屏幕中心收缩 —— 这就是 X 的跟手感。
 *
 * 动画用 [Animatable.snapTo] 逐帧跟随手指，不引入延迟动画；手势提交时先复位再调用 [onBack] 完成返回，
 * 手势中途取消则用弹性动画回位。只有 Android 13（API 33）及以上才有预测性返回手势，
 * 低版本不注册回调、也不做变换，保持原有返回行为不变。
 */
@Composable
internal fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val gestureScope = rememberCoroutineScope()
    var resetJob by remember { mutableStateOf<Job?>(null) }

    // 手势从哪条边发起、手指在屏幕高度上的位置，用来把缩放轴心锚到手指实际拖拽的那条边。
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var touchYFraction by remember { mutableFloatStateOf(0.5f) }
    var containerHeightPx by remember { mutableFloatStateOf(1f) }

    // 预测性返回手势只在 API 33+ 可用；关闭开关或低版本时整体退化为无变换、无回调。
    val active = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    PredictiveBackHandler(enabled = active) { backEvents ->
        resetJob?.cancelAndJoin()
        resetJob = null
        try {
            backEvents.collect { event ->
                edge = event.swipeEdge
                touchYFraction =
                    (event.touchY / containerHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                progress.snapTo(event.progress)
            }
            // 手势提交（或旧版本按键返回，进度流直接结束）：先复位再执行返回，避免带着残影过渡。
            progress.snapTo(0f)
            onBack()
        } finally {
            // 手势中途取消：handler 协程此刻已被取消，回弹放到屏幕自己的 scope 里跑。
            if (progress.value > 0f) {
                resetJob = gestureScope.launch {
                    progress.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords -> containerHeightPx = coords.size.height.toFloat() },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = progress.value
                    val pivotX = if (edge == BackEventCompat.EDGE_RIGHT) 1f else 0f
                    val edgeSign = if (edge == BackEventCompat.EDGE_RIGHT) 1f else -1f
                    val scale = 1f - PREDICTIVE_BACK_MAX_SHRINK * p
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(pivotX, touchYFraction)
                    translationX = edgeSign * PREDICTIVE_BACK_EDGE_NUDGE.toPx() * p
                    alpha = 1f - PREDICTIVE_BACK_MAX_FADE * p
                    shape = RoundedCornerShape(lerp(0.dp, PREDICTIVE_BACK_MAX_CORNER, p))
                    clip = p > 0f
                    shadowElevation = if (p > 0f) 24f else 0f
                },
        ) {
            content()
        }
    }
}
