package app.expressiveclock.data

import app.expressiveclock.core.Alarm
import app.expressiveclock.core.WorldCity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.json.JSONObject

class ClockBackupTest {
    private val cities = listOf(
        WorldCity(ZoneId.of("Asia/Kathmandu"), "Kathmandu", "Nepal"),
        WorldCity(ZoneId.of("Pacific/Chatham"), "Waitangi", "New Zealand"),
    )
    private val alarm = Alarm(8, LocalTime.of(9, 0), "Test", setOf(DayOfWeek.MONDAY),
        soundUri = "content://old-device/sound", snoozedUntilMillis = 50_000)
    private val backup = ClockBackup(
        ClockSettings(
            alarms = AlarmSettings(volumeRamp = AlarmVolumeRamp.FIVE_SECONDS),
            timers = TimerSettings(presets = listOf(TimerPreset(60, "Tea"), TimerPreset(120), TimerPreset(300, "Pasta"), TimerPreset(600)), keepScreenAwake = true),
            keepStopwatchAwake = true,
            stopwatchShowHours = true,
        ),
        listOf(alarm), cities,
        listOf(WidgetConfig(type = WidgetType.DIGITAL, backgroundOpacity = 35,
            worldZone = "Asia/Kathmandu", worldCity = "Kathmandu")),
    )

    @Test fun roundTripPreservesPortableDataWithoutSnoozeState() {
        val restored = ClockBackupCodec.read(ClockBackupCodec.encode(backup).byteInputStream())
        assertEquals(cities, restored.cities)
        assertEquals(backup.settings.timers, restored.settings.timers)
        assertEquals(5, restored.settings.alarms.volumeRamp.seconds)
        assertTrue(restored.settings.keepStopwatchAwake)
        assertTrue(restored.settings.stopwatchShowHours)
        assertEquals(backup.widgetStyles, restored.widgetStyles)
        assertEquals(alarm.copy(snoozedUntilMillis = null), restored.alarms.single())
    }

    @Test fun olderBackupWithoutStopwatchFormatUsesTotalMinutes() {
        val legacy = JSONObject(ClockBackupCodec.encode(backup))
        legacy.getJSONObject("settings").remove("stopwatchShowHours")
        assertFalse(ClockBackupCodec.decode(legacy.toString()).settings.stopwatchShowHours)
    }

    @Test fun invalidFilesAndUnknownVersionsAreRejected() {
        val valid = ClockBackupCodec.encode(backup)
        assertFails { ClockBackupCodec.decode(valid.dropLast(3)) }
        assertFails { ClockBackupCodec.decode(valid + "{}") }
        for (version in listOf(0, 2)) {
            assertFails { ClockBackupCodec.decode(JSONObject(valid).put("version", version).toString()) }
        }
        val corrupt = JSONObject(valid)
        corrupt.getJSONArray("cities").getJSONObject(0).put("zone", "Invalid/Zone")
        assertFails { ClockBackupCodec.decode(corrupt.toString()) }
    }

    @Test fun restoreDropsUnavailableSoundAndDisablesExpiredDatedAlarm() {
        val dated = alarm.copy(days = emptySet(), specificDate = LocalDate.of(2026, 1, 2))
        val now = ZonedDateTime.parse("2026-03-01T12:00:00Z")
        val restored = backup.copy(alarms = listOf(dated, alarm.copy(id = 9))).forRestore(now) { false }
        assertFalse(restored.alarms[0].enabled)
        assertNull(restored.alarms[0].soundUri)
        assertNull(restored.alarms[1].snoozedUntilMillis)
        assertTrue(restored.alarms[1].nextFire(now)!!.isAfter(now))
    }
}
