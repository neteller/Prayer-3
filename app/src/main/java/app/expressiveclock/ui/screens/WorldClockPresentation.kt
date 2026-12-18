package app.expressiveclock.ui.screens

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf

internal data class WorldClockPreview(val minutes: Int, val instant: Long) {
    companion object {
        fun from(anchor: Long, minutes: Int): WorldClockPreview? =
            minutes.takeIf { it > 0 }?.let { WorldClockPreview(it, worldPreviewTime(anchor, it)) }
    }
}

internal fun worldPreviewTime(now: Long, minutes: Int): Long = now + minutes * 60_000L

/** Hoisted above responsive layout branches so fold/unfold preserves the same viewport. */
internal class WorldClockPresentation(val grid: LazyGridState, val collapse: MutableFloatState) {
    var preview by mutableStateOf<WorldClockPreview?>(null)
    var scrubAnchor by mutableStateOf<Long?>(null)
    var handSampleAt by mutableStateOf<Long?>(null)
    var timelineTouchActive by mutableStateOf(false)
    var cityGestureActive by mutableStateOf(false)

    fun displayTime(liveNow: Long): Long = preview?.instant ?: scrubAnchor ?: liveNow
    val previewOpen = androidx.compose.runtime.mutableStateOf(false)
    val deletionSelection = androidx.compose.runtime.mutableStateOf(emptySet<String>())
    val deletionConfirmation = androidx.compose.runtime.mutableStateOf(false)
}
internal val LocalWorldClockPresentation = staticCompositionLocalOf<WorldClockPresentation> {
    error("World clock presentation must be provided by ClockApp")
}
