package app.expressiveclock.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.TimerState
import app.expressiveclock.core.normalizedTimerName
import app.expressiveclock.core.withAddedSeconds
import app.expressiveclock.ui.screens.movePreset
import kotlin.test.assertFailsWith
import java.time.Duration
import org.json.JSONObject
import org.junit.Test
import kotlin.test.assertEquals

class TimerPresetPersistenceTest {
    @Test fun migratesNamedLegacySlotsInPlace() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("timerPresetSeconds") to "60,120,120,45",
            stringPreferencesKey("timerPresetNames") to """["Tea","","Coffee","Stretch"]""",
        )
        assertEquals(
            listOf(TimerPreset(60, "Tea"), TimerPreset(120), TimerPreset(120, "Coffee"), TimerPreset(45, "Stretch"))
                .mapIndexed { index, preset -> preset.copy(id = legacyTimerPresetId(index)) },
            prefs.toSettings().timers.presets,
        )
    }

    @Test fun savesReorderedCollectionAndAllowsEmptyCollection() {
        val prefs = mutablePreferencesOf()
        val coffee = TimerPreset(30, "Coffee")
        val presets = (DEFAULT_TIMER_PRESETS + coffee).movePreset(4, 1)
        prefs.writeSettings(ClockSettings(timers = TimerSettings(presets = presets)))
        assertEquals(coffee, presets[1])
        assertEquals(presets, prefs.toSettings().timers.presets)
        prefs.writeSettings(ClockSettings(timers = TimerSettings(presets = emptyList())))
        assertEquals(emptyList(), prefs.toSettings().timers.presets)
    }

    @Test fun backupRoundTripsLegacyExpandedAndEmptyCollections() {
        val presets = listOf(TimerPreset(60, "Tea"), TimerPreset(60), TimerPreset(90, "Coffee"), TimerPreset(45))
        val legacy = ClockBackupCodec.encode(ClockBackup(ClockSettings(), emptyList(), emptyList()))
        val root = JSONObject(legacy)
        root.getJSONObject("settings").apply {
            put("timerPresetSeconds", "60,60,90,45")
            put("timerPresetNames", """["Tea","","Coffee",""]""")
            remove("timerPresetIds")
        }
        assertEquals(presets.mapIndexed { index, preset -> preset.copy(id = legacyTimerPresetId(index)) },
            ClockBackupCodec.decode(root.toString()).settings.timers.presets)

        for (collection in listOf(presets + TimerPreset(180, "Pasta"), emptyList())) {
            val record = ClockBackup(ClockSettings(timers = TimerSettings(presets = collection)), emptyList(), emptyList())
            assertEquals(collection, ClockBackupCodec.decode(ClockBackupCodec.encode(record)).settings.timers.presets)
        }
    }

    @Test fun duplicateDurationsHaveIndependentIdentitiesAcrossEditsAndPersistence() {
        val first = TimerPreset(60)
        val second = TimerPreset(60)
        val edited = second.copy(seconds = 90, name = "Tea")
        val prefs = mutablePreferencesOf()
        prefs.writeSettings(ClockSettings(timers = TimerSettings(presets = listOf(first, edited))))
        assertEquals(listOf(first.id, second.id), prefs.toSettings().timers.presets.map(TimerPreset::id))
        kotlin.test.assertNotEquals(first.id, second.id)
    }

    @Test fun activeTimerMigrationAndAdjustmentsKeepNameAndOriginalDuration() {
        val duration = Duration.ofSeconds(25)
        val timer = ClockTimer(7, normalizedTimerName(" Coffee "), duration, TimerState.RUNNING, 30_000)
        val oldJson = JSONObject(encodeTimer(timer)).apply { remove("original") }
        val migrated = checkNotNull(parseTimer(oldJson.toString()))
        assertEquals(timer, migrated)
        val extended = migrated.withAddedSeconds(10)
        val restored = checkNotNull(parseTimer(encodeTimer(extended.copy(state = TimerState.PAUSED))))
        assertEquals("Coffee", restored.label)
        assertEquals(duration, restored.originalDuration)
        assertEquals(Duration.ofSeconds(35), restored.total)
        assertEquals("Timer", normalizedTimerName(" "))
    }

    @Test fun presetsRequirePositiveRepresentableDuration() {
        assertFailsWith<IllegalArgumentException> { TimerPreset(0) }
        assertFailsWith<IllegalArgumentException> { TimerPreset(MAX_TIMER_PRESET_SECONDS + 1) }
        assertEquals(359_999, TimerPreset(MAX_TIMER_PRESET_SECONDS).seconds)
    }
}
