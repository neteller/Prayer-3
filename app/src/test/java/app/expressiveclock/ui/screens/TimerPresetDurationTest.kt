package app.expressiveclock.ui.screens

import app.expressiveclock.data.MAX_TIMER_PRESET_SECONDS
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class TimerPresetDurationTest {
    @Test fun acceptsBoundariesAndTreatsEmptyFieldsAsZero() {
        assertEquals(0, parsePresetWheelValue("", 5999))
        assertEquals(9, parsePresetWheelValue("09", 59))
        assertEquals(12_300, parsePresetDuration("205", ""))
        assertEquals(59, parsePresetDuration("", "59"))
        assertEquals(MAX_TIMER_PRESET_SECONDS, parsePresetDuration("5999", "59"))
    }

    @Test fun rejectsInvalidDurationsWithoutClampingOrCarrying() {
        for (invalid in listOf("6000", "00000", "-3", "1.5", " 12", "ab")) {
            assertNull(parsePresetDuration(invalid, "01"))
        }
        for (invalid in listOf("60", "99", "059", "-1")) {
            assertNull(parsePresetDuration("01", invalid))
        }
        assertNull(parsePresetDuration("", ""))
        assertNull(parsePresetDuration("00", "00"))
    }
}
