package app.expressiveclock.ui.screens

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.expressiveclock.R
import app.expressiveclock.alarm.defaultPrayerSoundUri
import app.expressiveclock.alarm.defaultPrePrayerSoundUri
import app.expressiveclock.core.DailyPrayerSchedule
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PRAYER_TIME_ADJUST_MAX
import app.expressiveclock.core.PRAYER_TIME_ADJUST_MIN
import app.expressiveclock.core.PrayerConfig
import app.expressiveclock.core.PrayerLocation
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.core.formatPrayerOffset
import app.expressiveclock.core.formatPrayerOffsetCompact
import app.expressiveclock.core.formatPrayerOffsetDescription
import app.expressiveclock.ui.LocalAlarmCards24Hour
import app.expressiveclock.ui.components.ExpressiveSteppedOffsetRangeSlider
import app.expressiveclock.ui.components.ExpressiveSteppedOffsetSlider
import app.expressiveclock.ui.rememberWallTicker
import app.expressiveclock.ui.sheets.alarmSoundTitle
import app.expressiveclock.ui.sheets.rememberAlarmSoundSelector
import app.expressiveclock.ui.theme.ClockFace
import app.expressiveclock.widget.MoonPhaseBitmap
import app.expressiveclock.widget.PrayerCompactWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val format24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

@Composable
fun PrayersScreen(
    prayerSettings: PrayerSettings,
    onUpdatePrayer: (PrayerName, (PrayerConfig) -> PrayerConfig) -> Unit,
    onUpdateDuha: ((PrayerConfig) -> PrayerConfig) -> Unit = {},
    onAdjustHijriOffset: (Int) -> Unit,
    onOpenLocationPicker: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val use24h = LocalAlarmCards24Hour.current
    val nowMillis by rememberWallTicker(1_000L)
    val location = prayerSettings.resolvedLocation()
    val zone = location.zone()
    val now = remember(nowMillis, zone) { Instant.ofEpochMilli(nowMillis).atZone(zone) }
    val today = now.toLocalDate()
    val schedule = remember(today, prayerSettings) {
        MuslimWorldLeagueCalculator.calculate(today, location.latitude, location.longitude, zone)
            .withAdjustments(prayerSettings)
    }
    val nextPrayer = remember(now.minute, now.hour, today, prayerSettings) {
        MuslimWorldLeagueCalculator.nextPrayer(now, prayerSettings)
    }
    val hijriText = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.hijriDateText(today, prayerSettings.hijriDayOffset)
    }
    val hijriArabicText = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.fullDateArabicText(today, prayerSettings.hijriDayOffset)
    }
    val gregorianText = remember(today) {
        MuslimWorldLeagueCalculator.gregorianDateText(today)
    }
    val prayerProgress = remember(now.minute, now.hour, schedule) {
        MuslimWorldLeagueCalculator.dailyPrayerProgress(now, schedule)
    }
    val moonPhase = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.moonPhaseFraction(today, prayerSettings.hijriDayOffset)
    }
    val moonLit = MaterialTheme.colorScheme.onSurface.toArgb()
    val moonShadow = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f).toArgb()
    val moonRim = MaterialTheme.colorScheme.outlineVariant.toArgb()
    val moonBitmap = remember(moonPhase, moonLit, moonShadow, moonRim) {
        MoonPhaseBitmap.render(
            phaseFraction = moonPhase,
            sizePx = 96,
            litColor = moonLit,
            shadowColor = moonShadow,
            rimColor = moonRim,
        ).asImageBitmap()
    }

    val nm = remember(context) { context.getSystemService<NotificationManager>() }
    var dndAccessGranted by remember { mutableStateOf(nm?.isNotificationPolicyAccessGranted == true) }
    LifecycleResumeEffect(nm) {
        dndAccessGranted = nm?.isNotificationPolicyAccessGranted == true
        onPauseOrDispose {}
    }
    val anyDndEnabled = PrayerName.entries.any { prayerSettings.configFor(it).dndEnabled }

    var expandedPrayer by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val openDndSettings = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        Unit
    }

    val pinWidgetSupported = remember(context) {
        runCatching {
            AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        }.getOrDefault(false)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = contentPadding.calculateTopPadding() + 4.dp,
                bottom = contentPadding.calculateBottomPadding() + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Prayers",
                            fontWeight = FontWeight.Bold,
                            fontSize = 32.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.headlineLarge,
                        )
                        Text(
                            text = "Muslim World League · Fajr 18° · Isha 17°",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(onClick = onOpenLocationPicker)
                            .testTag("prayer_location_button"),
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Outlined.LocationOn,
                                contentDescription = "Change prayer location",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = location.city,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            item(key = "widget_preview") {
                PrayerWidgetPreviewCard(
                    moonBitmap = moonBitmap,
                    hijriArabicDate = hijriArabicText,
                    gregorianShortDate = gregorianText,
                    prayerProgress = prayerProgress,
                    schedule = schedule,
                    today = today,
                    nextPrayer = nextPrayer.prayer.takeIf { nextPrayer.date == today },
                    nextCountdown = formatCountdown(Duration.between(now, nextPrayer.time)),
                    sunriseText = formatLocalTime(schedule.sunrise, use24h),
                    pinSupported = pinWidgetSupported,
                    onPinWidget = {
                        runCatching {
                            AppWidgetManager.getInstance(context).requestPinAppWidget(
                                PrayerCompactWidgetProvider.component(context),
                                null,
                                null,
                            )
                        }
                    },
                )
            }

            if (anyDndEnabled && !dndAccessGranted) {
                item(key = "dnd_banner") {
                    DndPermissionBanner(onGrantClick = openDndSettings)
                }
            }

            PrayerName.entries.forEach { prayer ->
                item(key = prayer.name) {
                    val config = prayerSettings.configFor(prayer)
                    val isNext = nextPrayer.prayer == prayer && nextPrayer.date == today
                    val isExpanded = expandedPrayer == prayer.name
                    PrayerRowCard(
                        testTagKey = prayer.name.lowercase(),
                        icon = prayerIcon(prayer),
                        label = prayer.displayArabicLabel(today),
                        timeText = formatLocalTime(schedule.timeFor(prayer), use24h),
                        config = config,
                        isHighlighted = isNext,
                        useTertiaryHighlight = false,
                        badgeText = "Next".takeIf { isNext },
                        subtitlePrefix = null,
                        showPreAlert = true,
                        showDnd = true,
                        expanded = isExpanded,
                        dndAccessGranted = dndAccessGranted,
                        onToggleExpand = {
                            expandedPrayer = if (isExpanded) null else prayer.name
                        },
                        onUpdate = { transform -> onUpdatePrayer(prayer, transform) },
                        onRequestDndAccess = openDndSettings,
                    )
                }
                if (prayer == PrayerName.FAJR) {
                    item(key = "duha") {
                        val nowTime = now.toLocalTime()
                        val duhaEnd = schedule.timeFor(PrayerName.DHUHR).minusMinutes(10)
                        val isDuhaNow = !nowTime.isBefore(schedule.duha) && nowTime.isBefore(duhaEnd)
                        val isExpanded = expandedPrayer == "duha"
                        PrayerRowCard(
                            testTagKey = "duha",
                            icon = Icons.Outlined.WbSunny,
                            label = "الضحى",
                            timeText = formatLocalTime(schedule.duha, use24h),
                            config = prayerSettings.duhaConfig,
                            isHighlighted = isDuhaNow,
                            useTertiaryHighlight = true,
                            badgeText = "Now".takeIf { isDuhaNow },
                            subtitlePrefix = "Sunrise ${formatLocalTime(schedule.sunrise, use24h)} + 15 min",
                            showPreAlert = false,
                            showDnd = false,
                            expanded = isExpanded,
                            dndAccessGranted = dndAccessGranted,
                            onToggleExpand = {
                                expandedPrayer = if (isExpanded) null else "duha"
                            },
                            onUpdate = onUpdateDuha,
                            onRequestDndAccess = openDndSettings,
                        )
                    }
                }
            }

            item(key = "time_adjustments") {
                PrayerTimeAdjustmentsCard(
                    prayerSettings = prayerSettings,
                    schedule = schedule,
                    today = today,
                    use24h = use24h,
                    onAdjustPrayer = { prayer, offset ->
                        onUpdatePrayer(prayer) { it.copy(timeOffsetMinutes = offset) }
                    },
                    onAdjustDuha = { offset ->
                        onUpdateDuha { it.copy(timeOffsetMinutes = offset) }
                    },
                )
            }

            item(key = "hijri_offset") {
                HijriOffsetCard(
                    offset = prayerSettings.hijriDayOffset,
                    hijriDate = hijriText,
                    onChange = onAdjustHijriOffset,
                )
            }
        }
    }
}

private val ArabicHijriFontFamily = FontFamily(
    Font(R.font.adoody, FontWeight.Normal),
)

@Composable
private fun PrayerWidgetPreviewCard(
    moonBitmap: androidx.compose.ui.graphics.ImageBitmap,
    hijriArabicDate: String,
    gregorianShortDate: String,
    prayerProgress: Float,
    schedule: DailyPrayerSchedule,
    today: LocalDate,
    nextPrayer: PrayerName?,
    nextCountdown: String,
    sunriseText: String,
    pinSupported: Boolean,
    onPinWidget: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val primaryColor = MaterialTheme.colorScheme.primary
        val tertiaryColor = MaterialTheme.colorScheme.tertiary
        val outlineColor = MaterialTheme.colorScheme.outlineVariant
        val minorColor = MaterialTheme.colorScheme.onSurfaceVariant

        // Matches the home-screen 5×1 Arabic prayer widget formatting.
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(24.dp))
                            .drawBehind {
                                // Right radial accent glow behind the Arabic calligraphy
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            primaryColor.copy(alpha = 0.16f),
                                            primaryColor.copy(alpha = 0.04f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width * 0.78f, size.height * 0.28f),
                                        radius = size.width * 0.42f,
                                    ),
                                    center = Offset(size.width * 0.78f, size.height * 0.28f),
                                    radius = size.width * 0.42f,
                                )
                                // Left secondary glow behind moon + date pill
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            tertiaryColor.copy(alpha = 0.11f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width * 0.14f, size.height * 0.24f),
                                        radius = size.width * 0.28f,
                                    ),
                                    center = Offset(size.width * 0.14f, size.height * 0.24f),
                                    radius = size.width * 0.28f,
                                )
                                // Subtle 8-pointed Rub el Hizb geometric star watermark
                                val starHalf = size.height * 0.42f
                                val starCenter = Offset(size.width * 0.88f, size.height * 0.36f)
                                val topLeft = Offset(starCenter.x - starHalf, starCenter.y - starHalf)
                                val boxSize = Size(starHalf * 2f, starHalf * 2f)
                                val corner = CornerRadius(starHalf * 0.16f, starHalf * 0.16f)
                                val stroke = Stroke(width = 1.5.dp.toPx())
                                drawRoundRect(
                                    color = primaryColor.copy(alpha = 0.09f),
                                    topLeft = topLeft,
                                    size = boxSize,
                                    cornerRadius = corner,
                                    style = stroke,
                                )
                                rotate(45f, pivot = starCenter) {
                                    drawRoundRect(
                                        color = primaryColor.copy(alpha = 0.09f),
                                        topLeft = topLeft,
                                        size = boxSize,
                                        cornerRadius = corner,
                                        style = stroke,
                                    )
                                }
                                // Outer hairline frame
                                drawRoundRect(
                                    color = outlineColor.copy(alpha = 0.45f),
                                    topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                                    size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                                    cornerRadius = CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                                    style = Stroke(width = 1.dp.toPx()),
                                )
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                bitmap = moonBitmap,
                                contentDescription = "Current moon phase",
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            val styledHijriArabic = remember(hijriArabicDate) {
                                app.expressiveclock.widget.arabicWithWesternDigits(
                                    text = hijriArabicDate,
                                    arabicFont = ArabicHijriFontFamily,
                                    digitFont = FontFamily.Default,
                                    digitWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = styledHijriArabic,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    textDirection = TextDirection.Rtl,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        // Solar prayer-day progress horizon bar
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                        ) {
                            val cy = size.height / 2f
                            val padX = size.height / 2f
                            val startX = padX
                            val endX = (size.width - padX).coerceAtLeast(startX + 1f)
                            val span = endX - startX
                            drawLine(
                                color = outlineColor.copy(alpha = 0.42f),
                                start = Offset(startX, cy),
                                end = Offset(endX, cy),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                            for (anchor in floatArrayOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f)) {
                                drawCircle(
                                    color = minorColor.copy(alpha = 0.45f),
                                    radius = 1.6.dp.toPx(),
                                    center = Offset(startX + span * anchor, cy),
                                )
                            }
                            val dotX = endX - span * prayerProgress.coerceIn(0f, 1f)
                            if (dotX < endX - 1f) {
                                drawLine(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(tertiaryColor.copy(alpha = 0.75f), primaryColor),
                                        startX = endX,
                                        endX = dotX,
                                    ),
                                    start = Offset(endX, cy),
                                    end = Offset(dotX, cy),
                                    strokeWidth = 2.4.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                            drawCircle(
                                color = primaryColor.copy(alpha = 0.30f),
                                radius = 4.dp.toPx(),
                                center = Offset(dotX, cy),
                            )
                            drawCircle(
                                color = primaryColor,
                                radius = 2.3.dp.toPx(),
                                center = Offset(dotX, cy),
                            )
                        }

                        Spacer(Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            PrayerName.entries.reversed().forEach { prayer ->
                                val active = prayer == nextPrayer
                                val timeFormatter = format24
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .then(
                                            if (active) {
                                                Modifier
                                                    .background(primaryColor.copy(alpha = 0.14f))
                                                    .border(
                                                        1.dp,
                                                        primaryColor.copy(alpha = 0.30f),
                                                        RoundedCornerShape(10.dp),
                                                    )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .padding(vertical = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = prayer.displayArabicLabel(today),
                                        color = if (active) primaryColor else minorColor,
                                        fontFamily = ArabicHijriFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(
                                            textDirection = TextDirection.Rtl,
                                            fontSynthesis = FontSynthesis.None,
                                        ),
                                    )
                                    Text(
                                        text = timeFormatter.format(schedule.timeFor(prayer)),
                                        color = if (active) primaryColor else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                        }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Next in $nextCountdown · Sunrise $sunriseText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (pinSupported) {
                TextButton(
                    onClick = onPinWidget,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("prayer_pin_widget_button"),
                ) {
                    Icon(
                        Icons.Outlined.Widgets,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Add widget")
                }
            }
        }
    }
}

@Composable
private fun DndPermissionBanner(onGrantClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.DoNotDisturbOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Do Not Disturb access needed",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Allow access so prayer mode can silence interruptions automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f),
                )
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onGrantClick,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("prayer_grant_dnd_button"),
            ) {
                Text("Allow")
            }
        }
    }
}

@Composable
private fun PrayerRowCard(
    testTagKey: String,
    icon: ImageVector,
    label: String,
    timeText: String,
    config: PrayerConfig,
    isHighlighted: Boolean,
    useTertiaryHighlight: Boolean,
    badgeText: String?,
    subtitlePrefix: String?,
    showPreAlert: Boolean,
    showDnd: Boolean,
    expanded: Boolean,
    dndAccessGranted: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: ((PrayerConfig) -> PrayerConfig) -> Unit,
    onRequestDndAccess: () -> Unit,
) {
    val context = LocalContext.current
    val defaultPrayerUri = remember(context) { defaultPrayerSoundUri(context) }
    val defaultPrePrayerUri = remember(context) { defaultPrePrayerSoundUri(context) }
    val defaultPrayerLabel = "Default prayer alert"
    val defaultPrePrayerLabel = "Default pre-prayer alert"
    val mainSoundTitle by produceState(defaultPrayerLabel, config.soundUri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, config.soundUri, defaultPrayerLabel) }
    }
    val preSoundTitle by produceState(defaultPrePrayerLabel, config.preAlertSoundUri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, config.preAlertSoundUri, defaultPrePrayerLabel) }
    }
    val pickMainSound = rememberAlarmSoundSelector(
        sound = config.soundUri,
        defaultTitle = defaultPrayerLabel,
        defaultSubtitle = "Built-in prayer alert sound",
        defaultSourceLabel = "Built-in alert",
        defaultPreviewUri = defaultPrayerUri,
        pageTitle = "Prayer Sound",
    ) { chosen ->
        onUpdate { it.copy(soundUri = chosen) }
    }
    val pickPreSound = rememberAlarmSoundSelector(
        sound = config.preAlertSoundUri,
        defaultTitle = defaultPrePrayerLabel,
        defaultSubtitle = "Built-in pre-prayer alert sound",
        defaultSourceLabel = "Built-in reminder",
        defaultPreviewUri = defaultPrePrayerUri,
        pageTitle = "Reminder Sound",
    ) { chosen ->
        onUpdate { it.copy(preAlertSoundUri = chosen) }
    }

    val highlightAccent = if (useTertiaryHighlight) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    val highlightContainer = if (useTertiaryHighlight) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer
    val onHighlightAccent = if (useTertiaryHighlight) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary

    val containerColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> highlightContainer.copy(alpha = 0.48f)
            expanded -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = tween(200),
        label = "prayerCardBg",
    )

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) Modifier.border(
                    1.dp,
                    highlightAccent.copy(alpha = 0.35f),
                    RoundedCornerShape(24.dp),
                ) else Modifier,
            ),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
                    .testTag("prayer_card_$testTagKey"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isHighlighted) highlightAccent.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isHighlighted) highlightAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = label,
                            fontFamily = ArabicHijriFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = TextStyle(
                                textDirection = TextDirection.Rtl,
                                fontSynthesis = FontSynthesis.None,
                            ),
                        )
                        if (badgeText != null) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = highlightAccent,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = onHighlightAccent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val summaryParts = buildList {
                        if (subtitlePrefix != null) add(subtitlePrefix)
                        if (config.enabled) {
                            add(mainSoundTitle)
                            if (showPreAlert && config.preAlertEnabled) add(formatPrayerOffsetCompact(config.preAlertMinutes))
                            if (showDnd && config.dndEnabled) {
                                add("DND ${formatPrayerOffsetCompact(config.dndStartMinutes)}→${formatPrayerOffsetCompact(config.dndEndMinutes)}")
                            }
                        } else {
                            add("Muted")
                        }
                    }
                    Text(
                        text = summaryParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDirection = TextDirection.Ltr,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = timeText,
                    fontFamily = ClockFace.family(20f, 92f, if (config.enabled) 600 else 400),
                    fontWeight = FontWeight(if (config.enabled) 600 else 400),
                    fontSize = 20.sp,
                    color = if (config.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFeatureSettings = "tnum",
                        fontSynthesis = FontSynthesis.None,
                        textDirection = TextDirection.Ltr,
                    ),
                )

                Spacer(Modifier.width(8.dp))

                Switch(
                    checked = config.enabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(enabled = checked) } },
                    modifier = Modifier.testTag("prayer_switch_$testTagKey"),
                )

                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse $label settings" else "Expand $label settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(20.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    // 1. Main prayer sound
                    SoundPickerRow(
                        icon = Icons.Outlined.MusicNote,
                        title = "Prayer sound",
                        subtitle = mainSoundTitle.takeIf { config.soundUri != null },
                        onClick = pickMainSound,
                        testTag = "prayer_sound_$testTagKey",
                    )

                    // 2. Pre-prayer reminder (-30..0 min) with separate sound (not shown for Duha)
                    if (showPreAlert) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Outlined.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "Pre-prayer alert",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = config.preAlertEnabled,
                                    onCheckedChange = { checked ->
                                        onUpdate { it.copy(preAlertEnabled = checked) }
                                    },
                                    modifier = Modifier.testTag("prayer_pre_switch_$testTagKey"),
                                )
                            }

                            AnimatedVisibility(visible = config.preAlertEnabled) {
                                var previewPreMinutes by remember(config.preAlertMinutes) {
                                    mutableStateOf(config.preAlertMinutes)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = formatPrayerOffsetDescription(previewPreMinutes),
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                textDirection = TextDirection.Ltr,
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Text(
                                                text = formatPrayerOffset(previewPreMinutes),
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    textDirection = TextDirection.Ltr,
                                                ),
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    ExpressiveSteppedOffsetSlider(
                                        minutes = config.preAlertMinutes,
                                        onMinutesChange = { minutes ->
                                            previewPreMinutes = minutes
                                            onUpdate { it.copy(preAlertMinutes = minutes) }
                                        },
                                        onPreviewChange = { previewPreMinutes = it },
                                        accessibilityLabel = "Pre-prayer alert offset for $label",
                                        testTag = "prayer_pre_slider_$testTagKey",
                                    )
                                    SoundPickerRow(
                                        icon = Icons.Outlined.MusicNote,
                                        title = "Pre-prayer alert",
                                        subtitle = preSoundTitle.takeIf { config.preAlertSoundUri != null },
                                        onClick = pickPreSound,
                                        testTag = "prayer_pre_sound_$testTagKey",
                                    )
                                }
                            }
                        }
                    }
                    }

                    // 3. Do Not Disturb mode during obligatory prayer times (not shown for Duha)
                    if (showDnd) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Outlined.DoNotDisturbOn,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "Do Not Disturb",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "Silence device during $label",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = config.dndEnabled,
                                        onCheckedChange = { checked ->
                                            onUpdate { it.copy(dndEnabled = checked) }
                                        },
                                        modifier = Modifier.testTag("prayer_dnd_switch_$testTagKey"),
                                    )
                                }

                                AnimatedVisibility(visible = config.dndEnabled) {
                                    var previewStart by remember(config.dndStartMinutes) {
                                        mutableStateOf(config.dndStartMinutes)
                                    }
                                    var previewEnd by remember(config.dndEndMinutes) {
                                        mutableStateOf(config.dndEndMinutes)
                                    }
                                    val durationMin = (previewEnd - previewStart).coerceAtLeast(5)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = "$durationMin min window",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Surface(
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Text(
                                                    text = "${formatPrayerOffset(previewStart)} → ${formatPrayerOffset(previewEnd)}",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        textDirection = TextDirection.Ltr,
                                                    ),
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        ExpressiveSteppedOffsetRangeSlider(
                                            startMinutes = config.dndStartMinutes,
                                            endMinutes = config.dndEndMinutes,
                                            onRangeChange = { start, end ->
                                                previewStart = start
                                                previewEnd = end
                                                onUpdate {
                                                    it.copy(
                                                        dndStartMinutes = start,
                                                        dndEndMinutes = end,
                                                    )
                                                }
                                            },
                                            onPreviewChange = { start, end ->
                                                previewStart = start
                                                previewEnd = end
                                            },
                                            accessibilityLabel = "Do Not Disturb window for $label",
                                            testTag = "prayer_dnd_slider_$testTagKey",
                                        )
                                        if (!dndAccessGranted) {
                                            TextButton(
                                                onClick = onRequestDndAccess,
                                                modifier = Modifier.heightIn(min = 48.dp),
                                            ) {
                                                Text("Grant Do Not Disturb permission")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SoundPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Ltr,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "Change",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun HijriOffsetCard(
    offset: Int,
    hijriDate: String,
    onChange: (Int) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hijri date adjustment",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "$hijriDate (${if (offset > 0) "+$offset" else "$offset"} d)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = { onChange((offset - 1).coerceIn(-2, 2)) },
                enabled = offset > -2,
                modifier = Modifier.testTag("hijri_offset_minus"),
            ) {
                Icon(Icons.Outlined.Remove, contentDescription = "Decrease Hijri date by 1 day")
            }
            IconButton(
                onClick = { onChange((offset + 1).coerceIn(-2, 2)) },
                enabled = offset < 2,
                modifier = Modifier.testTag("hijri_offset_plus"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "Increase Hijri date by 1 day")
            }
        }
    }
}

@Composable
private fun PrayerTimeAdjustmentsCard(
    prayerSettings: PrayerSettings,
    schedule: DailyPrayerSchedule,
    today: LocalDate,
    use24h: Boolean,
    onAdjustPrayer: (PrayerName, Int) -> Unit,
    onAdjustDuha: (Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(true) }
    val allOffsets = PrayerName.entries.map { prayerSettings.configFor(it).timeOffsetMinutes } +
        prayerSettings.duhaConfig.timeOffsetMinutes
    val adjustedCount = allOffsets.count { it != 0 }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                    .testTag("prayer_adjustments_header"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Adjust prayer times",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = if (adjustedCount == 0) {
                            "Fine-tune each prayer (±30 min)"
                        } else {
                            "$adjustedCount adjusted (±30 min)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (adjustedCount > 0) {
                    TextButton(
                        onClick = {
                            PrayerName.entries.forEach { prayer ->
                                if (prayerSettings.configFor(prayer).timeOffsetMinutes != 0) {
                                    onAdjustPrayer(prayer, 0)
                                }
                            }
                            if (prayerSettings.duhaConfig.timeOffsetMinutes != 0) {
                                onAdjustDuha(0)
                            }
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("prayer_adjustments_reset"),
                    ) {
                        Text("Reset")
                    }
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("prayer_adjustments_toggle"),
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (expanded) "Collapse prayer time adjustments" else "Expand prayer time adjustments",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(140)),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp),
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        val entries = buildList {
                            PrayerName.entries.forEach { prayer ->
                                add(
                                    AdjustmentEntry(
                                        key = prayer.name.lowercase(),
                                        label = prayer.displayArabicLabel(today),
                                        timeText = formatLocalTime(schedule.timeFor(prayer), use24h),
                                        offset = prayerSettings.configFor(prayer).timeOffsetMinutes,
                                        onChange = { next -> onAdjustPrayer(prayer, next) },
                                    ),
                                )
                                if (prayer == PrayerName.FAJR) {
                                    add(
                                        AdjustmentEntry(
                                            key = "duha",
                                            label = "الضحى",
                                            timeText = formatLocalTime(schedule.duha, use24h),
                                            offset = prayerSettings.duhaConfig.timeOffsetMinutes,
                                            onChange = onAdjustDuha,
                                        ),
                                    )
                                }
                            }
                        }

                        entries.forEachIndexed { index, entry ->
                            PrayerAdjustmentRow(entry)
                            if (index < entries.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class AdjustmentEntry(
    val key: String,
    val label: String,
    val timeText: String,
    val offset: Int,
    val onChange: (Int) -> Unit,
)

@Composable
private fun PrayerAdjustmentRow(entry: AdjustmentEntry) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag("prayer_adjust_row_${entry.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Right side in RTL: Arabic prayer name + adjusted clock time preview.
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                fontFamily = ArabicHijriFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(
                    textDirection = TextDirection.Rtl,
                    fontSynthesis = FontSynthesis.None,
                ),
            )
            Text(
                text = entry.timeText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFeatureSettings = "tnum",
                    textDirection = TextDirection.Ltr,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Left side in RTL: + (increment)  number  - (decrement) matching HijriOffsetCard style.
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { entry.onChange((entry.offset + 1).coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX)) },
                enabled = entry.offset < PRAYER_TIME_ADJUST_MAX,
                modifier = Modifier.testTag("prayer_adjust_inc_${entry.key}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = "Increase ${entry.label} time by 1 minute",
                )
            }
            Text(
                text = if (entry.offset > 0) "+${entry.offset}" else "${entry.offset}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFeatureSettings = "tnum",
                    textDirection = TextDirection.Ltr,
                ),
                fontWeight = if (entry.offset != 0) FontWeight.SemiBold else FontWeight.Normal,
                color = if (entry.offset != 0) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .widthIn(min = 34.dp)
                    .padding(horizontal = 2.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            IconButton(
                onClick = { entry.onChange((entry.offset - 1).coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX)) },
                enabled = entry.offset > PRAYER_TIME_ADJUST_MIN,
                modifier = Modifier.testTag("prayer_adjust_dec_${entry.key}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Remove,
                    contentDescription = "Decrease ${entry.label} time by 1 minute",
                )
            }
        }
    }
}

private fun prayerIcon(prayer: PrayerName): ImageVector = when (prayer) {
    PrayerName.FAJR -> Icons.Outlined.WbTwilight
    PrayerName.DHUHR -> Icons.Outlined.WbSunny
    PrayerName.ASR -> Icons.Outlined.WbSunny
    PrayerName.MAGHRIB -> Icons.Outlined.WbTwilight
    PrayerName.ISHA -> Icons.Outlined.NightsStay
}

private fun formatLocalTime(time: LocalTime, @Suppress("UNUSED_PARAMETER") use24h: Boolean): String =
    format24.format(time)

private fun formatCountdown(duration: Duration): String {
    val totalMinutes = (duration.seconds.coerceAtLeast(0L) + 59L) / 60L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        minutes > 0 -> "${minutes}m"
        else -> "<1m"
    }
}
