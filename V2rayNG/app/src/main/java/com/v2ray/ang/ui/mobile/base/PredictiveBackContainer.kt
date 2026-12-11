package com.v2ray.ang.ui.mobile.base

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** 预测性返回时内容收缩比例上限（最终缩放 = 1 - 该值）。 */
private const val PREDICTIVE_BACK_MAX_SHRINK = 0.15f

/** 预测性返回时内容向尾部平移的宽度占比上限。 */
private const val PREDICTIVE_BACK_MAX_TRANSLATE = 0.30f

/**
 * X（Twitter）风格的预测性返回容器。
 *
 * 用系统预测性返回手势的进度（[androidx.activity.BackEventCompat.progress]）实时驱动内容的
 * 缩放 + 平移，露出上一层页面。动画用 [Animatable.snapTo] 逐帧跟随手指，不引入延迟动画；
 * 手势被取消（未达阈值 / 反向滑动）时用弹性动画回位，达到阈值后调用 [onBack] 完成返回。
 *
 * 只有 Android 13（API 33）及以上才有预测性返回手势；低版本不注册回调、也不做变换，
 * 保持原有返回行为不变。
 */
@Composable
internal fun PredictiveBackContainer(
    enabled: Boolean,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current
    var widthPx by remember { mutableIntStateOf(0) }

    // 预测性返回手势只在 API 33+ 可用；关闭开关或低版本时整体退化为无变换、无回调。
    val active = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (active) {
                    Modifier
                        .onSizeChanged { widthPx = it.width }
                        .graphicsLayer {
                            val p = progress.value
                            val direction =
                                if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
                            val scale = 1f - PREDICTIVE_BACK_MAX_SHRINK * p
                            scaleX = scale
                            scaleY = scale
                            translationX = p * widthPx * PREDICTIVE_BACK_MAX_TRANSLATE * direction
                        }
                } else {
                    Modifier
                }
            ),
    ) {
        content()
    }

    PredictiveBackHandler(enabled = active) { backEventFlow ->
        try {
            backEventFlow.collect { backEvent ->
                progress.snapTo(backEvent.progress)
            }
            onBack()
        } catch (cancel: CancellationException) {
            scope.launch {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
            throw cancel
        }
    }
}
