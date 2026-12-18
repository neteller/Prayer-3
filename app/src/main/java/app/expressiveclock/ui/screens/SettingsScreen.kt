package app.expressiveclock.ui.screens

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.style.TextAlign
import app.expressiveclock.ui.responsive.persistentScrollEdges
import app.expressiveclock.ui.sheets.AlarmEditorDragHandle
import app.expressiveclock.ui.sheets.AlarmNameCard
import app.expressiveclock.ui.sheets.AlarmSheetShape
import app.expressiveclock.ui.sheets.DeleteAlarmCard
import app.expressiveclock.ui.sheets.SheetHeaderButton
import app.expressiveclock.ui.sheets.alarmEditorImeLift
import app.expressiveclock.ui.sheets.alarmTickerViewportHeight
import app.expressiveclock.ui.sheets.rememberAlarmKeyboardDismissal
import app.expressiveclock.ui.progressiveFalloffs
import app.expressiveclock.ui.systemBarFalloffs
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.path
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.expressiveclock.R
import app.expressiveclock.data.IslandProfile
import app.expressiveclock.data.IslandCalibration
import app.expressiveclock.data.calibration
import app.expressiveclock.data.legacyCalibration
import app.expressiveclock.data.withCalibration
import app.expressiveclock.overlay.IslandDisplayMonitor
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.TabletAndroid
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.selection.selectableGroup
import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import app.expressiveclock.data.AlarmVolumeRamp
import kotlin.math.pow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Timer
import android.util.Log
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import app.expressiveclock.ui.theme.Palette
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Badge
import app.expressiveclock.data.DefaultStartupPage
import app.expressiveclock.data.SILENT
import app.expressiveclock.data.formatPresetLabel
import app.expressiveclock.data.MAX_TIMER_PRESET_SECONDS
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Expand
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import app.expressiveclock.allowClockCalibrationRotation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.expressiveclock.data.ClockSettings
import app.expressiveclock.data.formatTimerIncrement
import app.expressiveclock.data.parseTimerIncrement
import app.expressiveclock.data.DarkMode
import app.expressiveclock.data.FACTORY_OVERLAY_HEIGHT_OFFSET
import app.expressiveclock.data.FACTORY_OVERLAY_OFFSET_X
import app.expressiveclock.data.FACTORY_OVERLAY_OFFSET_Y
import app.expressiveclock.data.FACTORY_OVERLAY_WIDTH_OFFSET
import app.expressiveclock.data.WeekStart
import app.expressiveclock.overlay.OverlayAccessibilityService
import app.expressiveclock.overlay.OverlayManager
import app.expressiveclock.ui.PredictiveBackCard
import app.expressiveclock.ui.PredictiveBackCardHandler
import app.expressiveclock.ui.elasticClickable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility

@Composable
fun SettingsScreen(
    settings: ClockSettings,
    onChange: ((ClockSettings) -> ClockSettings) -> Unit,
    onBack: () -> Unit,
    onReopenOnboarding: () -> Unit = {},
) {
    val context = LocalContext.current
    var picker by remember { mutableStateOf<SettingsPicker?>(null) }
    var showCalibrationDialog by remember { mutableStateOf(false) }
    var showAccessibilityPromptDialog by remember { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var isAccConnected by remember(context) { mutableStateOf(checkAccessibilityGranted(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isAccConnected = checkAccessibilityGranted(context)
    }
    val pageState = remember { SeekableTransitionState(page) }
    val pageTransition = rememberTransition(pageState, label = "settingsPage")
    val backCard = remember { PredictiveBackCard() }
    LaunchedEffect(page) { pageState.animateTo(page) }
    PredictiveBackCardHandler(backCard, enabled = page != null) { animated ->
        if (animated) pageState.snapTo(null)
        page = null
    }

    val appUpdateManager = remember(context) { AppUpdateManagerFactory.create(context) }
    var isCheckingUpdates by remember { mutableStateOf(false) }

    DisposableEffect(appUpdateManager) {
        val listener = InstallStateUpdatedListener { state ->
            if (state.installStatus() == InstallStatus.DOWNLOADED) {
                Toast.makeText(context, "Update ready to install.", Toast.LENGTH_LONG).show()
                appUpdateManager.completeUpdate()
            }
        }
        appUpdateManager.registerListener(listener)
        onDispose {
            appUpdateManager.unregisterListener(listener)
        }
    }

    fun checkForUpdates() {
        isCheckingUpdates = true
        appUpdateManager.appUpdateInfo.addOnSuccessListener { appUpdateInfo ->
            isCheckingUpdates = false
            if (appUpdateInfo.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && appUpdateInfo.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            ) {
                val activity = context as? Activity
                if (activity != null) {
                    runCatching {
                        appUpdateManager.startUpdateFlowForResult(
                            appUpdateInfo,
                            AppUpdateType.FLEXIBLE,
                            activity,
                            9001,
                        )
                    }.onFailure {
                        Toast.makeText(context, "Couldn't check for updates.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(context, "Couldn't check for updates.", Toast.LENGTH_SHORT).show()
                }
            } else if (appUpdateInfo.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) {
                Toast.makeText(context, "An update is already in progress.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "You're up to date", Toast.LENGTH_SHORT).show()
            }
        }.addOnFailureListener { ex ->
            isCheckingUpdates = false
            Log.e("SettingsScreen", "Failed to check for updates", ex)
            Toast.makeText(context, "Couldn't check for updates.", Toast.LENGTH_SHORT).show()
        }
    }

    val timerSoundLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val picked: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            val uriString = picked?.toString() ?: SILENT
            onChange { it.copy(timers = it.timers.copy(soundUri = uriString)) }
        }
    }

    val renderSettings: @Composable (SettingsPage?) -> Unit = { destination ->
            if (destination == null) SettingsCard(title = "Appearance") {
                SettingsNavigateRow(
                    icon = Icons.Outlined.SettingsBrightness,
                    title = "Theme",
                    subtitle = settings.theme.darkMode.label,
                    trailing = settings.theme.darkMode.label,
                    onClick = { picker = SettingsPicker.THEME },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.Contrast,
                    title = "Pure black",
                    subtitle = "Use true black surfaces in dark mode",
                    checked = settings.theme.amoledBlack,
                    onCheckedChange = { value ->
                        onChange { it.copy(theme = it.theme.copy(amoledBlack = value)) }
                    },
                )
                SettingsDivider()
                PalettePickerRow(
                    dark = when (settings.theme.darkMode) {
                        DarkMode.SYSTEM -> isSystemInDarkTheme()
                        DarkMode.LIGHT -> false
                        DarkMode.DARK -> true
                    },
                    dynamic = settings.theme.dynamicColor,
                    selected = settings.theme.palette,
                    onDynamic = {
                        onChange { it.copy(theme = it.theme.copy(dynamicColor = true)) }
                    },
                    onSelect = { value ->
                        onChange {
                            it.copy(theme = it.theme.copy(palette = value, dynamicColor = false))
                        }
                    },
                )
            }

            if (destination == null) {
                SettingsCategoryCard("Clock Preferences", SettingsPage.clockPreferences) {
                    if (page == null) page = it
                }
                SettingsCategoryCard("Application", SettingsPage.application) {
                    if (page == null) page = it
                }
                Text(
                    "Expressive Clock · Version ${app.expressiveclock.BuildConfig.VERSION_NAME}",
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }

            if (destination == SettingsPage.ALARMS) SettingsCard() {
                SettingsNavigateRow(
                    icon = Icons.Outlined.Schedule,
                    title = "Alarm time format",
                    subtitle = settings.alarms.hourFormat.label,
                    onClick = { picker = SettingsPicker.ALARM_CARD_FORMAT },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Outlined.Label,
                    title = stringResource(R.string.show_alarm_labels),
                    subtitle = stringResource(R.string.show_alarm_labels_description),
                    checked = settings.alarms.showLabels,
                    onCheckedChange = { visible ->
                        onChange { it.copy(alarms = it.alarms.copy(showLabels = visible)) }
                    },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.AutoMirrored.Outlined.VolumeUp,
                    title = "Gradual volume increase",
                    subtitle = settings.alarms.volumeRamp.summary,
                    onClick = { picker = SettingsPicker.ALARM_VOLUME },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.NotificationsNone,
                    title = "Silence after",
                    subtitle = minutesLabel(settings.alarms.silenceAfterMinutes),
                    onClick = { picker = SettingsPicker.SILENCE },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.Snooze,
                    title = "Snooze length",
                    subtitle = minutesLabel(settings.alarms.snoozeMinutes),
                    onClick = { picker = SettingsPicker.SNOOZE },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.CalendarMonth,
                    title = "Start week on",
                    subtitle = settings.alarms.weekStart.label,
                    onClick = { picker = SettingsPicker.WEEK_START },
                )


            }

            if (destination == SettingsPage.TIMERS) SettingsCard() {
                val timerSoundSubtitle = remember(settings.timers.soundUri) {
                    when (val u = settings.timers.soundUri) {
                        null -> "Default alarm sound"
                        SILENT -> "Silent"
                        else -> runCatching {
                            RingtoneManager.getRingtone(context, Uri.parse(u))?.getTitle(context)
                        }.getOrNull() ?: "Default alarm sound"
                    }
                }
                SettingsNavigateRow(
                    icon = Icons.Outlined.MusicNote,
                    title = "Timer sound",
                    subtitle = timerSoundSubtitle,
                    onClick = {
                        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Timer sound")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            val currentUri = settings.timers.soundUri
                            if (currentUri != SILENT) {
                                val uriToPass = currentUri?.let(Uri::parse)
                                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, uriToPass)
                            }
                        }
                        timerSoundLauncher.launch(intent)
                    },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.Timer,
                    title = "Timer presets",
                    subtitle = settings.timers.presets.joinToString(", ") { formatPresetLabel(it.seconds) },
                    onClick = { picker = SettingsPicker.PRESETS },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Rounded.Add,
                    title = stringResource(R.string.timer_increments),
                    subtitle = stringResource(
                        R.string.timer_increments_summary,
                        formatTimerIncrement(settings.timers.incrementSeconds),
                        formatTimerIncrement(settings.timers.backgroundIncrementSeconds),
                    ),
                    onClick = { picker = SettingsPicker.TIMER_INCREMENTS },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.HourglassEmpty,
                    title = "Timer vibration",
                    subtitle = "Vibrate when a timer finishes",
                    checked = settings.timers.vibrate,
                    onCheckedChange = { value ->
                        onChange { it.copy(timers = it.timers.copy(vibrate = value)) }
                    },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.Timer,
                    title = "Keep screen awake",
                    subtitle = "While viewing a running timer",
                    checked = settings.timers.keepScreenAwake,
                    onCheckedChange = { value ->
                        onChange { it.copy(timers = it.timers.copy(keepScreenAwake = value)) }
                    },
                )
            }

            if (destination == SettingsPage.STOPWATCH) SettingsCard() {
                SettingsSwitchRow(
                    icon = Icons.Outlined.Timer,
                    title = "Show hours",
                    subtitle = "Use hours and minutes after one hour",
                    checked = settings.stopwatchShowHours,
                    onCheckedChange = { value -> onChange { it.copy(stopwatchShowHours = value) } },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.Outlined.Timer,
                    title = "Keep screen awake",
                    subtitle = "While viewing a running stopwatch",
                    checked = settings.keepStopwatchAwake,
                    onCheckedChange = { value -> onChange { it.copy(keepStopwatchAwake = value) } },
                )
            }

            if (destination == SettingsPage.DYNAMIC_ISLAND) {
                SettingsCard() {
                    SettingsSwitchRow(
                        icon = DynamicIslandIcon,
                        title = stringResource(R.string.dynamic_island_overlay),
                        subtitle = stringResource(R.string.dynamic_island_overlay_description),
                        checked = settings.theme.dynamicIsland,
                        onCheckedChange = { enabled ->
                            onChange { it.copy(theme = it.theme.copy(dynamicIsland = enabled)) }
                            if (enabled && !isAccConnected) showAccessibilityPromptDialog = true
                        },
                        trailingSpacing = 8.dp,
                    )
                    AnimatedVisibility(
                        visible = settings.theme.dynamicIsland,
                        enter = expandVertically(animationSpec = spring(stiffness = 450f, dampingRatio = 0.8f)) + fadeIn(tween(180)),
                        exit = shrinkVertically(animationSpec = spring(stiffness = 450f, dampingRatio = 0.8f)) + fadeOut(tween(150)),
                    ) {
                        Column {
                            SettingsDivider()
                            SettingsNavigateRow(
                                icon = Icons.Outlined.Tune,
                                title = stringResource(R.string.position_calibration),
                                subtitle = stringResource(R.string.position_calibration_description),
                                onClick = { showCalibrationDialog = true },
                            )
                            if (!isAccConnected) {
                                SettingsDivider()
                                SettingsNavigateRow(
                                    icon = Icons.Outlined.SettingsBrightness,
                                    title = stringResource(R.string.enable_status_bar_overlay),
                                    subtitle = stringResource(R.string.enable_status_bar_overlay_description),
                                    onClick = { showAccessibilityPromptDialog = true },
                                )
                            }
                        }
                    }
                    SettingsDivider()
                    SettingsNavigateRow(
                        icon = Icons.AutoMirrored.Outlined.OpenInNew,
                        title = stringResource(R.string.expressive_island),
                        subtitle = stringResource(R.string.expressive_island_description),
                        artwork = R.drawable.expressive_island_icon,
                        trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                        onClick = { context.openExpressiveIsland() },
                    )
                }
            }

            if (destination == SettingsPage.GENERAL) SettingsCard() {
                var showAppName by remember { mutableStateOf(false) }
                var shortName by remember { mutableStateOf(app.expressiveclock.LauncherName.isShort(context)) }
                SettingsNavigateRow(
                    icon = Icons.Outlined.Badge,
                    title = "App name",
                    subtitle = if (shortName) "Clock" else "Expressive Clock",
                    onClick = {
                        shortName = app.expressiveclock.LauncherName.isShort(context)
                        showAppName = true
                    },
                )
                if (showAppName) AppIconNameDialog(
                    activeShortName = shortName,
                    onDismiss = { showAppName = false },
                    onApply = { selectedShortName ->
                        showAppName = false
                        if (selectedShortName != shortName) {
                            app.expressiveclock.LauncherName.select(context, selectedShortName)
                            shortName = selectedShortName
                        }
                    },
                )
                SettingsDivider()

                SettingsNavigateRow(
                    icon = Icons.Outlined.Home,
                    title = "Default startup page",
                    subtitle = settings.defaultStartupPage.label,
                    onClick = { picker = SettingsPicker.STARTUP_PAGE },
                )
                SettingsDivider()
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Outlined.VolumeUp,
                    title = stringResource(R.string.hourly_beep_title),
                    subtitle = stringResource(R.string.hourly_beep_description),
                    checked = settings.hourlyChimeEnabled,
                    onCheckedChange = { value ->
                        onChange { it.copy(hourlyChimeEnabled = value) }
                    },
                )
                AnimatedVisibility(
                    visible = settings.hourlyChimeEnabled,
                    enter = expandVertically(animationSpec = spring(stiffness = 450f, dampingRatio = 0.8f)) + fadeIn(tween(180)),
                    exit = shrinkVertically(animationSpec = spring(stiffness = 450f, dampingRatio = 0.8f)) + fadeOut(tween(150)),
                ) {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    Column {
                        SettingsDivider()
                        SettingsNavigateRow(
                            icon = Icons.Outlined.Schedule,
                            title = stringResource(R.string.hourly_beep_test_title),
                            subtitle = stringResource(R.string.hourly_beep_test_description),
                            onClick = {
                                scope.launch {
                                    app.expressiveclock.alarm.HourlyChimeScheduler.playBeep(context, ignoreDnd = true)
                                }
                            },
                        )
                    }
                }
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.AdminPanelSettings,
                    title = "Show setup again",
                    subtitle = "Reopen the first-launch permissions setup",
                    onClick = onReopenOnboarding,
                )
            }

            if (destination == SettingsPage.WORLD_CLOCK) SettingsCard() {
                SettingsNavigateRow(
                    icon = Icons.Outlined.Public,
                    title = "Default World Clock style",
                    subtitle = settings.world.defaultStyle.label,
                    onClick = { picker = SettingsPicker.WORLD_STYLE },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.Schedule,
                    title = "Time format",
                    subtitle = settings.world.hourFormat.label,
                    onClick = { picker = SettingsPicker.WORLD_FORMAT },
                )
            }

            if (destination == SettingsPage.GENERAL) SettingsCard(title = "Backup and restore") {
                BackupSettings()
            }

            if (destination == SettingsPage.ABOUT_SUPPORT) SettingsCard(title = "About") {
                SettingsNavigateRow(
                    icon = Icons.Outlined.SystemUpdate,
                    title = "Check for updates",
                    subtitleContent = {
                        AnimatedContent(
                            targetState = if (isCheckingUpdates) "Checking for updates" else "Keep Expressive Clock up to date",
                            transitionSpec = {
                                (slideInVertically(
                                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                    initialOffsetY = { height -> height / 2 },
                                ) + fadeIn(tween(durationMillis = 200))) togetherWith
                                    (slideOutVertically(
                                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                                        targetOffsetY = { height -> -height / 2 },
                                    ) + fadeOut(tween(durationMillis = 180)))
                            },
                            label = "updateSubtitleTransition",
                        ) { targetText ->
                            Text(
                                text = targetText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    },
                    onClick = {
                        if (!isCheckingUpdates) {
                            checkForUpdates()
                        }
                    },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.PrivacyTip,
                    title = "Privacy",
                    subtitle = "No accounts, no telemetry, no network",
                    onClick = { picker = SettingsPicker.PRIVACY },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.Info,
                    title = "App version",
                    subtitle = "Clock ${app.expressiveclock.BuildConfig.VERSION_NAME}",
                    onClick = {},
                )
            }

            if (destination == SettingsPage.ABOUT_SUPPORT) SettingsCard(
                title = stringResource(R.string.contact_and_support),
            ) {
                SettingsNavigateRow(
                    icon = Icons.Outlined.Email,
                    title = stringResource(R.string.contact_support),
                    subtitle = stringResource(R.string.contact_support_description),
                    onClick = { context.composeSupportEmail() },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.BugReport,
                    title = stringResource(R.string.report_bug),
                    subtitle = stringResource(R.string.report_bug_description),
                    onClick = { context.openSettingsLink(CLOCK_ISSUES_URL) },
                )
                SettingsDivider()
                SettingsNavigateRow(
                    icon = Icons.Outlined.Feedback,
                    title = stringResource(R.string.request_feature),
                    subtitle = stringResource(R.string.request_feature_description),
                    onClick = { context.openSettingsLink(CLOCK_ISSUES_URL) },
                )
            }

            Spacer(Modifier.height(4.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).clipToBounds()) {
        SettingsPageLayout(
            title = "Settings",
            onBack = { if (page == null && !backCard.active) onBack() },
            modifier = backCard.background(Modifier.fillMaxSize()).then(
                if (page != null) Modifier.clearAndSetSemantics { hideFromAccessibility() } else Modifier,
            ),
        ) { renderSettings(null) }
        pageTransition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { settingsPageTransition() },
        ) { destination ->
            if (destination != null) {
                SettingsPageLayout(
                    title = destination.title,
                    onBack = { if (!backCard.active) page = null },
                    modifier = backCard.foreground(Modifier.fillMaxSize()),
                ) { renderSettings(destination) }
            }
        }
    }

    picker?.let { current ->
        when (current) {
            SettingsPicker.THEME -> ThemePickerDialog(
                value = settings.theme.darkMode,
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(theme = it.theme.copy(darkMode = value)) }
                    picker = null
                },
            )
            SettingsPicker.ALARM_CARD_FORMAT -> ChoicePickerDialog(
                title = "Alarm time format",
                value = settings.alarms.hourFormat,
                options = app.expressiveclock.data.HourFormat.entries,
                label = { it.label },
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(alarms = it.alarms.copy(hourFormat = value)) }
                    picker = null
                },
            )
            SettingsPicker.ALARM_VOLUME -> AlarmVolumeDialog(
                value = settings.alarms.volumeRamp,
                onDismiss = { picker = null },
                onDone = { value ->
                    onChange { it.copy(alarms = it.alarms.copy(volumeRamp = value)) }
                    picker = null
                },
            )
            SettingsPicker.SILENCE -> ChoicePickerDialog(
                title = "Silence after",
                value = settings.alarms.silenceAfterMinutes,
                options = listOf(1, 5, 10, 15, 20, 25, 30, 0),
                label = ::minutesLabel,
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(alarms = it.alarms.copy(silenceAfterMinutes = value)) }
                    picker = null
                },
            )
            SettingsPicker.SNOOZE -> ChoicePickerDialog(
                title = "Snooze length",
                value = settings.alarms.snoozeMinutes,
                options = listOf(1, 5, 10, 15, 20, 30),
                label = ::minutesLabel,
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(alarms = it.alarms.copy(snoozeMinutes = value)) }
                    picker = null
                },
            )
            SettingsPicker.WEEK_START -> ChoicePickerDialog(
                title = "Start week on",
                value = settings.alarms.weekStart,
                options = WeekStart.entries,
                label = { it.label },
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(alarms = it.alarms.copy(weekStart = value)) }
                    picker = null
                },
            )
            SettingsPicker.TIMER_INCREMENTS -> TimerIncrementsDialog(
                inAppSeconds = settings.timers.incrementSeconds,
                backgroundSeconds = settings.timers.backgroundIncrementSeconds,
                onDismiss = { picker = null },
                onConfirm = { inApp, background ->
                    onChange {
                        it.copy(timers = it.timers.copy(
                            incrementSeconds = inApp,
                            backgroundIncrementSeconds = background,
                        ))
                    }
                    picker = null
                },
            )
            SettingsPicker.PRESETS -> TimerPresetsDialog(
                presets = settings.timers.presets,
                onDismiss = { picker = null },
                onChange = { presets -> onChange { it.copy(timers = it.timers.copy(presets = presets)) } },
            )
            SettingsPicker.WORLD_FORMAT -> ChoicePickerDialog(
                title = "Time format",
                value = settings.world.hourFormat,
                options = app.expressiveclock.data.HourFormat.entries,
                label = { it.label },
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(world = it.world.copy(hourFormat = value)) }
                    picker = null
                },
            )
            SettingsPicker.WORLD_STYLE -> ChoicePickerDialog(
                title = "Default World Clock style",
                value = settings.world.defaultStyle,
                options = app.expressiveclock.data.WorldClockStyle.entries,
                label = { it.label },
                onDismiss = { picker = null },
                onSelect = { value ->
                    onChange { it.copy(world = it.world.copy(defaultStyle = value)) }
                    picker = null
                },
            )
            SettingsPicker.STARTUP_PAGE -> DefaultStartupPageDialog(
                current = settings.defaultStartupPage,
                onDismiss = { picker = null },
                onSelect = { selected ->
                    onChange { it.copy(defaultStartupPage = selected) }
                    picker = null
                },
            )
            SettingsPicker.PRIVACY -> PrivacyDialog(
                onDismiss = { picker = null },
                onOpenPolicy = {
                    context.openSettingsLink(
                        "https://samuelbeckman.github.io/expressive-clock/privacy-policy.html",
                        R.string.privacy_policy_unavailable,
                    )
                },
            )
        }
    }

    if (showCalibrationDialog) {
        OverlayCalibrationDialog(
            settings = settings,
            onDismiss = { showCalibrationDialog = false },
            onChange = onChange,
        )
    }

    if (showAccessibilityPromptDialog) {
        AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
            onDismissRequest = { showAccessibilityPromptDialog = false },
            title = { Text("Accessibility service required") },
            text = {
                Text(
                    "Expressive Clock uses Android's AccessibilityService API only to display " +
                        "active timer countdowns and stopwatch controls over other apps and system bars. " +
                        "The service does not read screen content, collect personal or sensitive user data, " +
                        "or share data. If you choose Continue, Android will open Accessibility settings " +
                        "where you can enable the service. This access is optional and is used for the " +
                        "Dynamic Island overlay feature.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAccessibilityPromptDialog = false
                        runCatching {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                            Toast.makeText(context, "Tap Expressive Clock and turn on Accessibility.", Toast.LENGTH_LONG).show()
                        }
                    },
                ) {
                    Text("Continue")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAccessibilityPromptDialog = false
                        onChange { it.copy(theme = it.theme.copy(dynamicIsland = false)) }
                    },
                ) {
                    Text("Not now")
                }
            },
        )
    }
}

private enum class SettingsPage(val title: String, val subtitle: String, private val defaultIcon: ImageVector? = null) {
    ALARMS("Alarms", "Time format, labels, volume & snooze", Icons.Outlined.Alarm),
    WORLD_CLOCK("World Clock", "Clock style & display preferences", Icons.Outlined.Public),
    TIMERS("Timers", "Sounds, presets, increments & vibration", Icons.Outlined.HourglassEmpty),
    STOPWATCH("Stopwatch", "Display preferences", Icons.Outlined.Timer),
    GENERAL("General", "App name, startup page & permissions", Icons.Outlined.Tune),
    DYNAMIC_ISLAND("Dynamic Island", "Overlay preferences & Expressive Island"),
    ABOUT_SUPPORT("About & Support", "Updates, privacy, feedback & version", Icons.Outlined.Info);

    val icon: ImageVector get() = defaultIcon ?: DynamicIslandIcon

    companion object {
        val clockPreferences = listOf(ALARMS, WORLD_CLOCK, TIMERS, STOPWATCH)
        val application = listOf(GENERAL, DYNAMIC_ISLAND, ABOUT_SUPPORT)
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    pages: List<SettingsPage>,
    onSelect: (SettingsPage) -> Unit,
) {
    SettingsCard(title) {
        pages.forEachIndexed { index, page ->
            if (index > 0) SettingsDivider()
            SettingsNavigateRow(
                icon = page.icon,
                title = page.title,
                subtitle = page.subtitle,
                onClick = { onSelect(page) },
            )
        }
    }
}

private fun AnimatedContentTransitionScope<SettingsPage?>.settingsPageTransition(): ContentTransform {
    val direction = if (targetState == null) AnimatedContentTransitionScope.SlideDirection.End
        else AnimatedContentTransitionScope.SlideDirection.Start
    return slideIntoContainer(direction, tween(280, easing = FastOutSlowInEasing)) togetherWith
        slideOutOfContainer(direction, tween(280, easing = FastOutSlowInEasing))
}

@Composable
private fun SettingsPageLayout(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val scroll = rememberScrollState()
    val background = MaterialTheme.colorScheme.background
    Column(
        modifier.background(background)
            .systemBarFalloffs(
                background,
                enabled = { scroll.maxValue in 1 until Int.MAX_VALUE },
                topPopulated = { scroll.canScrollBackward },
                bottomPopulated = { scroll.canScrollForward },
            )
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .verticalScroll(scroll),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        Row(
            modifier = Modifier.align(Alignment.CenterHorizontally)
                .widthIn(max = 712.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .elasticClickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.width(18.dp))
            Text(
                title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineLargeEmphasized,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Column(
            Modifier.widthIn(max = 712.dp).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) { content() }
    }
}

@Composable
private fun CalibrationControlRow(
    label: String,
    valueDp: Float,
    minValue: Float,
    maxValue: Float,
    leftIcon: ImageVector,
    rightIcon: ImageVector,
    centreDefault: Boolean = false,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(if (centreDefault && kotlin.math.abs(valueDp) < .05f) "Default" else "${java.text.DecimalFormat("0.#").format(valueDp)} dp", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = {
                    val newValue = (valueDp - 1).toFloat().coerceIn(minValue, maxValue)
                    onValueChange(newValue)
                },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Icon(
                    imageVector = leftIcon,
                    contentDescription = "Decrease $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }

            Slider(
                value = if (centreDefault) app.expressiveclock.overlay.verticalSliderPosition(valueDp, minValue, maxValue) else valueDp,
                onValueChange = { onValueChange(if (centreDefault)
                    app.expressiveclock.overlay.verticalSliderOffset(it, minValue, maxValue) else it) },
                valueRange = if (centreDefault) -1f..1f else minValue..maxValue,
                modifier = Modifier.weight(1f),
            )

            IconButton(
                onClick = {
                    val newValue = (valueDp + 1).toFloat().coerceIn(minValue, maxValue)
                    onValueChange(newValue)
                },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Icon(
                    imageVector = rightIcon,
                    contentDescription = "Increase $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun OverlayCalibrationDialog(
    settings: ClockSettings,
    onDismiss: () -> Unit,
    onChange: ((ClockSettings) -> ClockSettings) -> Unit,
) {
    val context = LocalContext.current
    // Only the calibration flow may rotate on a portrait-locked slab. Both its
    // overview and editor share this lifetime; leaving restores the current display policy.
    DisposableEffect(context) {
        var host: android.content.Context? = context
        while (host is android.content.ContextWrapper && host !is Activity) host = host.baseContext
        val activity = host as? Activity
        val restoreOrientation = activity?.allowClockCalibrationRotation()
        onDispose { restoreOrientation?.invoke() }
    }
    val display by IslandDisplayMonitor.state.collectAsState()
    var selected by remember { mutableStateOf<IslandProfile?>(null) }
    var editingCalibration by remember(selected) { mutableStateOf(selected?.let { settings.theme.calibration(it) }) }
    val baseline = remember(selected) { selected?.let { settings.theme.calibration(it) } }
    var showUnsaved by remember { mutableStateOf(false) }
    var pendingProfile by remember { mutableStateOf<IslandProfile?>(null) }
    val scope = rememberCoroutineScope()
    val pageProgress = remember { Animatable(0f) }
    val editorProgress = remember { Animatable(0f) }
    var navigatingBack by remember { mutableStateOf(false) }
    val backCard = remember { PredictiveBackCard() }
    suspend fun finishBack(force: Boolean = false, animated: Boolean = false) {
        if (!force && selected != null && editingCalibration != baseline) {
            editorProgress.animateTo(1f, spring(stiffness = 380f, dampingRatio = .86f))
            showUnsaved = true
            return
        }
        navigatingBack = true
        if (selected != null) {
            if (!animated) editorProgress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            selected = null
        } else {
            if (!animated) pageProgress.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
            onDismiss()
        }
        navigatingBack = false
    }
    fun goBack() {
        if (!navigatingBack && !backCard.active) scope.launch { finishBack() }
    }
    fun openProfile(profile: IslandProfile) {
        if (selected == null && !navigatingBack && !backCard.active) {
            if (profile == display.calibrationProfile) selected = profile else pendingProfile = profile
        }
    }
    LaunchedEffect(pendingProfile, display.calibrationProfile) {
        pendingProfile?.takeIf { it == display.calibrationProfile }?.let {
            pendingProfile = null
            selected = it
        }
    }
    val profiles = if (display.foldable) IslandProfile.entries else IslandProfile.entries.take(2)
    fun label(profile: IslandProfile): String = if (display.foldable) profile.label else
        if (profile == IslandProfile.FOLDED_PORTRAIT) "Portrait" else "Landscape"
    LaunchedEffect(selected) {
        if (selected == null) {
            editorProgress.snapTo(0f)
        } else {
            editorProgress.snapTo(0f)
            editorProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { goBack() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false,
            dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        LaunchedEffect(Unit) { pageProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing)) }
        PredictiveBackCardHandler(
            card = backCard,
            enabled = !navigatingBack && !showUnsaved && pendingProfile == null,
            canAnimateExit = { selected == null || editingCalibration == baseline },
        ) { animated -> finishBack(animated = animated) }
        pendingProfile?.let { requested ->
            CalibrationProfileGuidance(
                profile = requested, currentProfile = display.calibrationProfile, foldable = display.foldable,
                onBack = { pendingProfile = null },
                onContinue = { pendingProfile = null; selected = requested },
            )
        }
        if (showUnsaved) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showUnsaved = false },
                title = { Text("Unsaved changes") },
                text = { Text("Save your calibration changes before leaving?") },
                confirmButton = {
                    TextButton(onClick = {
                        val profile = selected
                        val draft = editingCalibration
                        if (profile != null && draft != null)
                            onChange { current -> current.copy(theme = current.theme.withCalibration(profile, draft)) }
                        showUnsaved = false
                        scope.launch { finishBack(force = true) }
                    }) { Text("Save") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { showUnsaved = false }) { Text("Keep editing") }
                        TextButton(onClick = {
                            showUnsaved = false
                            scope.launch { finishBack(force = true) }
                        }) { Text("Discard") }
                    }
                },
            )
        }
        val dialogView = LocalView.current
        val lightBars = MaterialTheme.colorScheme.background.luminance() > .5f
        DisposableEffect(dialogView, lightBars) {
            val window = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
            val controller = window?.let { androidx.core.view.WindowInsetsControllerCompat(it, dialogView) }
            val oldStatus = controller?.isAppearanceLightStatusBars
            val oldNavigation = controller?.isAppearanceLightNavigationBars
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
            onDispose {
                if (oldStatus != null) controller?.isAppearanceLightStatusBars = oldStatus
                if (oldNavigation != null) controller?.isAppearanceLightNavigationBars = oldNavigation
            }
        }
        val renderPage: @Composable (IslandProfile?) -> Unit = { profile ->
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(24.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    IconButton(onClick = { goBack() },
                        modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Text(profile?.let { "${label(it)} Calibration" } ?: "Position Calibration",
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f))
                }
                val calibrationScroll = rememberScrollState()
                val edgeDistance = with(LocalDensity.current) { 32.dp.toPx() }
                val topEdge by animateFloatAsState(
                    (calibrationScroll.value / edgeDistance).coerceIn(0f, 1f), label = "calibrationTopFalloff")
                val bottomEdge by animateFloatAsState(
                    if (calibrationScroll.maxValue == Int.MAX_VALUE) 0f
                    else ((calibrationScroll.maxValue - calibrationScroll.value) / edgeDistance).coerceIn(0f, 1f),
                    label = "calibrationBottomFalloff")
                Column(Modifier.weight(1f)
                    .progressiveFalloffs(startStrength = { topEdge }, endStrength = { bottomEdge })
                    .verticalScroll(calibrationScroll).padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (profile == null) {
                        Text("Adjust the position and size of the Dynamic Island to match your device and preferences.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("DISPLAY CONFIGURATIONS", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        profiles.forEach { entry ->
                            val active = entry == display.calibrationProfile
                            val value = settings.theme.calibration(entry)
                            androidx.compose.material3.Surface(onClick = { openProfile(entry) },
                                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = if (active) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        Icon(if (entry.ordinal < 2) Icons.Outlined.Smartphone else Icons.Outlined.TabletAndroid,
                                            contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.graphicsLayer { rotationZ = if (entry.ordinal % 2 == 1) 90f else 0f })
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(label(entry), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        if (active) Text("Current", color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.labelMedium)
                                        Text(if (entry.ordinal < 2) "Standard ${if (entry.ordinal == 0) "vertical" else "horizontal"} orientation"
                                            else "Inner display ${if (entry.ordinal == 2) "vertical" else "horizontal"} orientation",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    androidx.compose.material3.Switch(checked = value.enabled, onCheckedChange = { enabled ->
                                        onChange { current -> current.copy(theme = current.theme.withCalibration(entry,
                                            current.theme.calibration(entry).copy(enabled = enabled))) }
                                    })
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Edit ${label(entry)}")
                                }
                            }
                        }
                    } else {
                        val value = editingCalibration ?: settings.theme.calibration(profile)
                        fun update(next: IslandCalibration) { editingCalibration = next }
                        Text("Adjust position and dimensions for this display mode. Preview changes here, then tap Save to apply.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Active: ${label(display.calibrationProfile)}", style = MaterialTheme.typography.labelLarge)
                        if (profile != display.calibrationProfile) Text("Switch to this display configuration to see its live preview.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Horizontal alignment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(4.dp)) {
                            val segmentWidth = maxWidth / 3
                            val indicatorX by androidx.compose.animation.core.animateDpAsState(
                                targetValue = segmentWidth * value.alignment.ordinal,
                                animationSpec = spring(stiffness = 380f, dampingRatio = .86f),
                                label = "alignmentIndicator")
                            Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(indicatorX.roundToPx(), 0) }
                                .width(segmentWidth).height(48.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)))
                            Row(Modifier.fillMaxWidth().selectableGroup()) {
                                app.expressiveclock.data.IslandAlignment.entries.forEach { alignment ->
                                    val checked = value.alignment == alignment
                                    val labelColor by androidx.compose.animation.animateColorAsState(
                                        if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        label = "alignmentLabel")
                                    Box(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp))
                                        .selectable(selected = checked, role = androidx.compose.ui.semantics.Role.RadioButton,
                                            onClick = { update(value.copy(alignment = alignment)) }),
                                        contentAlignment = Alignment.Center) {
                                        Text(alignment.name.lowercase().replaceFirstChar { it.uppercase() },
                                            color = labelColor, fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                        CalibrationControlRow("Horizontal offset", value.x - FACTORY_OVERLAY_OFFSET_X, -200f, 200f,
                            Icons.AutoMirrored.Rounded.ArrowBack, Icons.AutoMirrored.Rounded.ArrowForward) {
                            update(value.copy(x = FACTORY_OVERLAY_OFFSET_X + it)) }
                        val verticalRange = app.expressiveclock.overlay.calibrationVerticalRange(value.height)
                        CalibrationControlRow("Vertical offset", (value.y - FACTORY_OVERLAY_OFFSET_Y).coerceIn(verticalRange), verticalRange.start, verticalRange.endInclusive,
                            Icons.Rounded.ArrowUpward, Icons.Rounded.ArrowDownward, centreDefault = true) {
                            update(value.copy(y = FACTORY_OVERLAY_OFFSET_Y + it)) }
                        CalibrationControlRow("Capsule width", value.width - FACTORY_OVERLAY_WIDTH_OFFSET, -60f, 300f,
                            Icons.Rounded.Compress, Icons.Rounded.Expand) {
                            update(value.copy(width = FACTORY_OVERLAY_WIDTH_OFFSET + it)) }
                        CalibrationControlRow("Capsule height", value.height - FACTORY_OVERLAY_HEIGHT_OFFSET, -20f, 20f,
                            Icons.Rounded.Compress, Icons.Rounded.Expand) {
                            update(value.copy(height = FACTORY_OVERLAY_HEIGHT_OFFSET + it)) }
                        androidx.compose.material3.Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Expanded card position", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Choose whether expanded cards avoid or overlap the camera cutout. Saved separately for each profile.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                app.expressiveclock.data.IslandExpandedPosition.entries.forEach { position ->
                                    val selectedPosition = value.expandedPosition == position
                                    val selectionColour = animateColorAsState(
                                        targetValue = MaterialTheme.colorScheme.primaryContainer.copy(
                                            alpha = if (selectedPosition) 1f else 0f),
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                        label = "expandedPositionSelection")
                                    Row(Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .graphicsLayer()
                                        .drawBehind { drawRect(selectionColour.value) }
                                        .selectable(selected = selectedPosition,
                                            role = androidx.compose.ui.semantics.Role.RadioButton,
                                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                            indication = null,
                                            onClick = { update(value.copy(expandedPosition = position)) })
                                        .padding(horizontal = 12.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        androidx.compose.material3.RadioButton(selected = selectedPosition,
                                            onClick = null)
                                        Text(if (position == app.expressiveclock.data.IslandExpandedPosition.BELOW_STATUS_BAR)
                                            "Below status bar" else "Overlap camera cutout")
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            androidx.compose.material3.FilledTonalButton(
                                onClick = { update(IslandCalibration()) },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = CircleShape,
                                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.primary),
                            ) { Text("Reset", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                            androidx.compose.material3.Button(
                                onClick = {
                                    onChange { current -> current.copy(theme = current.theme.withCalibration(profile, value)) }
                                    scope.launch { finishBack(force = true) }
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                shape = CircleShape,
                            ) { Text("Save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
        }
        Box(Modifier.fillMaxSize().clipToBounds()) {
        val overviewLayer = Modifier.fillMaxSize()
        Box((if (selected == null) backCard.foreground(overviewLayer) else overviewLayer).graphicsLayer {
            val p = if (backCard.active) 1f else pageProgress.value.coerceIn(0f, 1f)
            translationX = size.width * (1f - p)
            scaleX = .97f + .03f * p; scaleY = scaleX
            shape = RoundedCornerShape((24f * (1f - p)).dp)
            clip = p < .999f
            shadowElevation = (12f * (1f - p)).dp.toPx()
        }) {
            Box(if (selected != null) backCard.background(Modifier.fillMaxSize())
                .clearAndSetSemantics { hideFromAccessibility() } else Modifier.fillMaxSize()) { renderPage(null) }
            selected?.let { profile ->
                Box(backCard.foreground(Modifier.fillMaxSize()).graphicsLayer {
                    val p = if (backCard.active) 1f else editorProgress.value.coerceIn(0f, 1f)
                    translationX = size.width * (1f - p)
                    scaleX = .97f + .03f * p; scaleY = scaleX
                    shape = RoundedCornerShape((24f * (1f - p)).dp)
                    clip = p < .999f
                    shadowElevation = (12f * (1f - p)).dp.toPx()
                }) { renderPage(profile) }
            }
        }
        if (selected != null) {
            // Render above the editor in its own window. Calibration must not
            // depend on an accessibility-service token surviving app updates.
            val calibration = if (selected == display.calibrationProfile) editingCalibration
                ?: settings.theme.calibration(display.calibrationProfile)
                else settings.theme.calibration(display.calibrationProfile)
            app.expressiveclock.overlay.DynamicIslandOverlayContent(
                timer = null, stopwatch = null, topInsetDp = 8.dp,
                cutoutWidthDp = 48.dp, isCalibrationPreview = true,
                offsetXDp = calibration.x.dp, offsetYDp = calibration.y.dp,
                widthOffsetDp = calibration.width.dp, heightOffsetDp = calibration.height.dp,
                alignment = calibration.alignment, expandedPosition = calibration.expandedPosition,
                onExpandChanged = {}, onPauseResumeTimer = {}, onAddTenTimer = {},
                onCancelTimer = {}, onToggleStopwatch = {}, onLapStopwatch = {},
            )
        }
        }
    }
}

private enum class SettingsPicker { ALARM_CARD_FORMAT, ALARM_VOLUME, THEME, SILENCE, SNOOZE, WEEK_START, PRIVACY, PRESETS, TIMER_INCREMENTS, STARTUP_PAGE, WORLD_STYLE, WORLD_FORMAT }

@Composable
private fun DefaultStartupPageDialog(
    current: DefaultStartupPage,
    onDismiss: () -> Unit,
    onSelect: (DefaultStartupPage) -> Unit,
) {
    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
        onDismissRequest = onDismiss,
        title = { Text("Default startup page") },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                DefaultStartupPage.entries.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(option) }
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (option == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        RadioButton(
                            selected = option == current,
                            onClick = { onSelect(option) },
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun SettingsCard(
    title: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(
                if (isSystemInDarkTheme()) {
                    MaterialTheme.colorScheme.surfaceContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            )
            .padding(top = if (title == null) 8.dp else 18.dp, bottom = 8.dp),
    ) {
        if (title != null) {
            Text(
                title.uppercase(),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp).semantics { heading() },
            )
            Spacer(Modifier.height(4.dp))
        }
        content()
    }
}

@Composable
internal fun SettingsNavigateRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    trailing: String? = null,
    artwork: Int? = null,
    trailingIcon: ImageVector = Icons.Rounded.ChevronRight,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .elasticClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (artwork == null) {
            SettingIcon(icon)
        } else {
            Image(painterResource(artwork), contentDescription = null,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitleContent != null) {
                subtitleContent()
            } else if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (artwork != null) Spacer(Modifier.width(10.dp))
        if (trailing != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    trailing,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        } else {
            Icon(
                trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (artwork != null) Modifier.size(20.dp) else Modifier,
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    trailingSpacing: Dp = 0.dp,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .elasticClickable(onClick = { onCheckedChange(!checked) })
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingIcon(icon)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(trailingSpacing))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private val DynamicIslandIcon = ImageVector.Builder("Dynamic Island", 24.dp, 24.dp, 24f, 24f)
    .path(fill = SolidColor(Color.Black)) {
        moveTo(6f, 7f)
        horizontalLineTo(18f)
        arcTo(5f, 5f, 0f, false, true, 18f, 17f)
        horizontalLineTo(6f)
        arcTo(5f, 5f, 0f, false, true, 6f, 7f)
        close()
    }
    .build()

@Composable
private fun SettingIcon(icon: ImageVector) {
    val dark = isSystemInDarkTheme()
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(
                if (dark) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.primaryContainer,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (dark) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(23.dp),
        )
    }
}

@Composable
internal fun SettingsDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 76.dp, end = 20.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    )
}

@Composable
private fun PalettePickerRow(
    dark: Boolean,
    dynamic: Boolean,
    selected: Palette,
    onDynamic: () -> Unit,
    onSelect: (Palette) -> Unit,
) {
    val context = LocalContext.current
    val wallpaper = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) androidx.compose.material3.dynamicDarkColorScheme(context)
        else androidx.compose.material3.dynamicLightColorScheme(context)
    } else null

    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SettingIcon(Icons.Outlined.Palette)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Colour theme",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    "Personalise the look of the app",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 76.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (wallpaper != null) {
                PaletteSwatch(
                    name = "Wallpaper",
                    color = wallpaper.primary,
                    selected = dynamic,
                    onClick = onDynamic,
                )
            }
            Palette.entries.forEach { palette ->
                PaletteSwatch(
                    name = palette.displayName,
                    color = paletteSwatchColor(palette, dark),
                    selected = !dynamic && palette == selected,
                    onClick = { onSelect(palette) },
                )
            }
        }
    }
}

@Composable
private fun PaletteSwatch(
    name: String,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(68.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                    width = if (selected) 3.dp else 0.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    shape = CircleShape,
                )
                .elasticClickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Selected $name theme",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

private fun paletteSwatchColor(palette: Palette, dark: Boolean): Color {
    // These are deliberately distinct preview colours. The underlying Palette still controls
    // the complete Material color scheme; the swatch is simply a recognisable visual sample.
    val light = when (palette) {
        Palette.CONCEPT -> Color(0xFF006874)
        Palette.VIOLET -> Color(0xFF7D5260)
        Palette.CORAL -> Color(0xFFBA1A1A)
        Palette.EMBER -> Color(0xFF9B4620)
        Palette.CITRON -> Color(0xFF6B6F00)
        Palette.FOREST -> Color(0xFF356859)
        Palette.LAGOON -> Color(0xFF006A6A)
        Palette.AZURE -> Color(0xFF0061A4)
        Palette.FUCHSIA -> Color(0xFFA80078)
    }
    return if (!dark) light else when (palette) {
        Palette.CONCEPT -> Color(0xFF4FD8EB)
        Palette.VIOLET -> Color(0xFFEFB8C8)
        Palette.CORAL -> Color(0xFFFFB4AB)
        Palette.EMBER -> Color(0xFFFFB594)
        Palette.CITRON -> Color(0xFFE0E68A)
        Palette.FOREST -> Color(0xFF9AD0BC)
        Palette.LAGOON -> Color(0xFF80E0E0)
        Palette.AZURE -> Color(0xFFA8C7FA)
        Palette.FUCHSIA -> Color(0xFFFFA9E8)
    }
}

@Composable
private fun <T> ChoicePickerDialog(
    title: String,
    value: T,
    options: List<T>,
    label: (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = { onSelect(option) })
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == value, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(label(option), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

@Composable
private fun AlarmVolumeDialog(
    value: AlarmVolumeRamp,
    onDismiss: () -> Unit,
    onDone: (AlarmVolumeRamp) -> Unit,
) {
    var selected by rememberSaveable(value) { mutableStateOf(value) }
    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
        onDismissRequest = onDismiss,
        title = { Text("Gradual volume increase") },
        confirmButton = { TextButton(onClick = { onDone(selected) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Wake up gently as your alarm gradually increases in volume.")
                Row(
                    Modifier.fillMaxWidth().height(52.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    repeat(9) { index ->
                        val curve = 1f + selected.seconds / 120f
                        val fraction = if (selected == AlarmVolumeRamp.OFF) 1f else
                            (index / 8.0).pow(curve.toDouble()).toFloat()
                        val height by androidx.compose.animation.core.animateDpAsState(
                            (6 + 30 * fraction).dp, label = "Volume bar",
                        )
                        Box(Modifier.width(10.dp).height(height)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)))
                    }
                }
                AlarmVolumeRamp.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .selectable(selected == option, role = androidx.compose.ui.semantics.Role.RadioButton) { selected = option }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == option, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
    )
}

@Composable
private fun ThemePickerDialog(
    value: DarkMode,
    onDismiss: () -> Unit,
    onSelect: (DarkMode) -> Unit,
) {
    ChoicePickerDialog(
        title = "Theme",
        value = value,
        options = DarkMode.entries,
        label = { it.label },
        onDismiss = onDismiss,
        onSelect = onSelect,
    )
}

@Composable
private fun PrivacyDialog(onDismiss: () -> Unit, onOpenPolicy: () -> Unit) {
    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
        onDismissRequest = onDismiss,
        title = { Text("Privacy") },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = onOpenPolicy) { Text("Privacy policy") } },
        text = {
            Text(
                "No accounts, analytics, crash reporting or advertising ID. The app has no " +
                    "INTERNET permission, so it cannot make network connections. Your alarms, " +
                    "timers, world clocks and preferences remain on your device.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
    )
}

private fun minutesLabel(minutes: Int): String = when (minutes) {
    0 -> "Never"
    1 -> "1 minute"
    else -> "$minutes minutes"
}

@Composable
private fun TimerIncrementsDialog(
    inAppSeconds: Int,
    backgroundSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    var inAppMinutes by rememberSaveable { mutableStateOf((inAppSeconds / 60).toString()) }
    var inAppRemainder by rememberSaveable { mutableStateOf((inAppSeconds % 60).toString()) }
    var backgroundMinutes by rememberSaveable { mutableStateOf((backgroundSeconds / 60).toString()) }
    var backgroundRemainder by rememberSaveable { mutableStateOf((backgroundSeconds % 60).toString()) }
    val inApp = parseTimerIncrement(inAppMinutes, inAppRemainder)
    val background = parseTimerIncrement(backgroundMinutes, backgroundRemainder)
    val inputHandoff = rememberPresetInputHandoff()

    AlertDialog(
        properties = DialogProperties(usePlatformDefaultWidth = !compactSettingsDialog()),
        modifier = if (compactSettingsDialog()) Modifier.padding(horizontal = 24.dp).widthIn(max = 560.dp).fillMaxWidth() else Modifier,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.timer_increments)) },
        confirmButton = {
            TextButton(
                enabled = inApp != null && background != null,
                onClick = { if (inApp != null && background != null) onConfirm(inApp, background) },
            ) { Text(stringResource(R.string.timer_increments_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        text = {
            InterceptPlatformTextInput(inputHandoff) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    IncrementSectionHeading(R.string.timer_increment_in_app, R.string.timer_increment_in_app_description)
                    DurationPickerControls(
                        minText = inAppMinutes, secText = inAppRemainder,
                        onMinutesChange = { inAppMinutes = it }, onSecondsChange = { inAppRemainder = it },
                        selectedSeconds = inApp,
                    )
                    HorizontalDivider()
                    IncrementSectionHeading(R.string.timer_increment_background, R.string.timer_increment_background_description)
                    DurationPickerControls(
                        minText = backgroundMinutes, secText = backgroundRemainder,
                        onMinutesChange = { backgroundMinutes = it }, onSecondsChange = { backgroundRemainder = it },
                        selectedSeconds = background,
                    )
                }
            }
        },
    )
}

@Composable
private fun IncrementSectionHeading(title: Int, subtitle: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
        Text(stringResource(subtitle), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SinglePresetEditSheet(
    title: String,
    initialSeconds: Int,
    onDismiss: () -> Unit,
    initialName: String,
    onDelete: (() -> Unit)? = null,
    onConfirm: (Int, String) -> Unit,
) {
    var minutes by rememberSaveable { mutableStateOf((initialSeconds / 60).toString()) }
    var seconds by rememberSaveable { mutableStateOf((initialSeconds % 60).toString()) }
    var name by rememberSaveable { mutableStateOf(initialName) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val total = parsePresetDuration(minutes, seconds)
    val inputHandoff = rememberPresetInputHandoff()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val wheelHeight = alarmTickerViewportHeight()
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = { if (!closing) onDismiss() },
        sheetState = state,
        modifier = Modifier.alarmEditorImeLift(),
        shape = AlarmSheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f),
        contentWindowInsets = { WindowInsets.navigationBars },
        dragHandle = null,
    ) {
        val dismissKeyboard = rememberAlarmKeyboardDismissal()
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val close: (() -> Unit) -> Unit = { beforeExit ->
            if (!closing) {
                closing = true
                beforeExit()
                scope.launch {
                    try {
                        dismissKeyboard()
                        state.hide()
                    } finally {
                        onDismiss()
                    }
                }
            }
        }
        val cancel = { close {} }
        AlarmEditorDragHandle(state, cancel)
        InterceptPlatformTextInput(inputHandoff) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp)
                    .pointerInput(focus, keyboard) {
                        detectTapGestures { focus.clearFocus(); keyboard?.hide() }
                    },
            ) {
                val compact = compactSettingsDialog()
                if (compact) {
                    Text(
                        title, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    SheetHeaderButton("Cancel", primary = false, enabled = !closing, onClick = cancel)
                    if (!compact) {
                        Text(
                            title, Modifier.weight(1f).padding(horizontal = 8.dp), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 2,
                        )
                    }
                    SheetHeaderButton("Save", primary = true, enabled = total != null && !closing, icon = Icons.Rounded.Check,
                        onClick = {
                            if (total != null) {
                                val savedName = name.trim()
                                close { onConfirm(total, savedName) }
                            }
                        })
                }
                Column(
                    Modifier.weight(1f, fill = false)
                        .persistentScrollEdges(rememberScrollState(), MaterialTheme.colorScheme.surface)
                        .padding(vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val frame = RoundedCornerShape(26.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(frame)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = .055f))
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .075f), frame)
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            TimerPresetDurationWheel("Minutes", minutes, { minutes = it }, MAX_TIMER_PRESET_SECONDS / 60, wheelHeight)
                        }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            TimerPresetDurationWheel("Seconds", seconds, { seconds = it }, 59, wheelHeight)
                        }
                    }
                    AlarmNameCard(name, { name = it.take(app.expressiveclock.core.MAX_TIMER_NAME_LENGTH) },
                        clearDefault = false, fieldLabel = "Name (optional)")
                    if (onDelete != null) {
                        DeleteAlarmCard(onDelete = { confirmDelete = true }, label = "Delete Preset")
                    }
                }
            }
        }
    }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete preset?") },
            text = { Text(initialName.ifBlank { formatPresetLabel(initialSeconds) }) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun rememberPresetInputHandoff(): PlatformTextInputInterceptor {
    val inputScope = rememberCoroutineScope()
    return remember(inputScope) {
        PlatformTextInputInterceptor { request, nextHandler ->
            // Keep the old session alive until the next field can take it over. Otherwise
            // a focus transfer can flush a keyboard hide before the new input starts.
            val session = inputScope.launch(start = CoroutineStart.UNDISPATCHED) {
                nextHandler.startInputMethod(request)
            }
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { withFrameNanos { } }
                session.cancel()
            }
        }
    }
}

@Composable
private fun DurationPickerFields(
    minText: String,
    secText: String,
    onMinutesChange: (String) -> Unit,
    onSecondsChange: (String) -> Unit,
    maxMinuteDigits: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PresetNumberField(minText, onMinutesChange, "Minutes", maxMinuteDigits, Modifier.weight(1f))
        PresetNumberField(secText, onSecondsChange, "Seconds", 2, Modifier.weight(1f),
            isError = (secText.toIntOrNull() ?: 0) > 59)
    }
}

@Composable
private fun DurationPickerControls(
    minText: String,
    secText: String,
    onMinutesChange: (String) -> Unit,
    onSecondsChange: (String) -> Unit,
    selectedSeconds: Int?,
) {
    val quickOptions = remember { listOf(5, 10, 15, 30, 60, 120, 300) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DurationPickerFields(minText, secText, onMinutesChange, onSecondsChange, maxMinuteDigits = 3)
        Text("Quick options", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.progressiveFalloffs(
            background = MaterialTheme.colorScheme.surfaceContainerHigh,
            startBand = 16.dp,
            endBand = 16.dp,
            vertical = false,
        )) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                modifier = Modifier.fillMaxWidth().selectableGroup(),
            ) {
                items(quickOptions) { seconds ->
                    val isSelected = selectedSeconds == seconds
                    Box(
                        Modifier.clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            .selectable(selected = isSelected) {
                                onMinutesChange((seconds / 60).toString())
                                onSecondsChange((seconds % 60).toString())
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(formatPresetLabel(seconds), style = MaterialTheme.typography.labelMedium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    maxLength: Int,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    var fieldValue by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            withFrameNanos { }
            fieldValue = fieldValue.copy(selection = TextRange(0, fieldValue.text.length))
        }
    }
    LaunchedEffect(value) {
        if (value != fieldValue.text) {
            fieldValue = TextFieldValue(value, TextRange(value.length))
        }
    }
    OutlinedTextField(
        value = fieldValue,
        isError = isError,
        onValueChange = { edited ->
            val filtered = edited.text.filter { it.isDigit() }.take(maxLength)
            fieldValue = if (filtered == edited.text) edited else edited.copy(
                text = filtered,
                selection = TextRange(edited.selection.start.coerceAtMost(filtered.length),
                    edited.selection.end.coerceAtMost(filtered.length)),
            )
            onValueChange(filtered)
        },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.onFocusChanged { focused = it.isFocused },
    )
}

/** Material's minimum dialog width must yield to real side gutters in compact windows. */
@Composable
private fun compactSettingsDialog(): Boolean =
    androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.1f
