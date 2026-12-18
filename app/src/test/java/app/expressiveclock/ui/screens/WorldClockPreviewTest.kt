package app.expressiveclock.ui.screens

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test
import kotlin.test.assertEquals

class WorldClockPreviewTest {
    @Test fun scrubbingSnapsToQuarterHoursWithinTheSupportedRange() {
        assertEquals(0, snapLookAheadMinutes(-10f))
        assertEquals(0, snapLookAheadMinutes(7.49f))
        assertEquals(15, snapLookAheadMinutes(7.5f))
        assertEquals(1_005, snapLookAheadMinutes(999f))
        assertEquals(1_440, snapLookAheadMinutes(1_439f))
        assertEquals(1_440, snapLookAheadMinutes(1_500f))
    }

    @Test fun digitMotionSkipsRapidStepsAndResumesAfterSlowingDown() {
        val cadence = LookAheadScrubCadence()
        assertEquals(LookAheadDigitMotion(1, 104), cadence.step(15, 0))
        assertEquals(LookAheadDigitMotion(1, 0), cadence.step(15, 30))
        assertEquals(LookAheadDigitMotion(-1, 0), cadence.step(-15, 60))
        assertEquals(LookAheadDigitMotion(-1, 0), cadence.step(-15, 260))
        assertEquals(LookAheadDigitMotion(-1, 0), cadence.step(-15, 460))
        val easedBack = cadence.step(-15, 660)
        assertEquals(-1, easedBack.direction)
        kotlin.test.assertTrue(easedBack.duration in 80..103)
        assertEquals(0, cadence.step(90, 860).duration)
        cadence.reset()
        assertEquals(LookAheadDigitMotion(-1, 104), cadence.step(-15, 900))
    }

    @Test fun utilityMorphEasesContractionAndReversesFromTheRenderedFrame() {
        val open = LookAheadMotionFrame(1f, 1f)
        val closed = LookAheadMotionFrame(0f, 0f)
        val closing = open.towards(false, .25f)
        assertEquals(.8964844f, closing.shell, .0001f)
        kotlin.test.assertTrue(closing.content < closing.shell)
        assertEquals(closing, closing.towards(true, 0f))
        assertEquals(open, closing.towards(true, 1f))
        assertEquals(closed, open.towards(false, 1f))
    }

    @Test fun fractionalTimezoneAndDateRolloverUseTheSameInstant() {
        val anchor = Instant.parse("2026-12-16T17:45:00Z").toEpochMilli()
        val future = Instant.ofEpochMilli(worldPreviewTime(anchor, 30))
        assertEquals(LocalDateTime.parse("2026-12-17T00:00"), future.atZone(ZoneId.of("Asia/Kathmandu")).toLocalDateTime())
        assertEquals(LocalDateTime.parse("2026-12-16T10:15"), future.atZone(ZoneId.of("America/Los_Angeles")).toLocalDateTime())
        assertEquals(anchor, worldPreviewTime(anchor, 0))
        assertEquals(Instant.parse("2026-12-16T17:30:00Z").toEpochMilli(), worldPreviewTime(anchor, -15))
    }

    @Test fun cityMovesPreserveIdentityAndLeaveTheCommittedOrderAvailableForCancellation() {
        val committed = listOf("san-francisco", "london", "tokyo", "delhi")
        val draft = committed.moveCity(0, 2).moveCity(3, 0)
        assertEquals(listOf("delhi", "london", "tokyo", "san-francisco"), draft)
        assertEquals(listOf("san-francisco", "london", "tokyo", "delhi"), committed)
        assertEquals(draft, draft.moveCity(0, -1))
    }

    @Test fun previewAcrossSpringForwardSkipsTheMissingHour() {
        val before = Instant.parse("2026-03-08T09:45:00Z").toEpochMilli()
        val preview = Instant.ofEpochMilli(worldPreviewTime(before, 30))
        val local = preview.atZone(ZoneId.of("America/Los_Angeles"))
        assertEquals(LocalDateTime.parse("2026-03-08T03:15"), local.toLocalDateTime())
        assertEquals("-07:00", local.offset.id)
    }
}
