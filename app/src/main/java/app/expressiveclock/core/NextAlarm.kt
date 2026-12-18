package app.expressiveclock.core

import java.time.Duration
import java.time.ZonedDateTime

internal data class NextAlarmOccurrence(val alarm: Alarm, val time: ZonedDateTime)

internal fun List<Alarm>.nextAlarmOccurrence(now: ZonedDateTime): NextAlarmOccurrence? =
    mapNotNull { alarm -> alarm.nextFire(now)?.let { NextAlarmOccurrence(alarm, it) } }
        .minByOrNull { it.time.toInstant() }

internal data class AlarmCountdownParts(val days: Int, val hours: Int, val minutes: Int)

internal fun Duration.toAlarmCountdownParts(): AlarmCountdownParts {
    val minutes = toMinutes().coerceAtLeast(0)
    val days = (minutes / 1440).toInt()
    return AlarmCountdownParts(days, (minutes / 60 % 24).toInt(), if (days == 0) (minutes % 60).toInt() else 0)
}
