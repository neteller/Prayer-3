package app.expressiveclock.ui.screens

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.expressiveclock.R
import app.expressiveclock.core.DND_DURATION_OPTIONS
import app.expressiveclock.core.DailyPrayerSchedule
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PRE_ALERT_OPTIONS
import app.expressiveclock.core.PrayerConfig
import app.expressiveclock.core.PrayerLocation
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.ui.LocalAlarmCards24Hour
import app.expressiveclock.ui.rememberWallTicker
import app.expressiveclock.ui.sheets.alarmSoundTitle
import app.expressiveclock.ui.sheets.rememberAlarmSoundSelector
import app.expressiveclock.ui.theme.ClockFace
import app.expressiveclock.widget.MoonPhaseBitmap
import app.expressiveclock.widget.PrayerCompactWidgetProvider
import app.expressiveclock.widget.PrayerWidgetProvider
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
    val schedule = remember(today, location) {
        MuslimWorldLeagueCalculator.calculate(today, location.latitude, location.longitude, zone)
    }
    val nextPrayer = remember(now.minute, now.hour, today, location) {
        MuslimWorldLeagueCalculator.nextPrayer(now, location)
    }
    val hijriText = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.hijriDateText(today, prayerSettings.hijriDayOffset)
    }
    val hijriArabicText = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.hijriDateArabicText(today, prayerSettings.hijriDayOffset)
    }
    val gregorianText = remember(today) {
        MuslimWorldLeagueCalculator.gregorianDateText(today)
    }
    val prayerProgress = remember(now.minute, now.hour, schedule) {
        MuslimWorldLeagueCalculator.dailyPrayerProgress(now, schedule)
    }
    var compactPreview by rememberSaveable { mutableStateOf(false) }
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
                            fontFamily = ClockFace.family(32f, 96f, 600),
                            fontWeight = FontWeight(600),
                            fontSize = 32.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            style = MaterialTheme.typography.headlineLarge.copy(fontSynthesis = FontSynthesis.None),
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
                    hijriDate = hijriText,
                    hijriArabicDate = hijriArabicText,
                    gregorianDate = gregorianText,
                    gregorianShortDate = gregorianText,
                    prayerProgress = prayerProgress,
                    compactMode = compactPreview,
                    onCompactModeChange = { compactPreview = it },
                    schedule = schedule,
                    today = today,
                    nextPrayer = nextPrayer.prayer.takeIf { nextPrayer.date == today },
                    nextCountdown = formatCountdown(Duration.between(now, nextPrayer.time)),
                    sunriseText = formatLocalTime(schedule.sunrise, use24h),
                    use24h = use24h,
                    pinSupported = pinWidgetSupported,
                    onPinWidget = {
                        runCatching {
                            val provider = if (compactPreview) {
                                PrayerCompactWidgetProvider.component(context)
                            } else {
                                PrayerWidgetProvider.component(context)
                            }
                            AppWidgetManager.getInstance(context).requestPinAppWidget(
                                provider,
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

            items(PrayerName.entries, key = { it.name }) { prayer ->
                val config = prayerSettings.configFor(prayer)
                val isNext = nextPrayer.prayer == prayer && nextPrayer.date == today
                val isExpanded = expandedPrayer == prayer.name
                PrayerRowCard(
                    prayer = prayer,
                    label = prayer.displayLabel(today),
                    timeText = formatLocalTime(schedule.timeFor(prayer), use24h),
                    config = config,
                    isNext = isNext,
                    expanded = isExpanded,
                    dndAccessGranted = dndAccessGranted,
                    onToggleExpand = {
                        expandedPrayer = if (isExpanded) null else prayer.name
                    },
                    onUpdate = { transform -> onUpdatePrayer(prayer, transform) },
                    onRequestDndAccess = openDndSettings,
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

private val ArefRuqaaFontFamily = FontFamily(
    Font(R.font.aref_ruqaa, FontWeight.Normal),
    Font(R.font.aref_ruqaa_bold, FontWeight.Bold),
)

@Composable
private fun PrayerWidgetPreviewCard(
    moonBitmap: androidx.compose.ui.graphics.ImageBitmap,
    hijriDate: String,
    hijriArabicDate: String,
    gregorianDate: String,
    gregorianShortDate: String,
    prayerProgress: Float,
    compactMode: Boolean,
    onCompactModeChange: (Boolean) -> Unit,
    schedule: DailyPrayerSchedule,
    today: LocalDate,
    nextPrayer: PrayerName?,
    nextCountdown: String,
    sunriseText: String,
    use24h: Boolean,
    pinSupported: Boolean,
    onPinWidget: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !compactMode,
                onClick = { onCompactModeChange(false) },
                label = { Text(stringResource(R.string.prayer_widget_style_standard)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("prayer_widget_style_standard"),
            )
            FilterChip(
                selected = compactMode,
                onClick = { onCompactModeChange(true) },
                label = { Text(stringResource(R.string.prayer_widget_style_compact)) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("prayer_widget_style_compact"),
            )
        }

        val primaryColor = MaterialTheme.colorScheme.primary
        val tertiaryColor = MaterialTheme.colorScheme.tertiary
        val outlineColor = MaterialTheme.colorScheme.outlineVariant
        val minorColor = MaterialTheme.colorScheme.onSurfaceVariant

        // Matches the home-screen widget formatting (surfaceContainerHigh rounded card + theme roles).
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedContent(
                targetState = compactMode,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.98f, animationSpec = tween(220)))
                        .togetherWith(fadeOut(tween(150)))
                },
                label = "prayerWidgetPreviewMode",
            ) { isCompact ->
                if (isCompact) {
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
                            Surface(
                                color = primaryColor.copy(alpha = 0.12f),
                                shape = CircleShape,
                                modifier = Modifier.border(
                                    width = 1.dp,
                                    color = primaryColor.copy(alpha = 0.24f),
                                    shape = CircleShape,
                                ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Image(
                                        bitmap = moonBitmap,
                                        contentDescription = "Current moon phase",
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = gregorianShortDate,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = hijriArabicDate,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontFamily = ArefRuqaaFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(
                                    textDirection = TextDirection.Rtl,
                                    fontSynthesis = FontSynthesis.None,
                                    shadow = Shadow(
                                        color = primaryColor.copy(alpha = 0.35f),
                                        offset = Offset(0f, 1.5f),
                                        blurRadius = 3f,
                                    ),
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
                            val dotX = startX + span * prayerProgress.coerceIn(0f, 1f)
                            if (dotX > startX + 1f) {
                                drawLine(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(tertiaryColor.copy(alpha = 0.75f), primaryColor),
                                        startX = startX,
                                        endX = dotX,
                                    ),
                                    start = Offset(startX, cy),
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
                            PrayerName.entries.forEach { prayer ->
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
                                        text = prayer.displayLabel(today),
                                        color = if (active) primaryColor else minorColor,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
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
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                bitmap = moonBitmap,
                                contentDescription = "Current moon phase",
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = hijriDate,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = gregorianDate.uppercase(Locale.getDefault()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            PrayerName.entries.forEach { prayer ->
                                val active = prayer == nextPrayer
                                val timeFormatter = format24
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = prayer.displayLabel(today),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = timeFormatter.format(schedule.timeFor(prayer)),
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 15.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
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
    prayer: PrayerName,
    label: String,
    timeText: String,
    config: PrayerConfig,
    isNext: Boolean,
    expanded: Boolean,
    dndAccessGranted: Boolean,
    onToggleExpand: () -> Unit,
    onUpdate: ((PrayerConfig) -> PrayerConfig) -> Unit,
    onRequestDndAccess: () -> Unit,
) {
    val context = LocalContext.current
    val mainSoundTitle by produceState("Default", config.soundUri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, config.soundUri) }
    }
    val preSoundTitle by produceState("Default", config.preAlertSoundUri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, config.preAlertSoundUri) }
    }
    val pickMainSound = rememberAlarmSoundSelector(config.soundUri) { chosen ->
        onUpdate { it.copy(soundUri = chosen) }
    }
    val pickPreSound = rememberAlarmSoundSelector(config.preAlertSoundUri) { chosen ->
        onUpdate { it.copy(preAlertSoundUri = chosen) }
    }

    val containerColor by animateColorAsState(
        targetValue = when {
            isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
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
                if (isNext) Modifier.border(
                    1.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    RoundedCornerShape(24.dp),
                ) else Modifier,
            ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)
                    .testTag("prayer_card_${prayer.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (isNext) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = prayerIcon(prayer),
                        contentDescription = null,
                        tint = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (isNext) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = "Next",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val summaryParts = buildList {
                        if (config.enabled) {
                            add(mainSoundTitle)
                            if (config.preAlertEnabled) add("-${config.preAlertMinutes} min")
                            if (config.dndEnabled) add("DND ${config.dndDurationMinutes}m")
                        } else {
                            add("Muted")
                        }
                    }
                    Text(
                        text = summaryParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = timeText,
                    fontFamily = ClockFace.family(20f, 92f, if (config.enabled) 600 else 400),
                    fontWeight = FontWeight(if (config.enabled) 600 else 400),
                    fontSize = 20.sp,
                    color = if (config.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFeatureSettings = "tnum",
                        fontSynthesis = FontSynthesis.None,
                    ),
                )

                Spacer(Modifier.width(8.dp))

                Switch(
                    checked = config.enabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(enabled = checked) } },
                    modifier = Modifier.testTag("prayer_switch_${prayer.name.lowercase()}"),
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
                        subtitle = mainSoundTitle,
                        onClick = pickMainSound,
                        testTag = "prayer_sound_${prayer.name.lowercase()}",
                    )

                    // 2. Pre-prayer reminder (5, 10, 15, or 20 min before) with separate sound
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
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "Pre-prayer alert",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = "Play another sound before $label",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = config.preAlertEnabled,
                                    onCheckedChange = { checked ->
                                        onUpdate { it.copy(preAlertEnabled = checked) }
                                    },
                                    modifier = Modifier.testTag("prayer_pre_switch_${prayer.name.lowercase()}"),
                                )
                            }

                            AnimatedVisibility(visible = config.preAlertEnabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        PRE_ALERT_OPTIONS.forEach { minutes ->
                                            FilterChip(
                                                selected = config.preAlertMinutes == minutes,
                                                onClick = {
                                                    onUpdate { it.copy(preAlertMinutes = minutes) }
                                                },
                                                label = { Text("$minutes min") },
                                                colors = FilterChipDefaults.filterChipColors(),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("prayer_pre_${prayer.name.lowercase()}_$minutes"),
                                            )
                                        }
                                    }
                                    SoundPickerRow(
                                        icon = Icons.Outlined.MusicNote,
                                        title = "Reminder sound (${config.preAlertMinutes} min before)",
                                        subtitle = preSoundTitle,
                                        onClick = pickPreSound,
                                        testTag = "prayer_pre_sound_${prayer.name.lowercase()}",
                                    )
                                }
                            }
                        }
                    }

                    // 3. Do Not Disturb mode during prayer time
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
                                    modifier = Modifier.testTag("prayer_dnd_switch_${prayer.name.lowercase()}"),
                                )
                            }

                            AnimatedVisibility(visible = config.dndEnabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        DND_DURATION_OPTIONS.forEach { minutes ->
                                            FilterChip(
                                                selected = config.dndDurationMinutes == minutes,
                                                onClick = {
                                                    onUpdate { it.copy(dndDurationMinutes = minutes) }
                                                },
                                                label = { Text("$minutes min") },
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .testTag("prayer_dnd_${prayer.name.lowercase()}_$minutes"),
                                            )
                                        }
                                    }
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

@Composable
private fun SoundPickerRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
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
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
