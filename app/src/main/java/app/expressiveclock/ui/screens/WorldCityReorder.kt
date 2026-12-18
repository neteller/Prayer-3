package app.expressiveclock.ui.screens

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

internal fun <T> List<T>.moveCity(from: Int, to: Int): List<T> =
    if (from == to || from !in indices || to !in indices) this
    else toMutableList().apply { add(to, removeAt(from)) }

internal data class CityTouchTarget(val id: String, val origin: Offset, val handle: Boolean)

internal data class CityReorderGesture(
    val hitTest: (Offset) -> CityTouchTarget?,
    val intercept: (Boolean) -> Unit,
    val select: (String) -> Unit,
    val start: (CityTouchTarget, Offset, Offset) -> Unit,
    val move: (Offset) -> Unit,
    val finish: (Boolean) -> Unit,
)

@Composable
internal fun Modifier.cityReorderInput(gesture: CityReorderGesture): Modifier {
    val callbacks by rememberUpdatedState(gesture)
    // Observe the whole viewport: the item under the pointer can change slots, or be
    // disposed by the lazy grid during edge scrolling, without losing the gesture.
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val target = callbacks.hitTest(down.position) ?: return@awaitEachGesture
            val held = if (target.handle) down
                else awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            var dragging = false
            var finished = false
            callbacks.intercept(true)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == held.id } ?: break
                    if (change.isConsumed) break
                    if (!change.pressed) {
                        change.consume()
                        if (dragging) {
                            callbacks.finish(true)
                            finished = true
                        } else if (!target.handle) {
                            callbacks.select(target.id)
                        }
                        break
                    }
                    if (!dragging && (change.position - held.position).getDistance() > viewConfiguration.touchSlop) {
                        callbacks.start(target, held.position, change.position)
                        dragging = true
                    }
                    change.consume()
                    if (dragging) callbacks.move(change.position)
                }
            } finally {
                if (dragging && !finished) callbacks.finish(false)
                callbacks.intercept(false)
            }
        }
    }
}
