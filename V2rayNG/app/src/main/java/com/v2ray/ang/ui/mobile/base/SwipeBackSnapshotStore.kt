package com.v2ray.ang.ui.mobile.base

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View

/**
 * 保存被覆盖的 Activity 截图，供上一层滑动返回时做背景层（X 式叠层）。
 *
 * 跨 Activity 时系统不会在自定义预测返回里替我们露出上一层，所以这里在 Activity 进入
 * [onStop] 时把它的画面截下来压栈；它再次 [onResume] 时出栈。栈顶始终是「紧挨着当前页的
 * 上一层」，多层导航（A→B→C）也能正确回到上一层。
 *
 * 截图统一缩小到 0.5x、RGB_565，控制内存占用；旧图不主动 recycle，交给 GC 回收，
 * 避免回收正在绘制中的位图导致崩溃。
 */
internal object SwipeBackSnapshotStore {

    private const val SNAPSHOT_SCALE = 0.5f

    private val stack = ArrayDeque<Bitmap>()

    /** 把 [view]（被覆盖 Activity 的 decorView）截图后压栈。 */
    fun push(view: View) {
        val scaledWidth = (view.width * SNAPSHOT_SCALE).toInt()
        val scaledHeight = (view.height * SNAPSHOT_SCALE).toInt()
        if (scaledWidth <= 0 || scaledHeight <= 0) {
            return
        }
        val bitmap = try {
            Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.RGB_565)
        } catch (t: Throwable) {
            return
        }
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(SNAPSHOT_SCALE, SNAPSHOT_SCALE)
            view.draw(canvas)
            stack.addLast(bitmap)
        } catch (t: Throwable) {
            bitmap.recycle()
        }
    }

    /** 出栈（Activity 重新可见时调用）。 */
    fun pop() {
        stack.removeLastOrNull()
    }

    /** 取栈顶截图（当前页面的上一层），没有返回 null。 */
    fun peek(): Bitmap? = stack.lastOrNull()

    /** 清空整个栈。 */
    fun clear() {
        stack.clear()
    }
}
