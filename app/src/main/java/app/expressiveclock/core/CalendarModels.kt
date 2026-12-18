package app.expressiveclock.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Classic Google Calendar-inspired event accent palette.
 */
enum class CalendarEventColor(val label: String, val argb: Long) {
    PEACOCK("Blue", 0xFF039BE5L),
    SAGE("Green", 0xFF33B679L),
    TOMATO("Red", 0xFFD50000L),
    TANGERINE("Orange", 0xFFF4511EL),
    BANANA("Yellow", 0xFFF6BF26L),
    GRAPE("Purple", 0xFF8E24AAL),
    FLAMINGO("Pink", 0xFFE67C73L),
    GRAPHITE("Gray", 0xFF616161L),
}

/** Reminder lead time options in minutes before event start (null = no reminder). */
val CALENDAR_REMINDER_OPTIONS: List<Int?> = listOf(null, 0, 10, 30, 60, 1440)

fun formatCalendarReminder(minutes: Int?): String = when (minutes) {
    null -> "None"
    0 -> "At time of event"
    10 -> "10 minutes before"
    30 -> "30 minutes before"
    60 -> "1 hour before"
    1440 -> "1 day before"
    else -> "$minutes min before"
}

data class CalendarEvent(
    val id: Long,
    val title: String,
    val date: LocalDate,
    val endDate: LocalDate = date,
    val allDay: Boolean = false,
    val startTime: LocalTime = LocalTime.of(9, 0),
    val endTime: LocalTime = LocalTime.of(10, 0),
    val color: CalendarEventColor = CalendarEventColor.PEACOCK,
    val location: String = "",
    val notes: String = "",
    val reminderMinutes: Int? = 10,
) {
    fun normalized(): CalendarEvent {
        val safeEndDate = if (endDate.isBefore(date)) date else endDate
        val safeEndTime = if (safeEndDate == date && !allDay && !endTime.isAfter(startTime)) {
            startTime.plusHours(1).let { if (it.isBefore(startTime)) LocalTime.of(23, 59) else it }
        } else {
            endTime
        }
        val safeReminder = reminderMinutes?.takeIf { it >= 0 }
        return copy(
            title = title.trim(),
            endDate = safeEndDate,
            endTime = safeEndTime,
            location = location.trim(),
            notes = notes.trim(),
            reminderMinutes = safeReminder,
        )
    }

    fun occursOn(day: LocalDate): Boolean =
        !day.isBefore(date) && !day.isAfter(endDate)

    fun startDateTime(zone: ZoneId): ZonedDateTime {
        val t = if (allDay) LocalTime.of(9, 0) else startTime
        return ZonedDateTime.of(date, t, zone)
    }

    fun reminderTriggerTime(zone: ZoneId): ZonedDateTime? {
        val minutes = reminderMinutes ?: return null
        return startDateTime(zone).minusMinutes(minutes.toLong())
    }
}

/** Sorts all-day events first, then chronological by start time and title. */
fun List<CalendarEvent>.sortedForDay(): List<CalendarEvent> = sortedWith(
    compareBy<CalendarEvent>(
        { !it.allDay },
        { if (it.allDay) LocalTime.MIN else it.startTime },
        { it.title.lowercase() },
        { it.id },
    ),
)

fun List<CalendarEvent>.eventsOn(day: LocalDate): List<CalendarEvent> =
    filter { it.occursOn(day) }.sortedForDay()
