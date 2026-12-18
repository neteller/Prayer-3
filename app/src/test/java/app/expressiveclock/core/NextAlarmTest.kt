package app.expressiveclock.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NextAlarmTest {
    private val now = ZonedDateTime.parse("2026-11-16T18:00:00Z")
    private val morning = Alarm(1, LocalTime.of(7, 0))
    private val evening = Alarm(2, LocalTime.of(20, 30))

    @Test fun selectsActualOccurrenceAndIgnoresDisabledAlarms() {
        assertNull(listOf(morning.copy(enabled = false)).nextAlarmOccurrence(now)?.time)
        assertEquals(now.plusHours(2).plusMinutes(30), listOf(morning, evening).nextAlarmOccurrence(now)?.time)
        assertEquals(now.plusHours(13), listOf(morning, evening.copy(enabled = false)).nextAlarmOccurrence(now)?.time)
    }

    @Test fun snoozeReplacesRegularTimeAndExpiredDateStaysExpired() {
        val snooze = now.plusMinutes(3)
        val snoozed = morning.copy(label = "Gym", snoozedUntilMillis = snooze.toInstant().toEpochMilli())
        val expired = evening.copy(specificDate = now.toLocalDate().minusDays(1))
        assertEquals(
            NextAlarmOccurrence(snoozed, snooze),
            listOf(expired, snoozed).nextAlarmOccurrence(now),
        )
        assertNull(listOf(expired).nextAlarmOccurrence(now)?.time)
    }

    @Test fun nextWeekdayAndSkippedWeeklyDateUseLocalCalendar() {
        val friday = morning.copy(days = setOf(DayOfWeek.FRIDAY))
        val next = now.plusDays(4).withHour(7)
        assertEquals(next, listOf(friday).nextAlarmOccurrence(now)?.time)
        val skipped = friday.copy(skippedOccurrenceDate = next.toLocalDate())
        assertEquals(next.plusWeeks(1), listOf(skipped).nextAlarmOccurrence(now)?.time)
    }

    @Test fun springGapOnlyShiftsTheOccurrenceInsideTheGap() {
        val before = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, ZoneId.of("America/New_York"))
        val gap = morning.copy(time = LocalTime.of(2, 30), days = setOf(DayOfWeek.SUNDAY))
        assertEquals(LocalTime.of(3, 30), gap.nextFire(before)?.toLocalTime())
        val skipped = gap.copy(skippedOccurrenceDate = before.toLocalDate())
        assertEquals(LocalTime.of(2, 30), skipped.nextFire(before)?.toLocalTime())
        val nextDay = gap.copy(days = emptySet()).nextFire(before.withHour(4))
        assertEquals(LocalTime.of(2, 30), nextDay?.toLocalTime())
    }

    @Test fun fallOverlapDoesNotRingAgainAtTheLaterOffset() {
        val zone = ZoneId.of("America/New_York")
        val first = ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, zone)
        val alarm = morning.copy(time = first.toLocalTime(), days = setOf(DayOfWeek.SUNDAY))
        assertEquals(first, alarm.nextFire(first.minusMinutes(1)))
        assertEquals(first.plusWeeks(1), alarm.nextFire(first.plusMinutes(35)))
    }

    @Test fun durationPartsSwitchFromMinutesToHoursToDays() {
        assertEquals(AlarmCountdownParts(0, 0, 0), Duration.ofSeconds(59).toAlarmCountdownParts())
        assertEquals(AlarmCountdownParts(0, 0, 1), Duration.ofMinutes(1).toAlarmCountdownParts())
        assertEquals(AlarmCountdownParts(0, 17, 12), Duration.ofMinutes(1032).toAlarmCountdownParts())
        assertEquals(AlarmCountdownParts(1, 4, 0), Duration.ofMinutes(1739).toAlarmCountdownParts())
        assertEquals(AlarmCountdownParts(3, 2, 0), Duration.ofHours(74).toAlarmCountdownParts())
    }
}
