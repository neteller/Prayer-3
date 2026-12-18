package app.expressiveclock.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime
import java.util.Locale

class AlarmTimeTextTest {
    @Test fun formatsRepresentativeTimes() {
        listOf(
            Triple("00:00", "12:00", "AM"),
            Triple("06:40", "6:40", "AM"),
            Triple("12:00", "12:00", "PM"),
            Triple("13:05", "1:05", "PM"),
            Triple("23:59", "11:59", "PM"),
        ).forEach { (military, digits, meridiem) ->
            val time = LocalTime.parse(military)
            assertEquals(AlarmTimeText(military, ""), alarmTimeText(time, true, Locale.US))
            assertEquals(AlarmTimeText(digits, meridiem), alarmTimeText(time, false, Locale.US))
        }
    }
}
