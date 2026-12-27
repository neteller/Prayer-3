package app.expressiveclock.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.expressiveclock.core.Alarm
import app.expressiveclock.core.CalendarEvent
import app.expressiveclock.core.CalendarEventColor
import app.expressiveclock.core.normalizedSchedule
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.Lap
import app.expressiveclock.core.Stopwatch
import app.expressiveclock.core.PRAYER_OFFSET_MAX
import app.expressiveclock.core.PRAYER_OFFSET_STEP
import app.expressiveclock.core.PRAYER_TIME_ADJUST_MAX
import app.expressiveclock.core.PRAYER_TIME_ADJUST_MIN
import app.expressiveclock.core.PrayerConfig
import app.expressiveclock.core.PrayerLocation
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.core.snapPrayerOffset
import app.expressiveclock.core.snapPreAlertOffset
import app.expressiveclock.core.TimerState
import app.expressiveclock.core.WorldCity
import app.expressiveclock.ui.theme.Palette
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import app.expressiveclock.core.withAddedSeconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.prefsDelegate: DataStore<Preferences> by preferencesDataStore("clock")

private suspend fun Context.unlockedPrefs(): DataStore<Preferences> {
    credentialUnlocks().first { it }
    check(credentialStorageAvailable())
    return prefsDelegate
}
private const val TIMER_PRESET_SCHEMA_VERSION = 3
private val lastPrimaryPageKey = stringPreferencesKey("lastPrimaryPage")

/**
 * Everything that has to survive the process.
 *
 * Preferences DataStore rather than Room: the whole dataset is a handful of alarms, a handful of
 * cities and two dozen scalars, and none of it is queried; it is read once at start and written
 * whole. A database would add a schema, a migration story and a code generator to store what fits
 * in a few kilobytes of JSON.
 *
 * Alarms and cities are JSON *strings* inside the preference file, using `org.json`, which is in
 * the platform. Adding kotlinx-serialization for two record types would be a plugin, a dependency
 * and a compiler step to save about forty lines.
 *
 * Reads are cold flows. Writes are suspending and atomic per call, so a crash mid-write leaves the
 * previous state rather than half of the new one. For the alarm list that is the difference between
 * an alarm that does not ring and an alarm list that cannot be parsed.
 */
class ClockStore(private val context: Context) {
    // Do not initialize DataStore from Application/overlay collectors during Direct Boot.
    private val preferences = afterCredentialUnlock(context.credentialUnlocks()) {
        check(context.credentialStorageAvailable())
        context.prefsDelegate.data
    }

    val settings: Flow<ClockSettings> = preferences.map { it.toSettings() }
    // DataStore emits the entire preference file, including after a tab selection.
    // Decode a session or list only when its stored value actually changes.
    val alarms: Flow<List<Alarm>> = preferences.map { it[KEY_ALARMS] }.distinctUntilChanged()
        .map { it?.let(::parseAlarms) ?: SEED_ALARMS }
    val cities: Flow<List<WorldCity>> = preferences.map { it[KEY_CITIES] }.distinctUntilChanged()
        .map { it?.let(::parseCities) ?: SEED_CITIES }
    val timer: Flow<ClockTimer?> = preferences.map { it[KEY_TIMER] }.distinctUntilChanged()
        .map { it?.let(::parseTimer) }
    val stopwatch: Flow<Stopwatch> = preferences.map { it[KEY_STOPWATCH] }.distinctUntilChanged()
        .map { it?.let(::parseStopwatch) ?: Stopwatch() }
    val prayerSettings: Flow<PrayerSettings> = preferences.map { it[KEY_PRAYER_SETTINGS] }.distinctUntilChanged()
        .map { it?.let(::parsePrayerSettings) ?: PrayerSettings() }
    val calendarEvents: Flow<List<CalendarEvent>> = preferences.map { it[KEY_CALENDAR_EVENTS] }.distinctUntilChanged()
        .map { it?.let(::parseCalendarEvents) ?: emptyList() }

    internal suspend fun startupState(): Pair<ClockSettings, Stopwatch> {
        val snapshot = preferences.first()
        return snapshot.toSettings() to snapshot.toStopwatch()
    }

    private fun Preferences.toStopwatch(): Stopwatch =
        this[KEY_STOPWATCH]?.let(::parseStopwatch) ?: Stopwatch()

    /** A one-shot read, for the receivers and services that have no scope to collect in. */
    suspend fun settingsNow(): ClockSettings = settings.first()
    suspend fun alarmsNow(): List<Alarm> = alarms.first()
    suspend fun timerNow(): ClockTimer? = timer.first()
    internal suspend fun stopwatchNow(): Stopwatch = stopwatch.first()
    suspend fun prayerSettingsNow(): PrayerSettings = prayerSettings.first()
    suspend fun calendarEventsNow(): List<CalendarEvent> = calendarEvents.first()

    suspend fun putCalendarEvents(list: List<CalendarEvent>) {
        context.unlockedPrefs().edit { it[KEY_CALENDAR_EVENTS] = encodeCalendarEvents(list) }
    }

    suspend fun updateCalendarEvents(transform: (List<CalendarEvent>) -> List<CalendarEvent>): List<CalendarEvent> {
        var result = emptyList<CalendarEvent>()
        context.unlockedPrefs().edit { p ->
            result = transform(p[KEY_CALENDAR_EVENTS]?.let(::parseCalendarEvents) ?: emptyList())
                .map { it.normalized() }
            p[KEY_CALENDAR_EVENTS] = encodeCalendarEvents(result)
        }
        return result
    }

    suspend fun putPrayerSettings(value: PrayerSettings) {
        context.unlockedPrefs().edit { it[KEY_PRAYER_SETTINGS] = encodePrayerSettings(value) }
    }

    suspend fun updatePrayerSettings(transform: (PrayerSettings) -> PrayerSettings): PrayerSettings {
        var result = PrayerSettings()
        context.unlockedPrefs().edit { p ->
            result = transform(p[KEY_PRAYER_SETTINGS]?.let(::parsePrayerSettings) ?: PrayerSettings())
            p[KEY_PRAYER_SETTINGS] = encodePrayerSettings(result)
        }
        return result
    }

    suspend fun putAlarms(list: List<Alarm>) {
        context.unlockedPrefs().edit { it[KEY_ALARMS] = encodeAlarms(list) }
    }

    suspend fun updateAlarms(transform: (List<Alarm>) -> List<Alarm>): List<Alarm> {
        var result = emptyList<Alarm>()
        context.unlockedPrefs().edit { p ->
            result = transform(p[KEY_ALARMS]?.let(::parseAlarms) ?: SEED_ALARMS).map { it.normalizedSchedule() }
            p[KEY_ALARMS] = encodeAlarms(result)
        }
        return result
    }

    suspend fun putCities(list: List<WorldCity>) {
        context.unlockedPrefs().edit { it[KEY_CITIES] = encodeCities(list) }
    }

    suspend fun updateCities(transform: (List<WorldCity>) -> List<WorldCity>) {
        context.unlockedPrefs().edit { p ->
            val current = p[KEY_CITIES]?.let(::parseCities) ?: SEED_CITIES
            p[KEY_CITIES] = encodeCities(transform(current))
        }
    }

    suspend fun putTimer(t: ClockTimer?) {
        context.unlockedPrefs().edit { p -> if (t == null) p.remove(KEY_TIMER) else p[KEY_TIMER] = encodeTimer(t) }
    }

    internal suspend fun addTimerIncrement(background: Boolean): ClockTimer? {
        val updated = context.unlockedPrefs().edit { preferences ->
            val timer = preferences[KEY_TIMER]?.let(::parseTimer) ?: return@edit
            val seconds = if (background) preferences.backgroundTimerIncrementSeconds()
                else preferences.timerIncrementSeconds()
            val next = timer.withAddedSeconds(seconds.toLong())
            preferences[KEY_TIMER] = encodeTimer(next)
        }
        return updated[KEY_TIMER]?.let(::parseTimer)
    }

    suspend fun putStopwatch(s: Stopwatch) {
        context.unlockedPrefs().edit { it[KEY_STOPWATCH] = encodeStopwatch(s) }
    }

    /** Monotonic ids, so a rescheduled alarm never collides with a PendingIntent request code. */
    suspend fun nextId(): Long {
        var out = 0L
        context.unlockedPrefs().edit { p ->
            out = (p[KEY_NEXT_ID] ?: 100L)
            p[KEY_NEXT_ID] = out + 1
        }
        return out
    }

    /* ── Widgets ────────────────────────────────────────────────────────────────────────── */

    /**
     * One key per widget id, not one blob holding them all.
     *
     * `DataStore.edit` is atomic per call but not across calls, and two config activities can be
     * alive at once, whether that is two widgets dropped in quick succession or a reconfigure
     * racing a pin callback. A shared map would lose the first write. Per-key also makes deletion
     * a `remove` and the orphan sweep a prefix scan.
     */
    fun widgetConfig(id: Int): Flow<WidgetConfig?> =
        preferences.map { p -> p[widgetKey(id)]?.let(::parseWidgetConfig) }

    suspend fun widgetConfigNow(id: Int): WidgetConfig? = widgetConfig(id).first()

    suspend fun putWidgetConfig(id: Int, config: WidgetConfig) {
        context.unlockedPrefs().edit { it[widgetKey(id)] = encodeWidgetConfig(config) }
    }

    /**
     * Also the cancelled-add path: a host that never gets `RESULT_OK` deletes the id and sends
     * `onDeleted`, so one cleanup site covers both and the two cases need not be told apart.
     */
    suspend fun deleteWidgetConfigs(ids: IntArray) {
        context.unlockedPrefs().edit { p -> ids.forEach { p.remove(widgetKey(it)) } }
    }

    /**
     * Restore-from-backup remap. Every removal happens before any write, in one transaction,
     * because an id may appear in both lists and a naive pairwise loop would delete what it just
     * wrote.
     */
    suspend fun remapWidgetConfigs(old: IntArray, new: IntArray) {
        context.unlockedPrefs().edit { p ->
            val carried = old.map { p[widgetKey(it)] }
            old.forEach { p.remove(widgetKey(it)) }
            carried.forEachIndexed { i, value ->
                if (value != null && i < new.size) p[widgetKey(new[i])] = value
            }
        }
    }

    /** Safety net for records whose widget vanished without an `onDeleted` (a restore, a crash). */
    suspend fun sweepWidgetConfigs(liveIds: IntArray) {
        val live = liveIds.toHashSet()
        context.unlockedPrefs().edit { p ->
            p.asMap().keys
                .map { it.name }
                .filter { it.startsWith(WIDGET_PREFIX) }
                .filter { it.removePrefix(WIDGET_PREFIX).toIntOrNull() !in live }
                .forEach { p.remove(stringPreferencesKey(it)) }
        }
    }

    suspend fun update(block: (ClockSettings) -> ClockSettings) {
        context.unlockedPrefs().edit { p -> p.writeSettings(block(p.toSettings())) }
    }

    internal suspend fun rememberPrimaryPage(page: DefaultStartupPage) {
        context.unlockedPrefs().edit { it[lastPrimaryPageKey] = page.name }
    }

    internal val portableWidgetStyles: Flow<List<WidgetConfig>> = preferences.map { snapshot ->
        snapshot[KEY_WIDGET_STYLES]?.let(::parseWidgetStyles).orEmpty()
    }

    internal suspend fun backupSnapshot(): ClockBackup {
        val snapshot = preferences.first()
        val widgetStyles = snapshot.asMap().entries
            .filter { it.key.name.startsWith(WIDGET_PREFIX) }
            .mapNotNull { (it.value as? String)?.let(::parseWidgetConfig) }
        return ClockBackup(
            snapshot.toSettings(),
            snapshot[KEY_ALARMS]?.let(::parseAlarms) ?: SEED_ALARMS,
            snapshot[KEY_CITIES]?.let(::parseCities) ?: SEED_CITIES,
            (snapshot[KEY_WIDGET_STYLES]?.let(::parseWidgetStyles).orEmpty() + widgetStyles).distinct(),
        )
    }

    internal suspend fun restoreBackup(backup: ClockBackup) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            var previous = emptyList<Alarm>()
            var restored = emptyList<Alarm>()
            val prepared = backup.forRestore(java.time.ZonedDateTime.now(), context::canReadBackupSound)
            context.unlockedPrefs().edit { prefs ->
                previous = prefs[KEY_ALARMS]?.let(::parseAlarms) ?: SEED_ALARMS
                val existingSettings = prefs.toSettings()
                var nextId = prefs[KEY_NEXT_ID] ?: 100L
                restored = prepared.alarms.map { it.copy(id = nextId++) }
                prefs[KEY_NEXT_ID] = nextId
                prefs.writeSettings(prepared.settings.copy(
                    hasCompletedInitialSetup = existingSettings.hasCompletedInitialSetup,
                ))
                prefs[KEY_ALARMS] = encodeAlarms(restored)
                prefs[KEY_CITIES] = encodeCities(prepared.cities)
                prefs[KEY_WIDGET_STYLES] = JSONArray().apply {
                    prepared.widgetStyles.distinct().forEach { put(JSONObject(encodeWidgetConfig(it))) }
                }.toString()
            }
            previous.forEach { app.expressiveclock.alarm.AlarmScheduler.cancel(context, it.id) }
            app.expressiveclock.alarm.AlarmScheduler.scheduleAll(context, restored)
            app.expressiveclock.alarm.TimerScheduler.refreshIncrementLabel(context, this@ClockStore)
            app.expressiveclock.widget.ClockWidgetProvider.refreshAll(context)
            app.expressiveclock.widget.DigitalClockWidgetProvider.refreshAll(context)
        }

    private fun parseWidgetStyles(text: String): List<WidgetConfig> = runCatching {
        val rows = JSONArray(text)
        List(rows.length()) { parseWidgetConfig(rows.getJSONObject(it).toString()) }
    }.getOrDefault(emptyList())

    private companion object {
        const val WIDGET_PREFIX = "widget:"
        fun widgetKey(id: Int) = stringPreferencesKey("$WIDGET_PREFIX$id")

        val KEY_WIDGET_STYLES = stringPreferencesKey("portableWidgetStyles")
        val KEY_ALARMS = stringPreferencesKey("alarms")
        val KEY_CITIES = stringPreferencesKey("cities")
        val KEY_TIMER = stringPreferencesKey("timer")
        val KEY_STOPWATCH = stringPreferencesKey("stopwatch")
        val KEY_PRAYER_SETTINGS = stringPreferencesKey("prayerSettings")
        val KEY_CALENDAR_EVENTS = stringPreferencesKey("calendarEvents")
        val KEY_NEXT_ID = longPreferencesKey("nextId")

        val KEY_SILENCE = intPreferencesKey("silenceAfter")
        val KEY_SNOOZE = intPreferencesKey("snooze")
        val KEY_WEEK_START = stringPreferencesKey("weekStart")
        val KEY_SECONDS = booleanPreferencesKey("showSeconds")
        val KEY_HOUR_FORMAT = stringPreferencesKey("hourFormat")
        val KEY_TIMER_SOUND = stringPreferencesKey("timerSound")
        val KEY_TIMER_VIBRATE = booleanPreferencesKey("timerVibrate")
        val KEY_TIMER_PRESETS = stringPreferencesKey("timerPresets")
        val KEY_TIMER_PRESET_SECONDS = stringPreferencesKey("timerPresetSeconds")
        val KEY_TIMER_PRESET_CUSTOM = booleanPreferencesKey("timerPresetCustom")
        val KEY_TIMER_PRESET_SCHEMA = intPreferencesKey("timerPresetSchema")
        val KEY_DYNAMIC = booleanPreferencesKey("dynamicColor")
        val KEY_PALETTE = stringPreferencesKey("palette")
        val KEY_DARK = stringPreferencesKey("darkMode")
        val KEY_AMOLED = booleanPreferencesKey("amoled")

        val SEED_ALARMS = listOf(
            Alarm(1, LocalTime.of(6, 40), "Gym", setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)),
            Alarm(2, LocalTime.of(7, 15), "Work", Alarm.WEEKDAYS),
            Alarm(3, LocalTime.of(8, 0), "Standup", setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), enabled = false),
        )

        val SEED_CITIES = listOf(
            WorldCity(ZoneId.of("America/Los_Angeles"), "San Francisco", "United States"),
            WorldCity(ZoneId.of("Europe/London"), "London", "United Kingdom"),
            WorldCity(ZoneId.of("Asia/Tokyo"), "Tokyo", "Japan"),
        )
    }
}

/* ── Settings ⇄ preferences ─────────────────────────────────────────────────────────────────── */

private val timerIncrementKey = intPreferencesKey("timerIncrementSeconds")

private val backgroundTimerIncrementKey = intPreferencesKey("backgroundTimerIncrementSeconds")

private fun Preferences.timerIncrementSeconds(): Int =
    this[timerIncrementKey]?.takeIf { it in TIMER_INCREMENT_RANGE } ?: DEFAULT_TIMER_INCREMENT_SECONDS

private fun Preferences.backgroundTimerIncrementSeconds(): Int =
    this[backgroundTimerIncrementKey]?.takeIf { it in TIMER_INCREMENT_RANGE }
        ?: DEFAULT_BACKGROUND_TIMER_INCREMENT_SECONDS

internal val timerPresetIdsKey = stringPreferencesKey("timerPresetIds")

internal fun readTimerPresets(seconds: String?, names: String?, ids: String? = null): List<TimerPreset> {
    val durations = when {
        seconds == null -> DEFAULT_TIMER_PRESETS.map { it.seconds }
        seconds.isEmpty() -> return emptyList()
        else -> seconds.split(",").map { value ->
            value.toIntOrNull()?.takeIf { it in 1..MAX_TIMER_PRESET_SECONDS } ?: return DEFAULT_TIMER_PRESETS
        }
    }
    val labels = names?.let { runCatching { JSONArray(it) }.getOrNull() }
    val storedIds = ids?.let { runCatching { JSONArray(it) }.getOrNull() }
    val stableIds = storedIds?.takeIf { it.length() == durations.size }?.let { values ->
        durations.indices.map { values.optString(it) }.takeIf { keys ->
            keys.distinct().size == durations.size && keys.all { it.isNotBlank() && it.length <= 64 }
        }
    }
    return durations.mapIndexed { index, duration ->
        val label = labels?.optString(index).orEmpty().trim().take(app.expressiveclock.core.MAX_TIMER_NAME_LENGTH)
        TimerPreset(duration, label, stableIds?.get(index) ?: legacyTimerPresetId(index))
    }
}

internal fun Preferences.toSettings() = ClockSettings(
    alarms = AlarmSettings(
        volumeRamp = enumOr(this[stringPreferencesKey("alarmVolumeRamp")], AlarmVolumeRamp.OFF),
        silenceAfterMinutes = this[intPreferencesKey("silenceAfter")] ?: 10,
        snoozeMinutes = this[intPreferencesKey("snooze")] ?: 10,
        showLabels = this[booleanPreferencesKey("showAlarmLabels")] ?: true,
        hourFormat = enumOr(this[stringPreferencesKey("alarmHourFormat")],
            when (this[booleanPreferencesKey("alarmCards24Hour")]) {
                true -> HourFormat.H24
                false -> HourFormat.H12
                null -> HourFormat.SYSTEM
            }),
        weekStart = enumOr(this[stringPreferencesKey("weekStart")], WeekStart.SYSTEM),
    ),
    world = WorldClockSettings(
        defaultStyle = enumOr(this[stringPreferencesKey("worldDefaultStyle")], WorldClockStyle.ANALOGUE),
        deleteTutorialShown = this[booleanPreferencesKey("worldDeleteTutorialShown")] ?: false,
        showSeconds = this[booleanPreferencesKey("showSeconds")] ?: false,
        hourFormat = enumOr(this[stringPreferencesKey("hourFormat")], HourFormat.SYSTEM),
    ),
    keepStopwatchAwake = this[booleanPreferencesKey("keepStopwatchAwake")] ?: false,
    stopwatchShowHours = this[booleanPreferencesKey("stopwatchShowHours")] ?: false,
    hourlyChimeEnabled = this[booleanPreferencesKey("hourlyChimeEnabled")] ?: false,
    timers = TimerSettings(
        keepScreenAwake = this[booleanPreferencesKey("keepTimerAwake")] ?: false,
        incrementSeconds = timerIncrementSeconds(),
        backgroundIncrementSeconds = backgroundTimerIncrementSeconds(),
        soundUri = this[stringPreferencesKey("timerSound")],
        vibrate = this[booleanPreferencesKey("timerVibrate")] ?: true,
        presets = readTimerPresets(this[stringPreferencesKey("timerPresetSeconds")],
            this[stringPreferencesKey("timerPresetNames")], this[timerPresetIdsKey]),
    ),
    theme = ThemeSettings(
        dynamicColor = this[booleanPreferencesKey("dynamicColor")] ?: true,
        palette = enumOr(this[stringPreferencesKey("palette")], Palette.CONCEPT),
        darkMode = enumOr(this[stringPreferencesKey("darkMode")], DarkMode.SYSTEM),
        amoledBlack = this[booleanPreferencesKey("amoled")] ?: false,
        dynamicIsland = this[booleanPreferencesKey("dynamicIsland")] ?: false,
        overlayProfiles = IslandProfile.entries.associateWith { profile ->
            fun value(field: String, legacy: String, fallback: Int) =
                this[floatPreferencesKey("island_${profile.name}_${field}_dp")]
                    ?: (this[intPreferencesKey("island_${profile.name}_$field")] ?: this[intPreferencesKey(legacy)] ?: fallback).toFloat()
            IslandCalibration(value("x", "overlayOffsetX", FACTORY_OVERLAY_OFFSET_X),
                value("y", "overlayOffsetY", FACTORY_OVERLAY_OFFSET_Y),
                value("width", "overlayWidthOffset", FACTORY_OVERLAY_WIDTH_OFFSET),
                value("height", "overlayHeightOffset", FACTORY_OVERLAY_HEIGHT_OFFSET),
                enabled = this[booleanPreferencesKey("island_${profile.name}_enabled")] ?: true,
                alignment = enumOr(this[stringPreferencesKey("island_${profile.name}_alignment")], IslandAlignment.CENTRE),
                expandedPosition = enumOr(this[stringPreferencesKey("island_${profile.name}_expanded")], IslandExpandedPosition.OVERLAP_CUTOUT))
        },
        overlayOffsetX = this[intPreferencesKey("overlayOffsetX")] ?: FACTORY_OVERLAY_OFFSET_X,
        overlayOffsetY = this[intPreferencesKey("overlayOffsetY")] ?: FACTORY_OVERLAY_OFFSET_Y,
        overlayWidthOffset = this[intPreferencesKey("overlayWidthOffset")] ?: FACTORY_OVERLAY_WIDTH_OFFSET,
        overlayHeightOffset = this[intPreferencesKey("overlayHeightOffset")] ?: FACTORY_OVERLAY_HEIGHT_OFFSET,
    ),
    defaultStartupPage = enumOr(this[stringPreferencesKey("defaultStartupPage")], DefaultStartupPage.ALARMS),
    lastPrimaryPage = DefaultStartupPage.fromName(this[lastPrimaryPageKey])
        .takeUnless { it == DefaultStartupPage.LAST_USED } ?: DefaultStartupPage.ALARMS,
    hasCompletedInitialSetup = this[booleanPreferencesKey("hasCompletedInitialSetup")] ?: false,
    updates = UpdateSettings(
        repo = this[stringPreferencesKey("updateRepo")]
            ?.takeIf { it.isNotBlank() }
            ?: app.expressiveclock.update.DEFAULT_UPDATE_REPO,
        autoCheck = this[booleanPreferencesKey("updateAutoCheck")] ?: true,
        lastCheckMillis = this[longPreferencesKey("updateLastCheckMillis")] ?: 0L,
        notifiedTag = this[stringPreferencesKey("updateNotifiedTag")].orEmpty(),
        lastSeenVersionCode = this[intPreferencesKey("updateLastSeenVersionCode")] ?: 0,
    ),
)

internal fun androidx.datastore.preferences.core.MutablePreferences.writeSettings(s: ClockSettings) {
    this[booleanPreferencesKey("showAlarmLabels")] = s.alarms.showLabels
    this[stringPreferencesKey("alarmHourFormat")] = s.alarms.hourFormat.name
    this[intPreferencesKey("silenceAfter")] = s.alarms.silenceAfterMinutes
    this[intPreferencesKey("snooze")] = s.alarms.snoozeMinutes
    this[stringPreferencesKey("alarmVolumeRamp")] = s.alarms.volumeRamp.name
    this[stringPreferencesKey("weekStart")] = s.alarms.weekStart.name
    this[stringPreferencesKey("worldDefaultStyle")] = s.world.defaultStyle.name
    this[booleanPreferencesKey("showSeconds")] = s.world.showSeconds
    this[booleanPreferencesKey("worldDeleteTutorialShown")] = s.world.deleteTutorialShown
    this[stringPreferencesKey("hourFormat")] = s.world.hourFormat.name
    s.timers.soundUri
        ?.let { this[stringPreferencesKey("timerSound")] = it }
        ?: remove(stringPreferencesKey("timerSound"))
    this[booleanPreferencesKey("timerVibrate")] = s.timers.vibrate
    this[booleanPreferencesKey("keepTimerAwake")] = s.timers.keepScreenAwake
    this[booleanPreferencesKey("keepStopwatchAwake")] = s.keepStopwatchAwake
    this[booleanPreferencesKey("stopwatchShowHours")] = s.stopwatchShowHours
    this[booleanPreferencesKey("hourlyChimeEnabled")] = s.hourlyChimeEnabled
    this[timerIncrementKey] = s.timers.incrementSeconds
    this[backgroundTimerIncrementKey] = s.timers.backgroundIncrementSeconds
    this[intPreferencesKey("timerPresetSchema")] = TIMER_PRESET_SCHEMA_VERSION
    this[booleanPreferencesKey("timerPresetCustom")] = true
    this[stringPreferencesKey("timerPresetSeconds")] = s.timers.presets.joinToString(",") { it.seconds.toString() }
    this[stringPreferencesKey("timerPresetNames")] = JSONArray(s.timers.presets.map { it.name }).toString()
    this[timerPresetIdsKey] = JSONArray(s.timers.presets.map { it.id }).toString()
    this[booleanPreferencesKey("dynamicColor")] = s.theme.dynamicColor
    this[stringPreferencesKey("palette")] = s.theme.palette.name
    this[stringPreferencesKey("darkMode")] = s.theme.darkMode.name
    this[booleanPreferencesKey("amoled")] = s.theme.amoledBlack
    this[booleanPreferencesKey("dynamicIsland")] = s.theme.dynamicIsland
    this[intPreferencesKey("overlayOffsetX")] = s.theme.overlayOffsetX
    this[intPreferencesKey("overlayOffsetY")] = s.theme.overlayOffsetY
    this[intPreferencesKey("overlayWidthOffset")] = s.theme.overlayWidthOffset
    this[intPreferencesKey("overlayHeightOffset")] = s.theme.overlayHeightOffset
    IslandProfile.entries.forEach { profile ->
        val value = s.theme.calibration(profile)
        this[floatPreferencesKey("island_${profile.name}_x_dp")] = value.x
        this[floatPreferencesKey("island_${profile.name}_y_dp")] = value.y
        this[floatPreferencesKey("island_${profile.name}_width_dp")] = value.width
        this[floatPreferencesKey("island_${profile.name}_height_dp")] = value.height
        this[booleanPreferencesKey("island_${profile.name}_enabled")] = value.enabled
        this[stringPreferencesKey("island_${profile.name}_alignment")] = value.alignment.name
        this[stringPreferencesKey("island_${profile.name}_expanded")] = value.expandedPosition.name
    }
    this[stringPreferencesKey("defaultStartupPage")] = s.defaultStartupPage.name
    this[lastPrimaryPageKey] = s.lastPrimaryPage.name
    this[booleanPreferencesKey("hasCompletedInitialSetup")] = s.hasCompletedInitialSetup
    this[stringPreferencesKey("updateRepo")] = s.updates.repo
    this[booleanPreferencesKey("updateAutoCheck")] = s.updates.autoCheck
    this[longPreferencesKey("updateLastCheckMillis")] = s.updates.lastCheckMillis
    this[stringPreferencesKey("updateNotifiedTag")] = s.updates.notifiedTag
    this[intPreferencesKey("updateLastSeenVersionCode")] = s.updates.lastSeenVersionCode
}

/** Falls back rather than throwing: a preference file written by a newer build must not crash. */
private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
    name?.let { runCatching { enumValueOf<E>(it) }.getOrNull() } ?: fallback

/* ── JSON ───────────────────────────────────────────────────────────────────────────────────── */

internal fun encodeAlarms(list: List<Alarm>) = JSONArray().apply {
    list.forEach { original ->
        val a = original.normalizedSchedule()
        put(
            JSONObject()
                .put("id", a.id)
                .put("time", a.time.toSecondOfDay())
                .put("label", a.label)
                .put("days", JSONArray(a.days.map { it.value }))
                .put("enabled", a.enabled)
                .put("vibrate", a.vibrate)
                .apply { a.soundUri?.let { put("sound", it) } }
                .apply { a.snoozedUntilMillis?.let { put("snoozed", it) } }
                .apply { a.skippedOccurrenceMillis?.let { put("skippedOccurrence", it) } }
                .apply { a.skippedOccurrenceDate?.let { put("skippedDate", it.toString()) } }
                .apply { (a.specificDate?.toString() ?: a.invalidSpecificDate)?.let { put("specificDate", it) } }
        )
    }
}.toString()

internal fun parseAlarms(s: String): List<Alarm> = runCatching {
    val arr = JSONArray(s)
    (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val days = o.getJSONArray("days")
        val rawDate = if (o.has("specificDate") && !o.isNull("specificDate")) o.get("specificDate") else null
        val date = (rawDate as? String)?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        Alarm(
            id = o.getLong("id"),
            time = LocalTime.ofSecondOfDay(o.getLong("time")),
            label = o.optString("label", ""),
            days = (0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet(),
            enabled = o.optBoolean("enabled", true),
            vibrate = o.optBoolean("vibrate", true),
            soundUri = o.optString("sound").takeIf { it.isNotEmpty() },
            snoozedUntilMillis = o.optLong("snoozed").takeIf { it > 0L },
            skippedOccurrenceMillis = o.optLong("skippedOccurrence").takeIf { it > 0L },
            skippedOccurrenceDate = runCatching { java.time.LocalDate.parse(o.optString("skippedDate")) }.getOrNull(),
            specificDate = date,
            invalidSpecificDate = rawDate?.takeIf { date == null }?.toString(),
        ).normalizedSchedule()
    }
}.getOrDefault(emptyList())

/* ── Widget config ⇄ JSON ───────────────────────────────────────────────────────────────── */

internal fun encodeWidgetConfig(c: WidgetConfig) = JSONObject()
    .put("v", 1)
    .put("type", c.type.name)
    .put("backgroundOpacity", c.backgroundOpacity)
    .put("worldZone", c.worldZone)
    .put("worldCity", c.worldCity)
    .put("digitalLayout", c.digitalLayout.name)
    .put("digitalFont", c.digitalFont.name)
    .put("digitalWeight", c.digitalWeight.name)
    .put("showSeconds", c.showSeconds)
    .put("digitalBg", c.digitalBackground.name)
    .put("showDate", c.showDate)
    .put("showDayOfWeek", c.showDayOfWeek)
    .apply { c.digitalHourColor?.let { put("digHourCol", it) } }
    .apply { c.digitalColonColor?.let { put("digColonCol", it) } }
    .apply { c.digitalMinuteColor?.let { put("digMinCol", it) } }
    .apply { c.digitalDayColor?.let { put("digDayCol", it) } }
    .apply { c.digitalDateColor?.let { put("digDateCol", it) } }
    .put("shape", c.shape.name)
    .put("pill", c.pillOrientation.name)
    .put("fit", c.fit.name)
    .put("fill", c.faceFill.name)
    .put("outline", c.outline.name)
    .put("hour", c.hourHand.name)
    .put("minute", c.minuteHand.name)
    .put("second", c.secondHand.name)
    .apply { c.analogSecondHandColor?.let { put("anSecHandCol", it) } }
    .put("pin", c.centrePin)
    .put("numerals", c.numerals.name)
    .put("indices", c.indexSet.name)
    .put("minor", c.minorIndices.name)
    .put("analogFont", c.analogFont.name)
    .put("analogWeight", c.analogWeight.name)
    .put("numeralSize", c.numeralSize.name)
    .put("numeralLayout", c.numeralLayout.name)
    .put("numeralWidth", c.numeralWidth.name)
    .put("numeralWeight", c.numeralWeight.name)
    .put("numeralRound", c.numeralRound.name)
    .put("date", c.date.name)
    .put("datePos", c.datePosition.name)
    .put("colour", c.colour.name)
    .put("palette", c.palette.name)
    .put("swatch", c.swatch.name)
    .apply { c.analogPrimaryColor?.let { put("anPrimaryCol", it) } }
    .apply { c.analogFaceColor?.let { put("anFaceCol", it) } }
    .put("prayerFont", c.prayerFont.name)
    .put("prayerWeight", c.prayerWeight.name)
    .put("prayerDateScale", clampPrayerFontScale(c.prayerDateFontScale).toDouble())
    .put("prayerLabelScale", clampPrayerLabelScale(c.prayerLabelFontScale).toDouble())
    .put("prayerTimeScale", clampPrayerFontScale(c.prayerTimeFontScale).toDouble())
    .toString()

/**
 * Never null and never throws.
 *
 * This is parsed inside a `BroadcastReceiver` with a ten-second deadline and no UI. A record from a
 * newer build, or a truncated write, must come back as a plain working circle, because the
 * alternative is a widget the user can neither see nor repair.
 */
internal fun parseWidgetConfig(s: String): WidgetConfig = runCatching {
    val o = JSONObject(s)
    WidgetConfig(
        type = enumOr(o.optString("type"), WidgetType.ANALOG),
        backgroundOpacity = o.optInt("backgroundOpacity", 100).coerceIn(0, 100),
        worldZone = o.optString("worldZone").takeIf { it.isNotBlank() }
            ?.let { runCatching { ZoneId.of(it).id }.getOrNull() },
        worldCity = o.optString("worldCity").takeIf { it.isNotBlank() },
        digitalLayout = enumOr(o.optString("digitalLayout"), DigitalLayout.STACKED).let {
            if (it == DigitalLayout.TIME_ONLY) DigitalLayout.HORIZONTAL else it
        },
        digitalFont = enumOr(o.optString("digitalFont"), WidgetFontFamily.GOOGLE_SANS),
        digitalWeight = enumOr(
            o.optString("digitalWeight"),
            when (enumOr(o.optString("numeralWidth"), NumeralWidth.NORMAL)) {
                NumeralWidth.CONDENSED -> DigitalTypefaceWeight.THIN
                NumeralWidth.NORMAL -> DigitalTypefaceWeight.REGULAR
                else -> DigitalTypefaceWeight.BOLD
            },
        ),
        showSeconds = o.optBoolean("showSeconds", false),
        digitalBackground = enumOr(o.optString("digitalBg"), DigitalBackground.FILLED),
        showDate = o.optBoolean("showDate", true),
        showDayOfWeek = o.optBoolean("showDayOfWeek", true),
        digitalHourColor = o.optLong("digHourCol").takeIf { it != 0L },
        digitalColonColor = o.optLong("digColonCol").takeIf { it != 0L },
        digitalMinuteColor = o.optLong("digMinCol").takeIf { it != 0L },
        digitalDayColor = o.optLong("digDayCol").takeIf { it != 0L },
        digitalDateColor = o.optLong("digDateCol").takeIf { it != 0L },
        shape = enumOr(o.optString("shape"), FaceShape.CIRCLE).let {
            if (it == FaceShape.SQUARE_SHARP) FaceShape.ROUNDED_SQUARE else it
        },
        pillOrientation = enumOr(o.optString("pill"), PillOrientation.HORIZONTAL),
        fit = enumOr(o.optString("fit"), FitMode.STRETCH),
        faceFill = enumOr(o.optString("fill"), FaceFill.CONTAINER),
        outline = enumOr(o.optString("outline"), OutlineStyle.NONE),
        hourHand = enumOr(o.optString("hour"), HandStyle.BATON),
        minuteHand = enumOr(o.optString("minute"), HandStyle.BATON),
        secondHand = enumOr(o.optString("second"), HandStyle.OFF),
        analogSecondHandColor = o.optLong("anSecHandCol").takeIf { it != 0L },
        centrePin = o.optBoolean("pin", true),
        numerals = enumOr(o.optString("numerals"), NumeralSystem.ARABIC),
        indexSet = enumOr(o.optString("indices"), IndexSet.QUARTERS),
        minorIndices = enumOr(o.optString("minor"), MinorIndex.NONE),
        analogFont = enumOr(o.optString("analogFont"), WidgetFontFamily.GOOGLE_SANS),
        analogWeight = enumOr(o.optString("analogWeight"), DigitalTypefaceWeight.REGULAR),
        numeralSize = enumOr(o.optString("numeralSize"), NumeralSize.MEDIUM),
        numeralLayout = enumOr(o.optString("numeralLayout"), NumeralLayout.CIRCLE_UPRIGHT),
        numeralWidth = enumOr(o.optString("numeralWidth"), NumeralWidth.NORMAL),
        numeralWeight = enumOr(o.optString("numeralWeight"), NumeralWeight.MEDIUM),
        numeralRound = enumOr(o.optString("numeralRound"), NumeralRound.NONE),
        date = enumOr(o.optString("date"), DateMode.NONE),
        datePosition = enumOr(o.optString("datePos"), DatePosition.FOUR_THIRTY),
        colour = enumOr(o.optString("colour"), ColourSource.FOLLOW_APP),
        palette = enumOr(o.optString("palette"), Palette.CONCEPT),
        swatch = enumOr(o.optString("swatch"), WidgetColorSwatch.BLUE),
        analogPrimaryColor = o.optLong("anPrimaryCol").takeIf { it != 0L },
        analogFaceColor = if (o.has("anFaceCol")) o.getLong("anFaceCol") else null,
        prayerFont = enumOr(o.optString("prayerFont"), WidgetFontFamily.GOOGLE_SANS_NORMAL),
        prayerWeight = enumOr(o.optString("prayerWeight"), DigitalTypefaceWeight.BOLD),
        prayerDateFontScale = clampPrayerFontScale(
            o.optDouble("prayerDateScale", DEFAULT_PRAYER_FONT_SCALE.toDouble()).toFloat()
        ),
        prayerLabelFontScale = clampPrayerLabelScale(
            o.optDouble("prayerLabelScale", DEFAULT_PRAYER_FONT_SCALE.toDouble()).toFloat()
        ),
        prayerTimeFontScale = clampPrayerFontScale(
            o.optDouble("prayerTimeScale", DEFAULT_PRAYER_FONT_SCALE.toDouble()).toFloat()
        ),
    )
}.getOrDefault(WidgetConfig())

internal fun encodeCities(list: List<WorldCity>) = JSONArray().apply {
    list.distinctBy { it.id }.forEach {
        put(JSONObject().put("zone", it.zone.id).put("city", it.city).put("region", it.region)
            .put("catalogueId", it.catalogueId).put("latitude", it.latitude).put("longitude", it.longitude))
    }
}.toString()

internal fun parseCities(s: String): List<WorldCity> = runCatching {
    val arr = JSONArray(s)
    (0 until arr.length()).mapNotNull { i ->
        val o = arr.getJSONObject(i)
        // A zone id can vanish between tzdb releases; drop the row rather than the whole list.
        runCatching { WorldCity(ZoneId.of(o.getString("zone")), o.getString("city"), o.getString("region"),
            o.optString("catalogueId").takeIf { it.isNotBlank() && it != "null" },
            o.optDouble("latitude").takeIf { it.isFinite() && it in -90.0..90.0 },
            o.optDouble("longitude").takeIf { it.isFinite() && it in -180.0..180.0 }) }
            .getOrNull()
    }
}.getOrDefault(emptyList())

internal fun encodeTimer(t: ClockTimer) = JSONObject()
    .put("id", t.id)
    .put("label", t.label)
    .put("total", t.total.toMillis())
    .put("original", t.originalDuration.toMillis())
    .put("state", t.state.name)
    .put("deadline", t.deadlineElapsedMillis)
    .put("paused", t.pausedRemaining.toMillis())
    .toString()

internal fun parseTimer(s: String): ClockTimer? = runCatching {
    val o = JSONObject(s)
    ClockTimer(
        id = o.getLong("id"),
        label = o.getString("label"),
        total = Duration.ofMillis(o.getLong("total")),
        state = enumOr(o.getString("state"), TimerState.IDLE),
        deadlineElapsedMillis = o.getLong("deadline"),
        pausedRemaining = Duration.ofMillis(o.getLong("paused")),
        originalDuration = Duration.ofMillis(o.optLong("original", o.getLong("total"))),
    )
}.getOrNull()

private fun encodeStopwatch(s: Stopwatch) = JSONObject()
    .put("running", s.running)
    .put("startedAt", s.startedAtElapsed)
    .put("accumulated", s.accumulated.toMillis())
    .put(
        "laps",
        JSONArray().apply {
            s.laps.forEach {
                put(
                    JSONObject().put("i", it.index)
                        .put("split", it.split.toMillis())
                        .put("total", it.total.toMillis())
                )
            }
        }
    )
    .toString()

private fun parseStopwatch(s: String): Stopwatch = runCatching {
    val o = JSONObject(s)
    val laps = o.getJSONArray("laps")
    Stopwatch(
        running = o.getBoolean("running"),
        startedAtElapsed = o.getLong("startedAt"),
        accumulated = Duration.ofMillis(o.getLong("accumulated")),
        laps = (0 until laps.length()).map {
            val l = laps.getJSONObject(it)
            Lap(l.getInt("i"), Duration.ofMillis(l.getLong("split")), Duration.ofMillis(l.getLong("total")))
        },
    )
}.getOrDefault(Stopwatch())

/* ── Prayer settings ⇄ JSON ─────────────────────────────────────────────────────────────── */

internal fun encodePrayerSettings(s: PrayerSettings): String = JSONObject().apply {
    s.location?.let { loc ->
        put("location", JSONObject()
            .put("city", loc.city)
            .put("region", loc.region)
            .put("lat", loc.latitude)
            .put("lon", loc.longitude)
            .put("zone", loc.zoneId))
    }
    put("hijriOffset", s.hijriDayOffset.coerceIn(-2, 2))
    s.dndPreviousFilter?.let { put("dndPrevFilter", it) }
    val cfgObj = JSONObject()
    PrayerName.entries.forEach { prayer ->
        val c = s.configFor(prayer)
        cfgObj.put(prayer.name, JSONObject()
            .put("enabled", c.enabled)
            .apply { c.soundUri?.let { put("sound", it) } }
            .put("preEnabled", c.preAlertEnabled)
            .put("signedPre", true)
            .put("preMin", snapPreAlertOffset(c.preAlertMinutes))
            .apply { c.preAlertSoundUri?.let { put("preSound", it) } }
            .put("dnd", c.dndEnabled)
            .put("dndStart", snapPrayerOffset(c.dndStartMinutes))
            .put("dndEnd", snapPrayerOffset(c.dndEndMinutes))
            .put("dndMin", c.dndDurationMinutes)
            .put("timeOffset", c.timeOffsetMinutes.coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX)))
    }
    put("configs", cfgObj)
    val d = s.duhaConfig
    put("duha", JSONObject()
        .put("enabled", d.enabled)
        .apply { d.soundUri?.let { put("sound", it) } }
        .put("timeOffset", d.timeOffsetMinutes.coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX)))
}.toString()

internal fun parsePrayerSettings(raw: String): PrayerSettings = runCatching {
    val o = JSONObject(raw)
    val loc = o.optJSONObject("location")?.let { l ->
        val lat = l.optDouble("lat", Double.NaN)
        val lon = l.optDouble("lon", Double.NaN)
        val zone = l.optString("zone").takeIf { it.isNotBlank() }
        if (lat.isFinite() && lat in -90.0..90.0 && lon.isFinite() && lon in -180.0..180.0 && zone != null) {
            PrayerLocation(
                city = l.optString("city", "Unknown"),
                region = l.optString("region", ""),
                latitude = lat,
                longitude = lon,
                zoneId = zone,
            )
        } else null
    }
    fun parsePreMinutes(obj: JSONObject): Int {
        val rawMin = obj.optInt("preMin", -10)
        val signed = if (obj.optBoolean("signedPre", false)) rawMin else -kotlin.math.abs(rawMin)
        return snapPreAlertOffset(signed)
    }
    fun parseDndWindow(obj: JSONObject): Pair<Int, Int> {
        if (obj.has("dndStart") && obj.has("dndEnd")) {
            val start = snapPrayerOffset(obj.optInt("dndStart", 0))
                .coerceAtMost(PRAYER_OFFSET_MAX - PRAYER_OFFSET_STEP)
            val end = snapPrayerOffset(obj.optInt("dndEnd", 15))
                .coerceIn(start + PRAYER_OFFSET_STEP, PRAYER_OFFSET_MAX)
            return start to end
        }
        val legacyDuration = snapPrayerOffset(obj.optInt("dndMin", 15))
            .coerceIn(PRAYER_OFFSET_STEP, PRAYER_OFFSET_MAX)
        return 0 to legacyDuration
    }
    val cfgObj = o.optJSONObject("configs")
    val configs = PrayerName.entries.associateWith { prayer ->
        val c = cfgObj?.optJSONObject(prayer.name)
        if (c == null) PrayerConfig() else {
            val (dndStart, dndEnd) = parseDndWindow(c)
            PrayerConfig(
                enabled = c.optBoolean("enabled", true),
                soundUri = c.optString("sound").takeIf { it.isNotEmpty() },
                preAlertEnabled = c.optBoolean("preEnabled", false),
                preAlertMinutes = parsePreMinutes(c),
                preAlertSoundUri = c.optString("preSound").takeIf { it.isNotEmpty() },
                dndEnabled = c.optBoolean("dnd", false),
                dndStartMinutes = dndStart,
                dndEndMinutes = dndEnd,
                timeOffsetMinutes = c.optInt("timeOffset", 0).coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX),
            )
        }
    }
    val d = o.optJSONObject("duha")
    val duhaConfig = if (d == null) {
        PrayerConfig(enabled = false, preAlertEnabled = false, dndEnabled = false)
    } else {
        PrayerConfig(
            enabled = d.optBoolean("enabled", false),
            soundUri = d.optString("sound").takeIf { it.isNotEmpty() },
            preAlertEnabled = false,
            dndEnabled = false,
            timeOffsetMinutes = d.optInt("timeOffset", 0).coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX),
        )
    }
    PrayerSettings(
        location = loc,
        configs = configs,
        duhaConfig = duhaConfig,
        hijriDayOffset = o.optInt("hijriOffset", 0).coerceIn(-2, 2),
        dndPreviousFilter = if (o.has("dndPrevFilter") && !o.isNull("dndPrevFilter")) o.optInt("dndPrevFilter") else null,
    )
}.getOrDefault(PrayerSettings())

/* ── Calendar events ⇄ JSON ─────────────────────────────────────────────────────────────── */

internal fun encodeCalendarEvents(list: List<CalendarEvent>): String = JSONArray().apply {
    list.forEach { raw ->
        val e = raw.normalized()
        put(
            JSONObject()
                .put("id", e.id)
                .put("title", e.title)
                .put("date", e.date.toString())
                .put("endDate", e.endDate.toString())
                .put("allDay", e.allDay)
                .put("startSec", e.startTime.toSecondOfDay())
                .put("endSec", e.endTime.toSecondOfDay())
                .put("color", e.color.name)
                .put("location", e.location)
                .put("notes", e.notes)
                .apply { e.reminderMinutes?.let { put("reminderMin", it) } }
        )
    }
}.toString()

internal fun parseCalendarEvents(raw: String): List<CalendarEvent> = runCatching {
    val arr = JSONArray(raw)
    (0 until arr.length()).mapNotNull { i ->
        val o = arr.getJSONObject(i)
        runCatching {
            val startDate = LocalDate.parse(o.getString("date"))
            val endDate = o.optString("endDate").takeIf { it.isNotBlank() }
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: startDate
            CalendarEvent(
                id = o.getLong("id"),
                title = o.optString("title", ""),
                date = startDate,
                endDate = endDate,
                allDay = o.optBoolean("allDay", false),
                startTime = LocalTime.ofSecondOfDay(o.optLong("startSec", 9L * 3600L).coerceIn(0L, 86_399L)),
                endTime = LocalTime.ofSecondOfDay(o.optLong("endSec", 10L * 3600L).coerceIn(0L, 86_399L)),
                color = enumOr(o.optString("color"), CalendarEventColor.PEACOCK),
                location = o.optString("location", ""),
                notes = o.optString("notes", ""),
                reminderMinutes = if (o.has("reminderMin") && !o.isNull("reminderMin")) o.optInt("reminderMin") else null,
            ).normalized()
        }.getOrNull()
    }
}.getOrDefault(emptyList())

