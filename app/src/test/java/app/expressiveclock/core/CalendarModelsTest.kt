package app.expressiveclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class CalendarModelsTest {

    @Test
    fun normalizedClampsEndDateAndEndTimeAndTrimsStrings() {
        val raw = CalendarEvent(
            id = 1L,
            title = "  Team sync  ",
            date = LocalDate.of(2026, 12, 18),
            endDate = LocalDate.of(2026, 12, 17),
            allDay = false,
            startTime = LocalTime.of(14, 0),
            endTime = LocalTime.of(13, 0),
            location = "  Room A ",
            notes = "  Bring notes ",
            reminderMinutes = -5,
        )
        val normalized = raw.normalized()
        assertEquals("Team sync", normalized.title)
        assertEquals(LocalDate.of(2026, 12, 18), normalized.endDate)
        assertEquals(LocalTime.of(15, 0), normalized.endTime)
        assertEquals("Room A", normalized.location)
        assertEquals("Bring notes", normalized.notes)
        assertNull(normalized.reminderMinutes)
    }

    @Test
    fun multiDayOccursOnInclusiveRange() {
        val event = CalendarEvent(
            id = 2L,
            title = "Conference",
            date = LocalDate.of(2026, 12, 10),
            endDate = LocalDate.of(2026, 12, 12),
            allDay = true,
        )
        assertFalse(event.occursOn(LocalDate.of(2026, 12, 9)))
        assertTrue(event.occursOn(LocalDate.of(2026, 12, 10)))
        assertTrue(event.occursOn(LocalDate.of(2026, 12, 11)))
        assertTrue(event.occursOn(LocalDate.of(2026, 12, 12)))
        assertFalse(event.occursOn(LocalDate.of(2026, 12, 13)))
    }

    @Test
    fun eventsOnSortsAllDayFirstThenChronological() {
        val d = LocalDate.of(2026, 12, 18)
        val morning = CalendarEvent(1L, "Standup", d, startTime = LocalTime.of(9, 0), endTime = LocalTime.of(9, 30))
        val afternoon = CalendarEvent(2L, "Lunch", d, startTime = LocalTime.of(12, 30), endTime = LocalTime.of(13, 30))
        val holiday = CalendarEvent(3L, "Holiday", d, allDay = true)
        val otherDay = CalendarEvent(4L, "Other", d.plusDays(1), allDay = true)

        val result = listOf(afternoon, otherDay, morning, holiday).eventsOn(d)
        assertEquals(listOf(3L, 1L, 2L), result.map { it.id })
    }

    @Test
    fun reminderTriggerSubtractsLeadMinutes() {
        val zone = ZoneId.of("UTC")
        val event = CalendarEvent(
            id = 5L,
            title = "Dentist",
            date = LocalDate.of(2026, 12, 20),
            startTime = LocalTime.of(10, 30),
            endTime = LocalTime.of(11, 0),
            reminderMinutes = 30,
        )
        val trigger = event.reminderTriggerTime(zone)
        assertEquals(LocalTime.of(10, 0), trigger?.toLocalTime())
        assertEquals(LocalDate.of(2026, 12, 20), trigger?.toLocalDate())
    }
}
