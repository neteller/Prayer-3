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
import app.expressiveclock.widget.PrayerCompactWidgetProvider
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import app.expressiveclock.BuildConfig
import app.expressiveclock.update.ApkVerificationResult
import app.expressiveclock.update.AppUpdateInstaller
import app.expressiveclock.update.AppUpdateRepository
import app.expressiveclock.update.AppUpdateVerifier
import app.expressiveclock.update.GitHubReleaseInfo
import app.expressiveclock.update.InstallCallbackEvent
import app.expressiveclock.update.UpdateInstallEvents
import app.expressiveclock.update.UpdateUiState
import app.expressiveclock.update.isReleaseNewer
import app.expressiveclock.update.normalizeRepoSlug
import java.io.File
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

    private val updateRepository = AppUpdateRepository(app)
    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    private val _postUpdateBannerVersion = MutableStateFlow<String?>(null)
    val postUpdateBannerVersion: StateFlow<String?> = _postUpdateBannerVersion.asStateFlow()

    private var updateDownloadJob: Job? = null
    private var lastCheckedRelease: GitHubReleaseInfo? = null

    val homeZone: ZoneId = ZoneId.systemDefault()

    init {
        viewModelScope.launch {
            store.settings.collect {
                _isSettingsLoaded.value = true
            }
        }
        viewModelScope.launch {
            UpdateInstallEvents.events.collect { event ->
                val activeRelease = lastCheckedRelease
                when (event) {
                    InstallCallbackEvent.Success -> {
                        updateRepository.clearCachedUpdates()
                        Notifications.hideUpdateAvailable(ctx)
                        _updateState.value = UpdateUiState.Success(
                            activeRelease?.versionName ?: BuildConfig.VERSION_NAME
                        )
                    }
                    InstallCallbackEvent.Canceled -> {
                        val current = _updateState.value
                        _updateState.value = when {
                            current is UpdateUiState.Installing -> UpdateUiState.Available(current.release)
                            activeRelease != null -> UpdateUiState.Available(activeRelease)
                            else -> UpdateUiState.Idle
                        }
                    }
                    is InstallCallbackEvent.Failed -> {
                        _updateState.value = UpdateUiState.Error(
                            message = event.message,
                            release = activeRelease,
                        )
                    }
                }
            }
        }
        // The first run has never scheduled anything, and a reinstall wipes AlarmManager. Doing it
        // on launch is cheap and covers both without a separate first-run flag.
        viewModelScope.launch {
            Notifications.ensureChannels(ctx)
            val currentSettings = store.settingsNow()
            AlarmScheduler.scheduleAll(ctx, store.alarmsNow())
            HourlyChimeScheduler.sync(ctx, currentSettings)
            PrayerScheduler.scheduleAll(ctx, store.prayerSettingsNow())
            CalendarReminderScheduler.scheduleAll(ctx, store.calendarEventsNow())
            PrayerCompactWidgetProvider.refreshAll(ctx)
            handleAppVersionUpgradeAndAutoCheck(currentSettings)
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
                PrayerCompactWidgetProvider.refreshAll(ctx)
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
        PrayerCompactWidgetProvider.refreshAll(ctx)
    }

    fun updatePrayerConfig(prayer: PrayerName, transform: (PrayerConfig) -> PrayerConfig) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { current ->
            val nextConfig = transform(current.configFor(prayer))
            current.copy(configs = current.configs + (prayer to nextConfig))
        }
        PrayerScheduler.scheduleAll(ctx, updated)
        PrayerCompactWidgetProvider.refreshAll(ctx)
    }

    fun updateDuhaConfig(transform: (PrayerConfig) -> PrayerConfig) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { current ->
            val nextConfig = transform(current.duhaConfig).copy(
                preAlertEnabled = false,
                dndEnabled = false,
            )
            current.copy(duhaConfig = nextConfig)
        }
        PrayerScheduler.scheduleAll(ctx, updated)
    }

    fun updateHijriOffset(offset: Int) = viewModelScope.launch {
        val updated = store.updatePrayerSettings { it.copy(hijriDayOffset = offset.coerceIn(-2, 2)) }
        PrayerCompactWidgetProvider.refreshAll(ctx)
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

    /* ── App Updates (GitHub Releases) ──────────────────────────────────────────────────────── */

    private suspend fun handleAppVersionUpgradeAndAutoCheck(currentSettings: ClockSettings) {
        val currentVersionCode = BuildConfig.VERSION_CODE
        val lastSeen = currentSettings.updates.lastSeenVersionCode
        if (lastSeen == 0) {
            store.update { it.copy(updates = it.updates.copy(lastSeenVersionCode = currentVersionCode)) }
        } else if (currentVersionCode > lastSeen) {
            updateRepository.clearCachedUpdates()
            Notifications.hideUpdateAvailable(ctx)
            _postUpdateBannerVersion.value = BuildConfig.VERSION_NAME
            store.update {
                it.copy(updates = it.updates.copy(lastSeenVersionCode = currentVersionCode, notifiedTag = ""))
            }
        }

        val now = System.currentTimeMillis()
        if (currentSettings.updates.autoCheck &&
            now - currentSettings.updates.lastCheckMillis >= AUTO_UPDATE_CHECK_INTERVAL_MS
        ) {
            checkForUpdates(manual = false)
        }
    }

    fun dismissPostUpdateBanner() {
        _postUpdateBannerVersion.value = null
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        updateSettings { it.copy(updates = it.updates.copy(autoCheck = enabled)) }
    }

    fun setUpdateRepo(rawRepo: String): Boolean {
        val normalized = normalizeRepoSlug(rawRepo) ?: return false
        updateSettings {
            it.copy(updates = it.updates.copy(repo = normalized, notifiedTag = "", lastCheckMillis = 0L))
        }
        return true
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (_updateState.value is UpdateUiState.Checking ||
            _updateState.value is UpdateUiState.Downloading ||
            _updateState.value is UpdateUiState.Verifying
        ) return

        viewModelScope.launch {
            val currentSettings = store.settingsNow()
            val repo = currentSettings.updates.repo
            if (manual) _updateState.value = UpdateUiState.Checking

            val result = updateRepository.fetchLatestRelease(repo, preferDebug = BuildConfig.DEBUG)
            val now = System.currentTimeMillis()
            result.onSuccess { release ->
                lastCheckedRelease = release
                val newer = isReleaseNewer(
                    installedVersionName = BuildConfig.VERSION_NAME,
                    installedVersionCode = BuildConfig.VERSION_CODE.toLong(),
                    release = release,
                )
                if (newer) {
                    _updateState.value = UpdateUiState.Available(release)
                    val shouldNotify = manual || currentSettings.updates.notifiedTag != release.tagName
                    if (shouldNotify) {
                        Notifications.showUpdateAvailable(ctx, release)
                    }
                    store.update {
                        it.copy(updates = it.updates.copy(lastCheckMillis = now, notifiedTag = release.tagName))
                    }
                } else {
                    Notifications.hideUpdateAvailable(ctx)
                    store.update { it.copy(updates = it.updates.copy(lastCheckMillis = now)) }
                    if (manual || _updateState.value !is UpdateUiState.Success) {
                        _updateState.value = UpdateUiState.UpToDate(now, release.tagName)
                    }
                }
            }.onFailure { error ->
                if (manual) {
                    _updateState.value = UpdateUiState.Error(
                        message = error.message ?: "Impossible de vérifier les mises à jour sur GitHub."
                    )
                }
            }
        }
    }

    fun downloadAndInstallUpdate(overrideRelease: GitHubReleaseInfo? = null) {
        val release = overrideRelease ?: when (val s = _updateState.value) {
            is UpdateUiState.Available -> s.release
            is UpdateUiState.PermissionRequired -> s.release
            is UpdateUiState.ReadyToInstall -> s.release
            is UpdateUiState.Error -> s.release
            else -> lastCheckedRelease
        } ?: return

        if (updateDownloadJob?.isActive == true) return
        lastCheckedRelease = release

        updateDownloadJob = viewModelScope.launch {
            try {
                _updateState.value = UpdateUiState.Downloading(
                    release = release,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = release.apkSizeBytes,
                )

                val downloadResult = updateRepository.downloadApk(release) { downloaded, total ->
                    val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    _updateState.value = UpdateUiState.Downloading(
                        release = release,
                        progress = fraction,
                        downloadedBytes = downloaded,
                        totalBytes = total,
                    )
                }

                val apk = downloadResult.getOrElse { err ->
                    if (err is CancellationException) throw err
                    _updateState.value = UpdateUiState.Error(
                        message = err.message ?: "Échec du téléchargement de la mise à jour.",
                        release = release,
                    )
                    return@launch
                }

                _updateState.value = UpdateUiState.Verifying(release)
                val verification = withContext(Dispatchers.IO) {
                    AppUpdateVerifier.verify(ctx, apk.file, release, apk.sha256Hex)
                }
                if (verification is ApkVerificationResult.Invalid) {
                    apk.file.delete()
                    _updateState.value = UpdateUiState.Error(
                        message = verification.reason,
                        release = release,
                    )
                    return@launch
                }

                launchInstallForVerifiedApk(release, apk.file)
            } catch (cancelled: CancellationException) {
                _updateState.value = UpdateUiState.Available(release)
                throw cancelled
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        val release = lastCheckedRelease
        _updateState.value = if (release != null) UpdateUiState.Available(release) else UpdateUiState.Idle
    }

    fun retryPendingInstall() {
        val current = _updateState.value
        val (release, path) = when (current) {
            is UpdateUiState.PermissionRequired -> current.release to current.apkPath
            is UpdateUiState.ReadyToInstall -> current.release to current.apkPath
            is UpdateUiState.Error -> {
                val r = current.release ?: return
                val p = current.retryInstallPath ?: run {
                    downloadAndInstallUpdate(r)
                    return
                }
                r to p
            }
            else -> return
        }
        val file = File(path)
        if (!file.exists() || file.length() <= 0L) {
            downloadAndInstallUpdate(release)
            return
        }
        viewModelScope.launch {
            launchInstallForVerifiedApk(release, file)
        }
    }

    fun onInstallPermissionResume() {
        val current = _updateState.value
        if (current is UpdateUiState.PermissionRequired && AppUpdateInstaller.canInstallPackages(ctx)) {
            val file = File(current.apkPath)
            if (file.exists()) {
                _updateState.value = UpdateUiState.ReadyToInstall(current.release, current.apkPath)
            }
        }
    }

    private suspend fun launchInstallForVerifiedApk(release: GitHubReleaseInfo, apkFile: File) {
        if (!AppUpdateInstaller.canInstallPackages(ctx)) {
            _updateState.value = UpdateUiState.PermissionRequired(release, apkFile.absolutePath)
            return
        }
        _updateState.value = UpdateUiState.Installing(release)
        val commitResult = withContext(Dispatchers.IO) {
            AppUpdateInstaller.commitInstallSession(ctx, apkFile)
        }
        if (commitResult.isFailure) {
            val fallbackResult = AppUpdateInstaller.launchSystemInstallerFallback(ctx, apkFile)
            if (fallbackResult.isFailure) {
                _updateState.value = UpdateUiState.Error(
                    message = commitResult.exceptionOrNull()?.message
                        ?: "Impossible de lancer l'installeur Android.",
                    release = release,
                    retryInstallPath = apkFile.absolutePath,
                )
            }
        }
    }

    /** Seeds the first-time alarm picker with a sensible tomorrow-morning one-shot. */
    fun blankAlarm(): Alarm = Alarm(
        id = 0L,
        time = LocalTime.of(7, 0),
        label = "",
        days = emptySet<DayOfWeek>(),
    )

    companion object {
        private const val AUTO_UPDATE_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    }
}
