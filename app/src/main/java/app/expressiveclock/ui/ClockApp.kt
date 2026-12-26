package app.expressiveclock.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import app.expressiveclock.ui.screens.PresetEditor
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.distinctUntilChanged


import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import app.expressiveclock.ui.screens.SelectionToolbar
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.LocalActivity
import android.view.WindowManager
import android.os.SystemClock
import app.expressiveclock.core.TimerState
import androidx.lifecycle.viewmodel.compose.viewModel
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.Alarm
import app.expressiveclock.core.CalendarEvent
import app.expressiveclock.core.WorldCity
import app.expressiveclock.data.order
import app.expressiveclock.ui.screens.AlarmsScreen
import app.expressiveclock.ui.screens.CalendarScreen
import app.expressiveclock.ui.screens.OnboardingScreen
import app.expressiveclock.ui.screens.PrayersScreen
import app.expressiveclock.ui.screens.StopwatchScreen
import app.expressiveclock.ui.screens.SettingsScreen
import app.expressiveclock.ui.screens.TimersScreen
import app.expressiveclock.ui.sheets.AlarmEditSheet
import app.expressiveclock.ui.sheets.CalendarEventSheet
import app.expressiveclock.ui.sheets.NewAlarmPickerSheet
import app.expressiveclock.ui.sheets.AddCitySheet
import app.expressiveclock.ui.sheets.PrayerLocationSheet
import app.expressiveclock.ui.theme.ClockTheme
import androidx.compose.runtime.CompositionLocalProvider
import app.expressiveclock.ui.responsive.LocalAppWindowSizeInfo
import app.expressiveclock.ui.responsive.rememberAppWindowSizeInfo

/** Breathing room between the dock and the navigation bar. */
private val DOCK_CLEARANCE = 20.dp

/**
 * How much of the bottom of every screen the floating dock is standing on.
 *
 * Derived from [DOCK_HEIGHT] rather than restated as a number. It was written out as a literal 96
 * once ("64 of pill, 20 under it, 12 above the last row"), and the moment the pill grew to 72 the
 * comment was still true and the constant was silently 8 dp short, which shows up as the last row
 * of every list tucked a little too far under the dock. There is nothing to notice and nothing to
 * fail; it just quietly looks wrong.
 */
internal val DOCK_RESERVE = DOCK_HEIGHT + DOCK_CLEARANCE + 12.dp

internal val LocalAlarmCards24Hour = androidx.compose.runtime.staticCompositionLocalOf { false }

enum class Tab(val label: String, val icon: ImageVector, val key: String) {
    PRAYERS("Prayers", Icons.Outlined.Mosque, Notifications.TAB_PRAYERS),
    ALARMS("Alarms", Icons.Outlined.Alarm, Notifications.TAB_ALARMS),
    CALENDAR("Calendar", Icons.Outlined.CalendarMonth, Notifications.TAB_CALENDAR),
    WORLD("World Clock", Icons.Outlined.Public, "world"),
    TIMERS("Timers", Icons.Outlined.HourglassEmpty, Notifications.TAB_TIMERS),
    STOPWATCH("Stopwatch", Icons.Outlined.Timer, Notifications.TAB_STOPWATCH),
}

/**
 * The app shell.
 *
 * Navigation is [ClockDock], a floating pill with a detached add button and no navigation bar, so
 * the alarm grid and the world-clock list run full-bleed to the bottom edge. That component owes
 * the accessibility contract a `ShortNavigationBar` would have supplied for free; see its own
 * documentation for what it pays and why.
 *
 * Settings are always available from the top-right gear, regardless of which page is visible.
 */
@Composable
fun ClockApp(
    startTab: String? = null,
    startRequestId: Long = 0L,
    openUpdatesRequestId: Long = 0L,
    coldStart: Boolean = true,
    vm: ClockViewModel = viewModel(),
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isSettingsLoaded by vm.isSettingsLoaded.collectAsStateWithLifecycle()
    val cities by vm.cities.collectAsStateWithLifecycle()
    val updateState by vm.updateState.collectAsStateWithLifecycle()
    val postUpdateBannerVersion by vm.postUpdateBannerVersion.collectAsStateWithLifecycle()
    val windowSizeInfo = rememberAppWindowSizeInfo()

    val worldGrid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val worldCollapse = rememberSaveable { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var worldStyleInitialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isSettingsLoaded) {
        if (isSettingsLoaded && !worldStyleInitialized) {
            worldCollapse.floatValue = if (settings.world.defaultStyle == app.expressiveclock.data.WorldClockStyle.DIGITAL) 1f else 0f
            worldStyleInitialized = true
        }
    }
    val worldPresentation = remember(worldGrid) { app.expressiveclock.ui.screens.WorldClockPresentation(worldGrid, worldCollapse) }
    val analogueMotion = rememberSaveable(stateSaver = app.expressiveclock.ui.screens.ClockHandMotionSaver) {
        mutableStateOf(app.expressiveclock.ui.screens.ClockHandMotion(java.time.ZoneId.systemDefault()))
    }
    ClockTheme(settings.theme) {
        val systemUse24h = rememberSystem24HourFormat()
        CompositionLocalProvider(LocalAppWindowSizeInfo provides windowSizeInfo,
            LocalSystem24HourFormat provides systemUse24h,
            LocalAlarmCards24Hour provides settings.alarms.hourFormat.uses24HourTime(systemUse24h),
            app.expressiveclock.ui.screens.LocalWorldClockPresentation provides worldPresentation,
            app.expressiveclock.ui.screens.LocalClockHandMotion provides analogueMotion) {
        val defaultTab = initialClockTab(coldStart, settings.defaultStartupPage, settings.lastPrimaryPage)

        var tab by rememberSaveable { mutableStateOf<Tab?>(null) }
        var handledStartRequest by rememberSaveable { mutableStateOf<Long?>(null) }

        val navigation = resolveStartupNavigation(tab, startTab, startRequestId, handledStartRequest,
            isSettingsLoaded, defaultTab)
        LaunchedEffect(navigation) {
            tab = navigation.tab
            handledStartRequest = navigation.handledRequestId
        }

        val activeTab = navigation.tab ?: defaultTab
        LaunchedEffect(tab, handledStartRequest, startRequestId) {
            if (handledStartRequest == startRequestId) tab?.let(vm::rememberPrimaryPage)
        }
        LaunchedEffect(activeTab) {
            if (activeTab != Tab.WORLD) {
                worldPresentation.deletionSelection.value = emptySet()
                worldPresentation.deletionConfirmation.value = false
            }
        }

        var editing by remember(startRequestId) { mutableStateOf<Alarm?>(null) }
        var alarmEditorCancelling by remember(startRequestId) { mutableStateOf(false) }
        var alarmEditorRequest by remember(startRequestId) { mutableIntStateOf(0) }
        var showNewAlarmPicker by remember(startRequestId) { mutableStateOf(false) }
        var revealAlarmId by remember { mutableStateOf<Long?>(null) }
        var alarmsAtPickerOpen by remember(startRequestId) { mutableStateOf(emptySet<Long>()) }
        var newAlarmConfirmation by remember(startRequestId) { mutableStateOf<Alarm?>(null) }
        fun openNewAlarmPicker() {
            alarmsAtPickerOpen = vm.alarms.value.mapTo(mutableSetOf()) { it.id }
            showNewAlarmPicker = true
        }
        var showNewTimerPreset by rememberSaveable(startRequestId) { mutableStateOf(false) }
        var revealTimerPresetId by remember { mutableStateOf<String?>(null) }
        var showAddCitySheet by rememberSaveable(startRequestId) { mutableStateOf(false) }
        var showPrayerLocationSheet by rememberSaveable(startRequestId) { mutableStateOf(false) }
        var selectedCalendarDateIso by rememberSaveable { mutableStateOf(java.time.LocalDate.now().toString()) }
        val selectedCalendarDate = remember(selectedCalendarDateIso) {
            runCatching { java.time.LocalDate.parse(selectedCalendarDateIso) }.getOrElse { java.time.LocalDate.now() }
        }
        var editingCalendarEvent by remember(startRequestId) { mutableStateOf<CalendarEvent?>(null) }
        var showCalendarEventSheet by rememberSaveable(startRequestId) { mutableStateOf(false) }
        var selectedWorldCityId by rememberSaveable { mutableStateOf<String?>(null) }
        var alarmSelectionCount by remember(startRequestId) { mutableIntStateOf(0) }
        var clearSelectionSignal by remember { mutableIntStateOf(0) }
        var deleteClickSignal by remember { mutableIntStateOf(0) }
        var showSettings by rememberSaveable(startRequestId) { mutableStateOf(false) }
        val activity = LocalActivity.current
        val timerAlertScope = rememberCoroutineScope()
        val timerPageVisible by rememberUpdatedState(activeTab == Tab.TIMERS && !showSettings && !showNewTimerPreset)
        LifecycleResumeEffect(activity) {
            val watcher = timerAlertScope.launch {
                app.expressiveclock.alarm.AlarmService.ringingTimer.collect { id ->
                    if (id != null && !timerPageVisible) activity?.startActivity(
                        app.expressiveclock.alarm.TimerRingActivity.launchIntent(activity, id)
                    )
                }
            }
            onPauseOrDispose { watcher.cancel() }
        }
        val timerSession by vm.timer.collectAsStateWithLifecycle()
        timerSession?.takeIf { it.state == TimerState.RUNNING }?.let { timer ->
            LifecycleResumeEffect(timer.id, timer.deadlineElapsedMillis) {
                // Keep the in-app countdown and ringer on the same elapsed-time deadline.
                // AlarmManager remains responsible when the app isn't resumed.
                val deadline = timerAlertScope.launch {
                    delay((timer.deadlineElapsedMillis - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    vm.expireTimer(timer.id)
                }
                onPauseOrDispose { deadline.cancel() }
            }
        }
        val stopwatchSession by vm.stopwatch.collectAsStateWithLifecycle()
        val timerAwake = settings.timers.keepScreenAwake && activeTab == Tab.TIMERS &&
            timerSession?.let {
                it.state == TimerState.RUNNING && it.deadlineElapsedMillis > SystemClock.elapsedRealtime()
            } == true
        val stopwatchAwake = settings.keepStopwatchAwake && activeTab == Tab.STOPWATCH && stopwatchSession.running
        val window = LocalActivity.current?.window
        if (!showSettings && (timerAwake || stopwatchAwake) && window != null) {
            LifecycleResumeEffect(window) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                onPauseOrDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
        }
        val settingsProgress = remember(startRequestId) { Animatable(if (showSettings) 1f else 0f) }
        val settingsBackCard = remember(startRequestId) { PredictiveBackCard() }
        val scope = rememberCoroutineScope()
        val wideClockPages = app.expressiveclock.ui.screens.useWideClockPages(
            windowSizeInfo.screenWidthDp.value, windowSizeInfo.screenHeightDp.value,
            androidx.compose.ui.platform.LocalDensity.current.fontScale)

        fun openSettings() {
            if (showSettings) return
            showSettings = true
            scope.launch {
                settingsProgress.snapTo(0f)
                settingsProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
                )
            }
        }

        fun closeSettings() {
            if (settingsBackCard.active) return
            scope.launch {
                settingsProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                )
                showSettings = false
            }
        }

        var openUpdatesPage by rememberSaveable { mutableStateOf(false) }
        var handledOpenUpdatesRequest by rememberSaveable { mutableStateOf(0L) }
        LaunchedEffect(openUpdatesRequestId) {
            if (openUpdatesRequestId > 0L && openUpdatesRequestId != handledOpenUpdatesRequest) {
                handledOpenUpdatesRequest = openUpdatesRequestId
                openUpdatesPage = true
                openSettings()
            }
        }
        PredictiveBackCardHandler(settingsBackCard, enabled = showSettings) {
            showSettings = false
            openUpdatesPage = false
            settingsProgress.snapTo(0f)
        }
        val alarmConfirmations = remember(scope) { AlarmConfirmationPresenter(scope) }
        val snackbar = alarmConfirmations.hostState
        LaunchedEffect(postUpdateBannerVersion, showSettings) {
            val upgradedVersion = postUpdateBannerVersion
            if (upgradedVersion != null && !showSettings) {
                alarmConfirmations.show("Application mise à jour vers v$upgradedVersion")
            }
        }
        fun confirmAlarm(saved: Alarm) {
            if (!saved.enabled) return
            val now = java.time.ZonedDateTime.now()
            saved.nextFire(now)?.let { next ->
                alarmConfirmations.show("Alarm in ${app.expressiveclock.core.alarmConfirmationUntil(now, next)}")
            }
        }
        fun saveWithConfirmation(draft: Alarm, onAccepted: () -> Unit) {
            vm.saveAlarm(draft, onSaved = { saved ->
                if (draft.id == 0L) revealAlarmId = saved.id
                if (showNewAlarmPicker) newAlarmConfirmation = saved else confirmAlarm(saved)
                onAccepted()
            },
                onInvalid = { editing = it; showNewAlarmPicker = false; alarmEditorRequest++ })
        }

        // Asked once, on first composition. Denying it costs the notifications and nothing else.
        // The alarm still rings, because the ringer is a foreground service and audio, not a post.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            LaunchedEffect(Unit) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }

        val showOnboarding = !settings.hasCompletedInitialSetup
        var isPostOnboardingStaggerToken by rememberSaveable { mutableIntStateOf(0) }

        val onboardingTransition = updateTransition(targetState = showOnboarding, label = "onboardingTransition")

        onboardingTransition.AnimatedContent(
            transitionSpec = {
                if (!targetState) {
                    slideInHorizontally(
                        animationSpec = spring(stiffness = 380f, dampingRatio = 0.82f),
                        initialOffsetX = { width -> width },
                    ) + fadeIn(tween(220)) togetherWith
                        slideOutHorizontally(
                            animationSpec = spring(stiffness = 380f, dampingRatio = 0.82f),
                            targetOffsetX = { width -> -width },
                        ) + fadeOut(tween(200))
                } else {
                    fadeIn(tween(200)) togetherWith fadeOut(tween(200))
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { isSetup ->
            if (isSetup) {
                OnboardingScreen(
                    onComplete = {
                        isPostOnboardingStaggerToken = 1
                        vm.updateSettings { it.copy(hasCompletedInitialSetup = true) }
                    },
                )
            } else {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).clipToBounds()) {
                    Box(
                        modifier = settingsBackCard.background(Modifier.fillMaxSize())
                            .then(if (showSettings) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier)
                            .graphicsLayer {
                                if (!settingsBackCard.active) {
                                    val p = settingsProgress.value
                                    translationX = -size.width * 0.12f * p
                                    alpha = 1f - 0.06f * p
                                } else {
                                    translationX = 0f
                                    alpha = 1f
                                }
                            },
                    ) {
                Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = DOCK_RESERVE)) { AlarmConfirmation(it) } },
            topBar = {
                if ((activeTab == Tab.ALARMS && alarmSelectionCount > 0) ||
                    (activeTab == Tab.WORLD && worldPresentation.deletionSelection.value.isNotEmpty())) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .height(52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SelectionToolbar(
                            selectedCount = if (activeTab == Tab.WORLD) worldPresentation.deletionSelection.value.size else alarmSelectionCount,
                            onClearSelection = {
                                if (activeTab == Tab.WORLD) worldPresentation.deletionSelection.value = emptySet()
                                else clearSelectionSignal++
                            },
                            onDeleteClick = {
                                if (activeTab == Tab.WORLD) worldPresentation.deletionConfirmation.value = true
                                else deleteClickSignal++
                            },
                            deleteDescription = if (activeTab == Tab.WORLD) "Delete selected locations" else "Delete selected alarms",
                        )
                    }
                } else {
                    TopAppBar(
                        title = {},
                        actions = {
                            IconButton(onClick = ::openSettings) {
                                Icon(
                                    Icons.Outlined.Settings,
                                    contentDescription = "Settings",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    )
                }
            },
        ) { padding ->
            // Keep the bars' insets but let each screen own its horizontal margin, so a grid
            // and a full-bleed dial can differ without fighting the Scaffold.
            //
            // The dock floats over the content rather than displacing it, so the space it occupies
            // has to be reserved here by hand; otherwise the last alarm tile sits under the pill.
            val ld = LocalLayoutDirection.current
            val underDock = padding.calculateBottomPadding() + DOCK_RESERVE
            val body = PaddingValues(
                start = padding.calculateStartPadding(ld) + 16.dp,
                end = padding.calculateEndPadding(ld) + 16.dp,
                top = padding.calculateTopPadding(),
                bottom = underDock,
            )
            val edgeToEdge = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = underDock,
            )

          GlassBackdrop(Modifier.fillMaxSize()) {
            val pagerState = rememberPagerState(initialPage = activeTab.ordinal, pageCount = { Tab.entries.size })
            var pagerNavigationTarget by remember { mutableStateOf<Int?>(null) }
            var pagerNavigationRequest by remember { mutableIntStateOf(0) }
            var settledDockTab by remember { mutableStateOf(activeTab) }
            val dockIndicatorAnim = remember { Animatable(activeTab.ordinal.toFloat()) }
            var useDockIndicatorOverride by remember { mutableStateOf(false) }
            val jumpAlpha = remember { Animatable(1f) }
            val jumpShiftFraction = remember { Animatable(0f) }

            val navigateToTab: (Tab) -> Unit = { target ->
                pagerNavigationTarget = target.ordinal
                pagerNavigationRequest++
                settledDockTab = target
                tab = target
            }

            LaunchedEffect(activeTab, pagerNavigationRequest) {
                val destination = activeTab.ordinal
                val currentPos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                val pages = destination - currentPos
                val absPages = kotlin.math.abs(pages)
                val needsScroll = pagerState.currentPage != destination ||
                    kotlin.math.abs(pagerState.currentPageOffsetFraction) > 0.001f
                if (!needsScroll) {
                    useDockIndicatorOverride = false
                    jumpAlpha.snapTo(1f)
                    jumpShiftFraction.snapTo(0f)
                    pagerNavigationTarget = null
                    return@LaunchedEffect
                }
                pagerNavigationTarget = destination
                val request = pagerNavigationRequest
                val easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                try {
                    if (absPages <= 1.05f && !useDockIndicatorOverride) {
                        // Adjacent tab click: glide pager and dock indicator in 1:1 lockstep.
                        jumpAlpha.snapTo(1f)
                        jumpShiftFraction.snapTo(0f)
                        with(pagerState) {
                            scroll {
                                updateTargetPage(destination)
                                val distance = getOffsetDistanceInPages(destination) *
                                    (layoutInfo.pageSize + layoutInfo.pageSpacing)
                                var consumed = 0f
                                animate(0f, distance, animationSpec = tween(220, easing = easing)) { value, _ ->
                                    consumed += scrollBy(value - consumed)
                                }
                            }
                        }
                    } else {
                        // Multi-page jump: avoid scrolling 3–5 heavy screens across the GPU at once.
                        // Keep the dock indicator gliding continuously while cross-sliding the destination page.
                        val startIndicator = if (useDockIndicatorOverride) dockIndicatorAnim.value else currentPos
                        val direction = if (pages >= 0f) 1f else -1f
                        dockIndicatorAnim.snapTo(startIndicator)
                        useDockIndicatorOverride = true
                        kotlinx.coroutines.coroutineScope {
                            launch {
                                dockIndicatorAnim.animateTo(
                                    destination.toFloat(),
                                    animationSpec = tween(260, easing = easing),
                                )
                            }
                            launch {
                                jumpAlpha.snapTo(0.35f)
                                jumpShiftFraction.snapTo(direction * 0.055f)
                                pagerState.scrollToPage(destination)
                                launch {
                                    jumpAlpha.animateTo(1f, tween(210, easing = easing))
                                }
                                jumpShiftFraction.animateTo(0f, tween(240, easing = easing))
                            }
                        }
                    }
                } finally {
                    // A user drag can cancel the animation. Release that request,
                    // without clearing a newer bottom-bar tap that replaced it.
                    if (request == pagerNavigationRequest) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            useDockIndicatorOverride = false
                            jumpAlpha.snapTo(1f)
                            jumpShiftFraction.snapTo(0f)
                            pagerNavigationTarget = null
                        }
                    }
                }
            }

            val latestStartRequestId by rememberUpdatedState(startRequestId)
            LaunchedEffect(pagerState) {
                snapshotFlow { Triple(pagerState.settledPage, pagerNavigationTarget, pagerState.isScrollInProgress) }
                    .distinctUntilChanged().drop(1).collect { (page, requested, scrolling) ->
                        // Intermediate programmatic settlements must not overwrite a newer tap.
                        if (handledStartRequest == latestStartRequestId && requested == null && !scrolling) {
                            settledDockTab = Tab.entries[page]
                            tab = settledDockTab
                        }
                    }
            }
            // The same retained pager serves compact and wide layouts. Each wide clock
            // destination keeps its two-pane composition instead of showing the phone screen.
            val pageContent: @Composable (Tab) -> Unit = { current ->
                when (if (current == Tab.WORLD) Tab.ALARMS else current) {
                    Tab.ALARMS -> {
                        val alarms by vm.alarms.collectAsStateWithLifecycle()
                        val prayerSettings by vm.prayerSettings.collectAsStateWithLifecycle()
                        val alarmCards: @Composable (Modifier, Boolean, PaddingValues) -> Unit =
                            { layout, single, insets ->
                            // Persist immediately, then introduce the saved card after the sheet closes.
                            val visibleAlarms = if (showNewAlarmPicker) alarms.filter { it.id in alarmsAtPickerOpen } else alarms
                            AlarmsScreen(alarms = visibleAlarms, weekStart = settings.alarms.weekStart,
                                showLabels = settings.alarms.showLabels,
                                staggerEntranceToken = isPostOnboardingStaggerToken,
                                onStaggerConsumed = { isPostOnboardingStaggerToken = 0 },
                                onToggle = { vm.toggleAlarm(it, ::confirmAlarm, onInvalid = { rejected -> editing = rejected; alarmEditorRequest++ }) },
                                onEdit = { alarmEditorCancelling = false; editing = it },
                                onAddAlarm = ::openNewAlarmPicker,
                                revealAlarmId = revealAlarmId.takeIf { current == Tab.ALARMS && !showNewAlarmPicker && editing == null },
                                onAlarmRevealed = { if (revealAlarmId == it) revealAlarmId = null },
                                onDeleteAlarms = { vm.deleteAlarms(it) },
                                onSelectionCountChange = { alarmSelectionCount = it },
                                clearSelectionSignal = clearSelectionSignal, deleteClickSignal = deleteClickSignal,
                                editingAlarm = editing.takeUnless { alarmEditorCancelling }, widePane = single,
                                prayerSettings = prayerSettings,
                                onOpenPrayers = { navigateToTab(Tab.PRAYERS) },
                                contentPadding = insets, modifier = layout)
                        }
                        if (wideClockPages) {
                            app.expressiveclock.ui.screens.WideClockPages(
                                worldSelected = current == Tab.WORLD,
                                panesOnly = true,
                                worldHourFormat = settings.world.hourFormat,
                                cities = cities, selectedCityId = selectedWorldCityId,
                                onSelectCity = { selectedWorldCityId = it.id },
                                onShowLocalTime = { selectedWorldCityId = null },
                                paneInsets = edgeToEdge,
                                alarmContent = { alarmCards(it, true, PaddingValues(
                                    top = edgeToEdge.calculateTopPadding() + 8.dp,
                                    bottom = underDock,
                                )) },
                                showAlarmEditor = false,
                                alarmEditor = {},
                                modifier = Modifier.padding(
                                    start = body.calculateStartPadding(ld),
                                    end = body.calculateEndPadding(ld),
                                ))
                        } else {
                            val phoneTab = current
                            androidx.compose.runtime.key(phoneTab) {
                                if (phoneTab == Tab.WORLD) app.expressiveclock.ui.screens.WorldClockPanel(
                                    flatPortrait = true, cities = cities, selectedCityId = selectedWorldCityId,
                                    hourFormat = settings.world.hourFormat,
                                    onSelectCity = { selectedWorldCityId = it.id },
                                    onShowLocalTime = { selectedWorldCityId = null },
                                    bottomClearance = underDock,
                                    horizontalContentInset = 16.dp,
                                    modifier = Modifier.padding(
                                        start = padding.calculateStartPadding(ld),
                                        end = padding.calculateEndPadding(ld),
                                        top = (body.calculateTopPadding() - 8.dp).coerceAtLeast(0.dp),
                                    ))
                                else {
                                    alarmCards(
                                        Modifier,
                                        false,
                                        PaddingValues(
                                            start = 16.dp + padding.calculateStartPadding(ld),
                                            end = 16.dp + padding.calculateEndPadding(ld),
                                            top = padding.calculateTopPadding(),
                                            bottom = underDock,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    Tab.WORLD -> Unit // Routed to the clock content branch above.

                    Tab.TIMERS -> {
                        val timer = timerSession
                        // Sample a fresh clock for the first frame of every new session.
                        val now by androidx.compose.runtime.key(timer?.id) {
                            rememberElapsedTicker(active = timer != null)
                        }
                        TimersScreen(
                            timer = timer,
                            draft = vm.draftDuration,
                            nowElapsedMillis = now,
                            presets = settings.timers.presets,
                            pageVisible = timerPageVisible,
                            revealPresetId = revealTimerPresetId,
                            onPresetRevealed = { if (revealTimerPresetId == it) revealTimerPresetId = null },
                            incrementSeconds = settings.timers.incrementSeconds,
                            onDigit = vm::pressDigit,
                            onBackspace = vm::backspace,
                            onResetDraft = vm::resetTimerDraft,
                            onPreset = vm::startTimerPreset,
                            onPresetsChanged = { change ->
                                vm.updateSettings { it.copy(timers = it.timers.copy(presets = change(it.timers.presets))) }
                            },
                            onStart = vm::startTimer,
                            onPauseResume = { vm.pauseOrResumeTimer() },
                            onExtend = { vm.extendTimer() },
                            onCancel = { vm.cancelTimer() },
                            contentPadding = edgeToEdge,
                        )
                    }

                    Tab.STOPWATCH -> {
                        val sw = stopwatchSession
                        val now by rememberElapsedTicker(active = sw.running)
                        StopwatchScreen(
                            stopwatch = sw,
                            showHours = settings.stopwatchShowHours,
                            nowElapsedMillis = now,
                            onToggle = { vm.toggleStopwatch(sw.running) },
                            onStart = { vm.toggleStopwatch(expectedRunning = false) },
                            onLap = { vm.lap() },
                            onReset = { vm.resetStopwatch() },
                            contentPadding = edgeToEdge,
                        )
                    }

                    Tab.PRAYERS -> {
                        val prayerSettings by vm.prayerSettings.collectAsStateWithLifecycle()
                        PrayersScreen(
                            prayerSettings = prayerSettings,
                            onUpdatePrayer = vm::updatePrayerConfig,
                            onUpdateDuha = vm::updateDuhaConfig,
                            onAdjustHijriOffset = vm::updateHijriOffset,
                            onOpenLocationPicker = { showPrayerLocationSheet = true },
                            contentPadding = edgeToEdge,
                        )
                    }

                    Tab.CALENDAR -> {
                        val calendarEvents by vm.calendarEvents.collectAsStateWithLifecycle()
                        CalendarScreen(
                            events = calendarEvents,
                            weekStart = settings.alarms.weekStart,
                            selectedDate = selectedCalendarDate,
                            onSelectDate = { selectedCalendarDateIso = it.toString() },
                            onAddEvent = { date ->
                                selectedCalendarDateIso = date.toString()
                                editingCalendarEvent = null
                                showCalendarEventSheet = true
                            },
                            onEditEvent = { event ->
                                editingCalendarEvent = event
                                showCalendarEventSheet = true
                            },
                            contentPadding = edgeToEdge,
                        )
                    }
                }
            }

            // Scrollable takes the first down during an active scroll to catch a fling.
            // A dock-driven arrival at Stopwatch must let that down reach its controls.
            val arrivingAtStopwatch = pagerNavigationTarget == Tab.STOPWATCH.ordinal
            val pageGesturesEnabled = !arrivingAtStopwatch && !showSettings && !showAddCitySheet && !showPrayerLocationSheet && !showCalendarEventSheet && !showNewAlarmPicker && !showNewTimerPreset && editing == null &&
                alarmSelectionCount == 0 && worldPresentation.deletionSelection.value.isEmpty() && !worldPresentation.timelineTouchActive && !worldPresentation.cityGestureActive
            // The shared clock is a sibling of the pager. Route unconsumed horizontal
            // drags through the same state so its new tap target cannot block page swipes.
            val wideLookAheadGlow = remember { app.expressiveclock.ui.screens.LookAheadGlow() }
            val colors = MaterialTheme.colorScheme
            val lookAheadProgress = remember(pagerState) {
                {
                    val worldPage = Tab.WORLD.ordinal
                    val target = pagerNavigationTarget
                    if (target != null && target != worldPage && pagerState.settledPage != worldPage) {
                        // Direct navigation can cross World Clock without visiting it.
                        0f
                    } else {
                        val page = pagerState.currentPage + pagerState.currentPageOffsetFraction
                        (1f - kotlin.math.abs(page - worldPage)).coerceIn(0f, 1f)
                    }
                }
            }
            val glowLayer = if (wideClockPages) {
                wideLookAheadGlow.behindContent(colors.primary, colors.surface.luminance() < .5f, lookAheadProgress)
            } else Modifier
            Box(Modifier.fillMaxSize().then(glowLayer).scrollable(pagerState, Orientation.Horizontal,
                enabled = wideClockPages && pageGesturesEnabled, reverseDirection = ld == androidx.compose.ui.unit.LayoutDirection.Ltr,
                flingBehavior = PagerDefaults.flingBehavior(pagerState,
                    snapAnimationSpec = spring(stiffness = 420f, dampingRatio = 1f)))) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = Tab.entries.size - 1,
                key = { Tab.entries[it].key },
                userScrollEnabled = pageGesturesEnabled,
                flingBehavior = PagerDefaults.flingBehavior(pagerState,
                    snapAnimationSpec = spring(stiffness = 420f, dampingRatio = 1f)),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = jumpAlpha.value
                        translationX = jumpShiftFraction.value * size.width
                    },
            ) { pageContent(Tab.entries[it]) }

            if (wideClockPages) {
                // Keep the shared clock mounted for the Alarms and World Clock destinations
                // regardless of tab order, and fade it out cleanly over other tabs.
                val alarmsPage = Tab.ALARMS.ordinal
                val worldPage = Tab.WORLD.ordinal
                val directToAlarms = pagerNavigationTarget == alarmsPage &&
                    pagerState.settledPage != worldPage
                val onClockTab = pagerState.currentPage == alarmsPage || pagerState.currentPage == worldPage
                app.expressiveclock.ui.screens.WideClockPages(
                    worldSelected = !directToAlarms && pagerState.currentPage == worldPage,
                    clockOnly = true,
                    alarmDetailsOnly = directToAlarms,
                    lookAheadGlow = wideLookAheadGlow,
                    lookAheadProgress = lookAheadProgress,
                    worldHourFormat = settings.world.hourFormat,
                    clockProgress = {
                        val page = pagerState.currentPage + pagerState.currentPageOffsetFraction
                        val distA = kotlin.math.abs(page - alarmsPage)
                        val distW = kotlin.math.abs(page - worldPage)
                        if (distW < distA) 1f else 0f
                    },
                    cities = cities, selectedCityId = selectedWorldCityId,
                    onSelectCity = { selectedWorldCityId = it.id },
                    onShowLocalTime = { selectedWorldCityId = null },
                    alarmContent = {}, showAlarmEditor = false, alarmEditor = {},
                    modifier = Modifier.graphicsLayer {
                        val page = pagerState.currentPage + pagerState.currentPageOffsetFraction
                        val distA = kotlin.math.abs(page - alarmsPage)
                        val distW = kotlin.math.abs(page - worldPage)
                        val minDist = minOf(distA, distW)
                        translationX = when {
                            page < alarmsPage -> (alarmsPage - page) * size.width
                            page > worldPage -> -(page - worldPage) * size.width
                            else -> 0f
                        }
                        alpha = (1f - minDist).coerceIn(0f, 1f) * jumpAlpha.value
                    }.then(if (!onClockTab) Modifier.clearAndSetSemantics {} else Modifier).padding(body),
                )
            }

            }

            val latestActiveTab by rememberUpdatedState(activeTab)
            val dockTab by remember(pagerState) {
                androidx.compose.runtime.derivedStateOf {
                    if (pagerNavigationTarget == null) Tab.entries[pagerState.currentPage] else latestActiveTab
                }
            }
            ClockDock(
                destinations = Tab.entries,
                selected = dockTab,
                pagePosition = {
                    if (useDockIndicatorOverride) dockIndicatorAnim.value
                    else pagerState.currentPage + pagerState.currentPageOffsetFraction
                },
                onSelect = navigateToTab,
                showAdd = settledDockTab != Tab.STOPWATCH,
                addLabel = when (settledDockTab) {
                    Tab.WORLD -> "Add Location"
                    Tab.TIMERS -> "Add timer preset"
                    Tab.PRAYERS -> "Change prayer location"
                    Tab.CALENDAR -> "Add event"
                    else -> "Add alarm"
                },
                onAdd = {
                    when (settledDockTab) {
                        Tab.ALARMS -> openNewAlarmPicker()
                        Tab.WORLD -> showAddCitySheet = true
                        Tab.TIMERS -> showNewTimerPreset = true
                        Tab.PRAYERS -> showPrayerLocationSheet = true
                        Tab.CALENDAR -> {
                            editingCalendarEvent = null
                            showCalendarEventSheet = true
                        }
                        Tab.STOPWATCH -> Unit
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = DOCK_CLEARANCE),
                enableGlow = false,
            )
          }
            }
            }

            if (showSettings) {
                Box(
                    modifier = settingsBackCard.foreground(Modifier.fillMaxSize())
                        .graphicsLayer {
                            val p = if (settingsBackCard.active) 1f else settingsProgress.value
                            translationX = size.width * (1f - p)
                            alpha = 0.92f + 0.08f * p
                        },
                ) {
                    SettingsScreen(
                        settings = settings,
                        onChange = vm::updateSettings,
                        onBack = {
                            openUpdatesPage = false
                            closeSettings()
                        },
                        onReopenOnboarding = {
                            openUpdatesPage = false
                            closeSettings()
                            vm.updateSettings { it.copy(hasCompletedInitialSetup = false) }
                        },
                        openUpdatesInitially = openUpdatesPage,
                        updateState = updateState,
                        postUpdateVersion = postUpdateBannerVersion,
                        onDismissPostUpdate = vm::dismissPostUpdateBanner,
                        onCheckForUpdates = { vm.checkForUpdates(manual = true) },
                        onDownloadAndInstallUpdate = { vm.downloadAndInstallUpdate() },
                        onCancelUpdateDownload = vm::cancelUpdateDownload,
                        onRetryUpdateInstall = vm::retryPendingInstall,
                        onToggleAutoCheckUpdates = vm::setAutoCheckUpdates,
                        onSaveUpdateRepo = vm::setUpdateRepo,
                        onInstallPermissionResume = vm::onInstallPermissionResume,
                    )
                }
            }
        }
    }
}

        // New and existing alarms share the same modal editor on every layout.
        editing?.let { draft ->
            androidx.compose.runtime.key(draft.id, alarmEditorRequest) {
                AlarmEditSheet(
                    initial = draft,
                    weekStart = settings.alarms.weekStart,
                    onCancelStarted = { alarmEditorCancelling = true },
                    onDismiss = { editing = null; alarmEditorCancelling = false },
                    onSave = { saveWithConfirmation(it) { editing = null } },
                    onDelete = if (draft.id == 0L) null else ({ id -> vm.deleteAlarm(id) }),
                )
            }
        }

        if (showNewAlarmPicker) {
            NewAlarmPickerSheet(
                initial = vm.blankAlarm(),
                weekStart = settings.alarms.weekStart,
                onDismiss = {
                    showNewAlarmPicker = false
                    newAlarmConfirmation?.let(::confirmAlarm)
                    newAlarmConfirmation = null
                },
                onSave = { alarm, onSaved -> saveWithConfirmation(alarm, onSaved) },
            )
        }

        if (showNewTimerPreset) {
            PresetEditor(preset = null, onDismiss = { showNewTimerPreset = false }) { preset ->
                if (timerSession == null) revealTimerPresetId = preset.id
                vm.updateSettings { it.copy(timers = it.timers.copy(presets = it.timers.presets + preset)) }
            }
        }

        if (showAddCitySheet) {
            AddCitySheet(
                existing = cities,
                nowUtcMillis = System.currentTimeMillis(),
                onAdd = { city: WorldCity ->
                    vm.addCity(city)
                    selectedWorldCityId = city.id
                },
                onDismiss = { showAddCitySheet = false },
            )
        }

        if (showPrayerLocationSheet) {
            val prayerSettings by vm.prayerSettings.collectAsStateWithLifecycle()
            PrayerLocationSheet(
                current = prayerSettings.resolvedLocation(),
                onSelect = { vm.updatePrayerLocation(it) },
                onDismiss = { showPrayerLocationSheet = false },
            )
        }

        if (showCalendarEventSheet) {
            val draft = editingCalendarEvent ?: CalendarEvent(
                id = 0L,
                title = "",
                date = selectedCalendarDate,
                endDate = selectedCalendarDate,
                allDay = false,
                startTime = java.time.LocalTime.of(9, 0),
                endTime = java.time.LocalTime.of(10, 0),
            )
            CalendarEventSheet(
                initial = draft,
                isNew = editingCalendarEvent == null,
                onSave = { vm.saveCalendarEvent(it) },
                onDelete = if (editingCalendarEvent == null) null else ({ vm.deleteCalendarEvent(it) }),
                onDismiss = {
                    showCalendarEventSheet = false
                    editingCalendarEvent = null
                },
            )
        }
        }
    }
}
