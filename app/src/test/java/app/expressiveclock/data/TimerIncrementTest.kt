package app.expressiveclock.data

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimerIncrementTest {
    @Test fun missingOrInvalidSettingsUseSurfaceDefaults() {
        val preferences = mutablePreferencesOf(intPreferencesKey("backgroundTimerIncrementSeconds") to 0)
        val timers = preferences.toSettings().timers
        assertEquals(10, timers.incrementSeconds)
        assertEquals(60, timers.backgroundIncrementSeconds)
    }

    @Test fun screenAndBackgroundIncrementsRoundTripIndependently() {
        val preferences = mutablePreferencesOf()
        val timers = TimerSettings(incrementSeconds = 5, backgroundIncrementSeconds = 300)
        preferences.writeSettings(ClockSettings(timers = timers))
        assertEquals(timers, preferences.toSettings().timers)
    }

    @Test fun incrementInputRequiresPositiveTimeAndValidFields() {
        assertEquals(5, parseTimerIncrement("", "5"))
        assertEquals(90, parseTimerIncrement("1", "30"))
        assertEquals(59_999, parseTimerIncrement("999", "59"))
        assertNull(parseTimerIncrement("0", "0"))
        assertNull(parseTimerIncrement("1", "60"))
        assertNull(parseTimerIncrement("1000", "00"))
        assertNull(parseTimerIncrement("1", "a"))
    }

    @Test fun labelsUseCompactUnits() {
        assertEquals(listOf("10s", "30s", "1m", "1m 30s", "5m"),
            listOf(10, 30, 60, 90, 300).map(::formatTimerIncrement))
    }
}
