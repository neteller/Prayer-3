package app.expressiveclock.data

import app.expressiveclock.alarm.Notifications
import app.expressiveclock.ui.theme.Palette
import java.time.DayOfWeek

/**
 * Every preference the app has, in one tree.
 *
 * Grouped by feature, then surfaced from one persistent app-wide settings sheet. This keeps the
 * navigation affordance consistent while leaving room to add more preferences later.
 */
data class ClockSettings(
    val alarms: AlarmSettings = AlarmSettings(),
    val world: WorldClockSettings = WorldClockSettings(),
    val timers: TimerSettings = TimerSettings(),
    val theme: ThemeSettings = ThemeSettings(),
    val defaultStartupPage: DefaultStartupPage = DefaultStartupPage.ALARMS,
    val hasCompletedInitialSetup: Boolean = false,
    val keepStopwatchAwake: Boolean = false,
    val stopwatchShowHours: Boolean = false,
    val hourlyChimeEnabled: Boolean = false,
    val lastPrimaryPage: DefaultStartupPage = DefaultStartupPage.ALARMS,
    val updates: UpdateSettings = UpdateSettings(),
)

data class UpdateSettings(
    val repo: String = app.expressiveclock.update.DEFAULT_UPDATE_REPO,
    val autoCheck: Boolean = true,
    val lastCheckMillis: Long = 0L,
    val notifiedTag: String = "",
    val lastSeenVersionCode: Int = 0,
)

data class AlarmSettings(
    /** How long a ringing alarm keeps ringing before it gives up. */
    /** Minutes a ringing alarm keeps going before it gives up. **0 means never.** */
    val silenceAfterMinutes: Int = 10,
    val snoozeMinutes: Int = 10,
    val hourFormat: HourFormat = HourFormat.SYSTEM,
    val weekStart: WeekStart = WeekStart.SYSTEM,
    val showLabels: Boolean = true,
    val volumeRamp: AlarmVolumeRamp = AlarmVolumeRamp.OFF,
)

enum class AlarmVolumeRamp(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    FIVE_SECONDS(5, "5 seconds"),
    TEN_SECONDS(10, "10 seconds"),
    SHORT(15, "15 seconds"),
    MEDIUM(30, "30 seconds"),
    LONG(60, "1 minute"),
    EXTRA_LONG(120, "2 minutes");

    val summary: String get() = if (this == OFF) label else "Increase volume over $label"
}

enum class WorldClockStyle(val label: String) { ANALOGUE("Analogue"), DIGITAL("Digital") }

data class WorldClockSettings(
    val defaultStyle: WorldClockStyle = WorldClockStyle.ANALOGUE,
    val deleteTutorialShown: Boolean = false,
    val showSeconds: Boolean = false,
    val hourFormat: HourFormat = HourFormat.SYSTEM,
)

data class TimerSettings(
    /** A `content://` ringtone URI, or null for the system default alarm sound. */
    val soundUri: String? = null,
    val vibrate: Boolean = true,
    val keepScreenAwake: Boolean = false,
    val presets: List<TimerPreset> = DEFAULT_TIMER_PRESETS,
    val incrementSeconds: Int = DEFAULT_TIMER_INCREMENT_SECONDS,
    val backgroundIncrementSeconds: Int = DEFAULT_BACKGROUND_TIMER_INCREMENT_SECONDS,
)

const val DEFAULT_TIMER_INCREMENT_SECONDS = 10
const val DEFAULT_BACKGROUND_TIMER_INCREMENT_SECONDS = 60
internal val TIMER_INCREMENT_RANGE = 1..59_999

internal fun parseTimerIncrement(minutes: String, seconds: String): Int? {
    val m = (minutes.ifEmpty { "0" }).toIntOrNull() ?: return null
    val s = (seconds.ifEmpty { "0" }).toIntOrNull() ?: return null
    if (m !in 0..999 || s !in 0..59) return null
    return (m * 60 + s).takeIf { it in TIMER_INCREMENT_RANGE }
}

internal fun formatTimerIncrement(seconds: Int): String {
    val minutes = seconds / 60
    val remainder = seconds % 60
    return when {
        minutes == 0 -> "${remainder}s"
        remainder == 0 -> "${minutes}m"
        else -> "${minutes}m ${remainder}s"
    }
}

internal const val MAX_TIMER_PRESET_SECONDS = 359_999

data class TimerPreset(
    val seconds: Int,
    val name: String = "",
    val id: String = java.util.UUID.randomUUID().toString(),
) {
    init {
        require(seconds in 1..MAX_TIMER_PRESET_SECONDS)
    }
}

internal fun legacyTimerPresetId(index: Int): String = "legacy-$index"

val DEFAULT_TIMER_PRESETS = listOf(60, 120, 300, 600).mapIndexed { index, seconds ->
    TimerPreset(seconds, id = legacyTimerPresetId(index))
}
const val SILENT = "silent"

fun formatPresetLabel(seconds: Int): String = when {
    seconds >= 3600 && seconds % 3600 == 0 -> "${seconds / 3600}h"
    seconds >= 3600 -> buildString {
        append("${seconds / 3600}h")
        val minutes = seconds / 60 % 60
        if (minutes != 0) append(" ${minutes}m")
        if (seconds % 60 != 0) append(" ${seconds % 60}s")
    }
    seconds >= 60 && seconds % 60 == 0 -> "${seconds / 60} min"
    seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
    else -> "${seconds}s"
}

const val FACTORY_OVERLAY_OFFSET_X = 0
const val FACTORY_OVERLAY_OFFSET_Y = 9
const val FACTORY_OVERLAY_WIDTH_OFFSET = -43
const val FACTORY_OVERLAY_HEIGHT_OFFSET = 1

data class ThemeSettings(
    /**
     * Wallpaper colour is the default, per the platform's own guidance: a clock is a background
     * app and should look like it belongs to the phone rather than to itself. [palette] is what it
     * falls back to when dynamic colour is off, or unavailable below API 31.
     */
    val dynamicColor: Boolean = true,
    val palette: Palette = Palette.CONCEPT,
    val darkMode: DarkMode = DarkMode.SYSTEM,
    val amoledBlack: Boolean = false,
    val dynamicIsland: Boolean = false,
    val overlayProfiles: Map<IslandProfile, IslandCalibration> = emptyMap(),
    val overlayOffsetX: Int = FACTORY_OVERLAY_OFFSET_X,
    val overlayOffsetY: Int = FACTORY_OVERLAY_OFFSET_Y,
    val overlayWidthOffset: Int = FACTORY_OVERLAY_WIDTH_OFFSET,
    val overlayHeightOffset: Int = FACTORY_OVERLAY_HEIGHT_OFFSET,
)

enum class DarkMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

enum class HourFormat(val label: String) { SYSTEM("System default"), H12("12-hour"), H24("24-hour") }

enum class WeekStart(val label: String, val day: DayOfWeek?) {
    SYSTEM("System default", null),
    SATURDAY("Saturday", DayOfWeek.SATURDAY),
    SUNDAY("Sunday", DayOfWeek.SUNDAY),
    MONDAY("Monday", DayOfWeek.MONDAY),
}

enum class DefaultStartupPage(val label: String, val tabKey: String) {
    PRAYERS("Prayers", Notifications.TAB_PRAYERS),
    ALARMS("Alarms", Notifications.TAB_ALARMS),
    CALENDAR("Calendar", Notifications.TAB_CALENDAR),
    WORLD("World Clock", "world"),
    TIMER("Timer", Notifications.TAB_TIMERS),
    STOPWATCH("Stopwatch", Notifications.TAB_STOPWATCH),
    LAST_USED("Last used", "");

    companion object {
        fun fromName(name: String?): DefaultStartupPage {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ALARMS
        }
    }
}

/**
 * The seven weekday letters, rotated to start on [start].
 *
 * The alarm tile draws these, so the setting has to reach all the way into the grid rather than
 * only into a picker. An app that starts the week on Monday in the editor and on Sunday in the
 * tile is worse than one that never offered the choice.
 */
fun WeekStart.order(systemFirstDay: DayOfWeek): List<DayOfWeek> {
    val first = day ?: systemFirstDay
    return (0..6).map { DayOfWeek.of((first.value - 1 + it) % 7 + 1) }
}
