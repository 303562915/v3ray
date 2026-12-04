package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** How far the page has to travel before the dock reacts, so a small wobble does not hide it. */
private val DOCK_SCROLL_THRESHOLD = 12.dp

/**
 * Whether the floating dock is showing, decided by which way the page under it is scrolling.
 *
 * The dock steps out of the way while the page moves further into its content — the content is what
 * the user is reading — and comes back as soon as the page is dragged back towards its start, which
 * is where the destinations are wanted again.
 *
 * [scroll] takes vertical travel in the nested scroll system's own direction: positive while the
 * page moves back towards its start, negative while it moves further along. The two branches below
 * are keyed on that, so a page read top to bottom hides the dock and a page pulled back shows it.
 */
@Stable
class DockVisibility(private val thresholdPx: Float) {
    var visible by mutableStateOf(true)
        private set

    /** Travel since the last direction change; its sign is the direction being dragged. */
    private var travelled = 0f

    fun scroll(deltaY: Float) {
        if (deltaY == 0f) return
        // A drag the other way starts counting from zero again, so the dock answers the gesture the
        // user is making now instead of the distance already travelled.
        if ((deltaY > 0f) != (travelled > 0f)) travelled = 0f
        travelled += deltaY
        when {
            travelled >= thresholdPx -> {
                if (!visible) visible = true
                travelled = 0f
            }
            -travelled >= thresholdPx -> {
                if (visible) visible = false
                travelled = 0f
            }
        }
    }

    /** Puts the dock back, for a new page that starts at its top with nothing scrolled yet. */
    fun show() {
        travelled = 0f
        visible = true
    }
}

/** Remembers a [DockVisibility] and the connection that feeds it the page's scrolling. */
@Composable
fun rememberDockVisibility(): Pair<DockVisibility, NestedScrollConnection> {
    val thresholdPx = with(LocalDensity.current) { DOCK_SCROLL_THRESHOLD.toPx() }
    // Keyed on the threshold: raising the display size changes the pixel distance 12 dp means, and
    // a remembered object would keep answering with the old one.
    val dock = remember(thresholdPx) { DockVisibility(thresholdPx) }
    val connection = remember(dock) {
        // Only *consumed* travel counts: a page that cannot scroll reports an offset it never took,
        // and a list at its end keeps reporting drags that move nothing.
        //
        // The refusal itself is the signal to bring the dock back: it means the page has nothing
        // left to reveal in that direction — it is at its top, or its content is short enough that
        // it hit its end. Without this, a short settings list that hid the dock would take it away
        // for good, which is the bug this app already paid for once.
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y != 0f) {
                    dock.show()
                }
                dock.scroll(consumed.y)
                return Offset.Zero
            }
        }
    }
    return dock to connection
}

/**
 * Applies the dock's scroll observation to a page container.
 *
 * The page keeps its own entrance and exit animation: this app's dock sits over a layered backdrop
 * and cross-fades while it slides, which `AnimatedVisibility` cannot drive, so only the "when" is
 * shared here — the "how" stays in [MainNavigationBar]'s host.
 */
fun Modifier.dockScroll(connection: NestedScrollConnection): Modifier = nestedScroll(connection)
