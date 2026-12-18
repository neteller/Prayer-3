package app.expressiveclock.core

internal const val MAX_TIMER_NAME_LENGTH = 60

internal fun normalizedTimerName(name: String): String =
    name.trim().take(MAX_TIMER_NAME_LENGTH).trimEnd().ifBlank { "Timer" }

/** Duration adjustment shared by the Timer screen, overlay and notification actions. */
internal fun ClockTimer.withAddedSeconds(seconds: Long): ClockTimer = when (state) {
    TimerState.RUNNING -> copy(total = total.plusSeconds(seconds), deadlineElapsedMillis = deadlineElapsedMillis + seconds * 1000L)
    else -> copy(total = total.plusSeconds(seconds), pausedRemaining = pausedRemaining.plusSeconds(seconds))
}
