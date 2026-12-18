package app.expressiveclock.ui

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameMillis
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.expressiveclock.alarm.AlarmScheduler
import app.expressiveclock.alarm.HourlyChimeScheduler
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.alarm.StopwatchActions
import app.expressiveclock.alarm.TimerScheduler
import app.expressiveclock.calendar.CalendarReminderScheduler
import app.expressiveclock.prayer.PrayerScheduler
import app.expressiveclock.widget.PrayerWidgetProvider
import app.expressiveclock.core.Alarm
import app.expressiveclock.core.CalendarEvent
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.Stopwatch
import app.expressiveclock.core.TimerState
import app.expressiveclock.core.WorldCity
import app.expressiveclock.core.normalizedSchedule
import app.expressiveclock.core.canEnable
import app.expressiveclock.core.dateIssue
import app.expressiveclock.core.preservingDismissal
import app.expressiveclock.core.PrayerConfig
import app.expressiveclock.core.PrayerLocation
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.ClockSettings
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.DefaultStartupPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZoneId

/**
 * A frame-paced clock, for anything that has to look continuous.
 *
 * `withFrameMillis` rather than a fixed `delay`: the stopwatch shows hundredths, and a counter
 * sampled on its own schedule beats against the display's refresh and visibly stutters. Tying the
 * read to Compose's own frame clock gives one sample per drawn frame, which is both the minimum
 * needed and the maximum useful. It also stops on its own when the composition leaves the screen.
 */
@Composable
fun rememberElapsedTicker(active: Boolean = true): State<Long> =
    produceState(initialValue = SystemClock.elapsedRealtime(), active) {
        while (active) {
            withFrameMillis { }
            value = SystemClock.elapsedRealtime()
        }
    }

/**
 * A wall-clock ticker at [periodMillis].
 *
 * The world clock and the alarm list change once a second at most, and waking every frame to
 * re-derive six time zones would burn battery for nothing. It re-aligns to the second boundary
 * each tick so the displayed seconds turn over when they should rather than drifting.
 */
@Composable
fun rememberWallTicker(periodMillis: Long = 1000L): State<Long> =
    produceState(initialValue = System.currentTimeMillis(), periodMillis) {
        while (true) {
            val now = System.currentTimeMillis()
            value = now
            delay(periodMillis - (now % periodMillis))
        }
    }

/**
 * The whole app's state, read from and written to [ClockStore].
 *
 * Nothing is held in memory as the source of truth. Every mutation writes the store and the flows
 * come back around. That is what makes a notification button and an on-screen button the same
 * operation, and what makes the app correct after being killed. The cost is one extra hop per
 * press, which for a clock is free.
 *
 * Scheduling is a *consequence* of a write, not a parallel path: `AlarmScheduler` and
 * `TimerScheduler` are called with the value that was just persisted, so the store and
 * `AlarmManager` cannot disagree.
 */
class ClockViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ClockStore(app)
    private val ctx get() = getApplication<Application>()

    // Settings already await the initial DataStore read. Seed the stopwatch from that
    // same snapshot so a restored running session renders its running controls immediately.
    private val initialState = runBlocking { store.startupState() }

    val settings: StateFlow<ClockSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, initialState.first)
    val alarms: StateFlow<List<Alarm>> =
        store.alarms.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val cities: StateFlow<List<WorldCity>> =
        store.cities.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val timer: StateFlow<ClockTimer?> =
        store.timer.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val stopwatch: StateFlow<Stopwatch> =
        store.stopwatch.stateIn(viewModelScope, SharingStarted.Eagerly, initialState.second)
    val prayerSettings: StateFlow<PrayerSettings> =
        store.prayerSettings.stateIn(viewModelScope, SharingStarted.Eagerly, PrayerSettings())
    val calendarEvents: StateFlow<List<CalendarEvent>> =
        store.calendarEvents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _isSettingsLoaded = MutableStateFlow(false)
    val isSettingsLoaded: StateFlow<Boolean> = _isSettingsLoaded.asStateFlow()

    val homeZone: ZoneId = ZoneId.systemDefault()

    init {
        viewModelScope.launch {
            store.settings.collect {
                _isSettingsLoaded.value = true
            }
        }
        // The first run has never scheduled anything, and a reinstall wipes AlarmManager. Doing it
        // on launch is cheap and covers both without a separate first-run flag.
        viewModelScope.launch {
            Notifications.ensureChannels(ctx)
            AlarmScheduler.scheduleAll(ctx, store.alarmsNow())
            HourlyChimeScheduler.sync(ctx, store.settingsNow())
            PrayerScheduler.scheduleAll(ctx, store.prayerSettingsNow())
            CalendarReminderScheduler.scheduleAll(ctx, store.calendarEventsNow())
            PrayerWidgetProvider.refreshAll(ctx)
        }
    }

    /* ── Settings ───────────────────────────────────────────────────────────────────────────── */

    internal fun rememberPrimaryPage(tab: Tab) {
        val page = DefaultStartupPage.entries.firstOrNull { it.tabKey == tab.key } ?: return
        viewModelScope.launch { store.rememberPrimaryPage(page) }
    }

    fun updateSettings(block: (ClockSettings) -> ClockSettings) {
        viewModelScope.launch {
            var backgroundIncrementChanged = false
            var worldFormatChanged = false
            var prayerWidgetStyleChanged = false
            var hourlyChimeChanged = false
            var hourlyChimeEnabled = false
            store.update { current ->
                val updated = block(current)
                backgroundIncrementChanged =
                    current.timers.backgroundIncrementSeconds != updated.timers.backgroundIncrementSeconds
                worldFormatChanged = current.world.hourFormat != updated.world.hourFormat
                prayerWidgetStyleChanged =
                    current.theme != updated.theme || current.alarms.hourFormat != updated.alarms.hourFormat
                hourlyChimeChanged = current.hourlyChimeEnabled != updated.hourlyChimeEnabled
                hourlyChimeEnabled = updated.hourlyChimeEnabled
                updated
            }
            if (hourlyChimeChanged) {
                if (hourlyChimeEnabled) HourlyChimeScheduler.scheduleNext(ctx)
                else HourlyChimeScheduler.cancel(ctx)
            }
            if (worldFormatChanged) {
                app.expressiveclock.widget.ClockWidgetProvider.refreshAll(ctx)
                app.expressiveclock.widget.DigitalClockWidgetProvider.refreshAll(ctx)
            }
            if (prayerWidgetStyleChanged) {
                PrayerWidgetProvider.refreshAll(ctx)
            }
            if (backgroundIncrementChanged) TimerScheduler.refreshIncrementLabel(ctx, store)
        }
    }

    /* ── Alarms ─────────────────────────────────────────────────────────────────────────────── */

    fun toggleAlarm(id: Long, onEnabled: (Alarm) -> Unit = {}, onInvalid: (Alarm) -> Unit = {}) = viewModelScope.launch {
        var invalid: Alarm? = null
        val next = store.updateAlarms { list -> list.map {
            if (it.id != id) it else {
                val now = java.time.ZonedDateTime.now()
                val enabling = !it.enabled || (it.hasSpecificDate && it.nextFire(now) == null)
                if (enabling && !it.canEnable(now)) {
                    invalid = it
                    it
                } else it.copy(enabled = enabling, snoozedUntilMillis = null,
                    skippedOccurrenceMillis = null, skippedOccurrenceDate = null).normalizedSchedule()
            }
        } }
        if (invalid != null) { onInvalid(invalid!!); return@launch }
        next.firstOrNull { it.id == id }?.let { a ->
            if (a.enabled) { AlarmScheduler.schedule(ctx, a); onEnabled(a) }
            else AlarmScheduler.cancel(ctx, id)
        }
    }

    /** Date validation repeats inside the persistence transaction to cover save/unlock races. */
    fun saveAlarm(draft: Alarm, onSaved: (Alarm) -> Unit = {}, onInvalid: (Alarm) -> Unit = {}) = viewModelScope.launch {
        val id = if (draft.id == 0L) store.nextId() else draft.id
        var alarm = draft.copy(id = id)
        var invalid = false
        store.updateAlarms { current ->
            val proposed = draft.copy(id = id).preservingDismissal(current.firstOrNull { it.id == id })
            if (draft.enabled && proposed.dateIssue(java.time.ZonedDateTime.now()) != null) {
                invalid = true
                current
            } else {
                alarm = proposed.normalizedSchedule()
                (if (current.any { it.id == id }) current.map { if (it.id == id) alarm else it }
                else current + alarm).sortedWith(compareBy({ it.time.hour }, { it.time.minute }))
            }
        }
        if (invalid) { onInvalid(draft); return@launch }
        AlarmScheduler.schedule(ctx, alarm)
        onSaved(alarm)
    }

    fun deleteAlarm(id: Long) = viewModelScope.launch {
        // The UI owns the short exit animation now, so the persisted alarm can be removed
        // immediately. AlarmsScreen retains the card visually until its exit completes.
        AlarmScheduler.cancel(ctx, id)
        store.updateAlarms { list -> list.filterNot { it.id == id } }
    }

    fun deleteAlarms(ids: Set<Long>) = viewModelScope.launch {
        ids.forEach { id -> AlarmScheduler.cancel(ctx, id) }
        store.updateAlarms { list -> list.filterNot { it.id in ids } }
    }

    /* ── World clock ────────────────────────────────────────────────────────────────────────── */

    var newlyAddedCity by mutableStateOf<String?>(null)
        private set

    fun finishCityEntrance() { newlyAddedCity = null }

    fun addCity(city: WorldCity) = viewModelScope.launch {
        try {
            store.updateCities { current ->
                if (current.none { it.sameLocation(city) }) {
                    newlyAddedCity = city.id
                    current + city
                } else current
            }
        } catch (error: Exception) {
            newlyAddedCity = null
            throw error
        }
    }

    fun reorderCities(order: List<String>) = viewModelScope.launch {
        store.updateCities { current ->
            val byId = current.associateBy { it.id }
            val ids = order.toSet()
            order.distinct().mapNotNull(byId::get) + current.filterNot { it.id in ids }
        }
    }

    fun removeCities(ids: Set<String>) = viewModelScope.launch {
        store.updateCities { current -> current.filterNot { it.id in ids } }
    }

    /* ── Timer ──────────────────────────────────────────────────────────────────────────────── */

    /**
     * Digits fill from the right the way every phone keypad works: "2", "5" reads as 25 seconds,
     * then a third digit pushes it into minutes. Kept in memory rather than the store, because a
     * half-typed duration is not state worth surviving a reboot.
     */
    var timerDigits: String by mutableStateOf("")
        private set

    val draftDuration: Duration
        get() {
            val d = timerDigits.padStart(6, '0')
            return Duration.ofHours(d.substring(0, 2).toLong())
                .plusMinutes(d.substring(2, 4).toLong())
                .plusSeconds(d.substring(4, 6).toLong())
        }

    fun pressDigit(c: Char) {
        if (timerDigits.length >= 6) return
        if (timerDigits.isEmpty() && c == '0') return
        timerDigits += c
    }

    fun backspace() {
        timerDigits = timerDigits.dropLast(1)
    }

    fun resetTimerDraft() {
        timerDigits = ""
    }

    fun startTimerPreset(preset: app.expressiveclock.data.TimerPreset) =
        startTimer(Duration.ofSeconds(preset.seconds.toLong()), preset.name)

    /** The winder. Sets whole minutes, which is what a spring-wound dial can actually express. */
    fun windToMinutes(minutes: Int) {
        timerDigits = if (minutes <= 0) "" else "%d%02d00".format(minutes / 60, minutes % 60).trimStart('0')
    }

    fun startTimer() = startTimer(draftDuration, "")

    private var timerStartJob: kotlinx.coroutines.Job? = null

    private fun startTimer(total: Duration, name: String) {
        if (total.isZero || timerStartJob?.isActive == true) return
        val label = app.expressiveclock.core.normalizedTimerName(name)
        val deadline = SystemClock.elapsedRealtime() + total.toMillis()
        timerStartJob = viewModelScope.launch {
            val newTimer = ClockTimer(
                id = store.nextId(),
                label = label,
                total = total,
                state = TimerState.RUNNING,
                deadlineElapsedMillis = deadline,
            )
            TimerScheduler.start(ctx, store, newTimer)
            // Clear the keypad after the session is available to the UI.
            resetTimerDraft()
        }
    }

    fun pauseOrResumeTimer() = viewModelScope.launch {
        TimerScheduler.toggle(ctx, store)
    }

    internal fun expireTimer(id: Long) = viewModelScope.launch {
        TimerScheduler.expire(ctx, store, expectedId = id)
    }

    fun extendTimer() = viewModelScope.launch {
        TimerScheduler.addIncrement(ctx, store, background = false)
    }

    fun cancelTimer() {
        resetTimerDraft()
        viewModelScope.launch { TimerScheduler.cancel(ctx, store) }
    }

    /* ── Stopwatch ──────────────────────────────────────────────────────────────────────────── */

    fun toggleStopwatch(expectedRunning: Boolean) {
        val now = SystemClock.elapsedRealtime()
        viewModelScope.launch { StopwatchActions.toggle(ctx, store, now, expectedRunning) }
    }

    fun lap() {
        val now = SystemClock.elapsedRealtime()
        viewModelScope.launch { StopwatchActions.lap(ctx, store, now) }
    }

    fun resetStopwatch() {
        viewModelScope.launch { StopwatchActions.reset(ctx, store) }
    }

    /* ── Prayers ────────────────────────────────────────────────────────────────────────────── */

    fun updatePrayerLocation(location: PrayerLocation) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { it.copy(location = location) }
        PrayerScheduler.scheduleAll(ctx, updated)
        PrayerWidgetProvider.refreshAll(ctx)
    }

    fun updatePrayerConfig(prayer: PrayerName, transform: (PrayerConfig) -> PrayerConfig) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { current ->
            val nextConfig = transform(current.configFor(prayer))
            current.copy(configs = current.configs + (prayer to nextConfig))
        }
        PrayerScheduler.scheduleAll(ctx, updated)
        PrayerWidgetProvider.refreshAll(ctx)
    }

    fun updateHijriOffset(offset: Int) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { it.copy(hijriDayOffset = offset.coerceIn(-2, 2)) }
        PrayerWidgetProvider.refreshAll(ctx)
        PrayerScheduler.scheduleAll(ctx, updated)
    }

    /* ── Calendar ───────────────────────────────────────────────────────────────────────────── */

    fun saveCalendarEvent(draft: CalendarEvent) = viewModelScope.launch {
        val id = if (draft.id == 0L) store.nextId() else draft.id
        val normalized = draft.copy(id = id).normalized()
        if (normalized.title.isBlank()) return@launch
        store.updateCalendarEvents { current ->
            if (current.any { it.id == id }) current.map { if (it.id == id) normalized else it }
            else current + normalized
        }
        CalendarReminderScheduler.schedule(ctx, normalized)
    }

    fun deleteCalendarEvent(id: Long) = viewModelScope.launch {
        CalendarReminderScheduler.cancel(ctx, id)
        store.updateCalendarEvents { list -> list.filterNot { it.id == id } }
    }

    /** Seeds the first-time alarm picker with a sensible tomorrow-morning one-shot. */
    fun blankAlarm(): Alarm = Alarm(
        id = 0L,
        time = LocalTime.of(7, 0),
        label = "",
        days = emptySet<DayOfWeek>(),
    )
}
