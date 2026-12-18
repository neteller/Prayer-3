package app.expressiveclock.data

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Test

class PassOneSettingsTest {
    @Test fun stopwatchHoursDefaultsOffAndRoundTrips() {
        val prefs = mutablePreferencesOf()
        assertEquals(false, prefs.toSettings().stopwatchShowHours)
        prefs.writeSettings(ClockSettings(stopwatchShowHours = true))
        assertEquals(true, prefs.toSettings().stopwatchShowHours)
    }

    @Test fun freshInstallUsesSystemTimeAndLeavesRampingOff() {
        val settings = mutablePreferencesOf().toSettings()
        assertEquals(HourFormat.SYSTEM, settings.alarms.hourFormat)
        assertEquals(AlarmVolumeRamp.OFF, settings.alarms.volumeRamp)
        assertEquals(DefaultStartupPage.ALARMS, settings.lastPrimaryPage)
    }

    @Test fun legacyExplicitAlarmFormatSurvivesMigration() {
        val key = booleanPreferencesKey("alarmCards24Hour")
        assertEquals(HourFormat.H12, mutablePreferencesOf(key to false).toSettings().alarms.hourFormat)
        assertEquals(HourFormat.H24, mutablePreferencesOf(key to true).toSettings().alarms.hourFormat)
    }

    @Test fun savedPrimaryPageAndStartupPolicyRoundTripIndependently() {
        for (page in DefaultStartupPage.entries.filter { it != DefaultStartupPage.LAST_USED }) {
            val prefs = mutablePreferencesOf()
            val saved = ClockSettings(defaultStartupPage = DefaultStartupPage.LAST_USED, lastPrimaryPage = page,
                alarms = AlarmSettings(volumeRamp = AlarmVolumeRamp.EXTRA_LONG))
            prefs.writeSettings(saved)
            val restored = prefs.toSettings()
            assertEquals(saved.defaultStartupPage, restored.defaultStartupPage)
            assertEquals(page, restored.lastPrimaryPage)
            assertEquals(saved.alarms.volumeRamp, restored.alarms.volumeRamp)
        }
        val key = stringPreferencesKey("lastPrimaryPage")
        for (invalid in listOf("invalid", "LAST_USED")) {
            assertEquals(DefaultStartupPage.ALARMS, mutablePreferencesOf(key to invalid).toSettings().lastPrimaryPage)
        }
    }
}
