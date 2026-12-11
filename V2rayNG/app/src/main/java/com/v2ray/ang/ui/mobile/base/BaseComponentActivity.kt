package com.v2ray.ang.ui.mobile.base

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.ui.mobile.compose.AppTheme

abstract class BaseComponentActivity : AppCompatActivity() {

    /**
     * 是否启用预测性返回动画。任务根页面（返回 = 退到桌面）或带内部返回栈的页面应重写为 false，
     * 避免与自身 BackHandler 冲突。
     */
    protected open val predictiveBackEnabled: Boolean = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLocaleManager.onActivityCreated(this)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                PredictiveBackContainer(
                    enabled = predictiveBackEnabled,
                    onBack = ::finish,
                ) {
                    ScreenContent()
                }
            }
        }
    }

    @Composable
    protected abstract fun ScreenContent()

    /** 本实例在 [onStop] 里压过截图，等待 [onResume] 出栈。 */
    private var swipeBackPushed = false

    override fun onStop() {
        // 被上层 Activity 覆盖时截下当前画面压栈，供上一层滑动返回时做背景层（X 式叠层）。
        // 结束退出（isFinishing）或重建（旋转）时不需要，避免截到空白或残留脏图。
        if (!isFinishing && !isChangingConfigurations) {
            SwipeBackSnapshotStore.push(window.decorView)
            swipeBackPushed = true
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // 从被覆盖状态回到前台：自己的截图不再需要，出栈释放。
        if (swipeBackPushed) {
            swipeBackPushed = false
            SwipeBackSnapshotStore.pop()
        }
    }
}
