package app.expressiveclock.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import app.expressiveclock.R
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.ClockSettings
import app.expressiveclock.data.ColourSource
import app.expressiveclock.data.DigitalBackground
import app.expressiveclock.data.HourFormat
import app.expressiveclock.data.WidgetColorSwatch
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.ui.progressiveFalloffs
import app.expressiveclock.ui.theme.Palette
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val PrayerRuqaaFontFamily = FontFamily(
    Font(R.font.aref_ruqaa, FontWeight.Normal),
    Font(R.font.aref_ruqaa_bold, FontWeight.Bold),
)

private val previewTime24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/**
 * Dedicated configuration screen for the 5x1 Arabic calligraphic prayer widget, giving it the same
 * per-widget theme, background style, opacity, palette, and color customization controls as the
 * original analog and digital clock widgets.
 */
@Composable
fun PrayerCompactWidgetConfigScreen(
    initial: WidgetConfig,
    settings: ClockSettings,
    prayerSettings: PrayerSettings,
    isNew: Boolean = true,
    onCancel: () -> Unit,
    onSave: (WidgetConfig) -> Unit,
) {
    var config by remember(initial) { mutableStateOf(initial) }
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    val colours = remember(context, config, settings) {
        WidgetColours.resolve(context, config, settings)
    }
    val use24h = remember(context, settings.alarms.hourFormat) {
        when (settings.alarms.hourFormat) {
            HourFormat.H24 -> true
            HourFormat.H12 -> false
            HourFormat.SYSTEM -> android.text.format.DateFormat.is24HourFormat(context)
        }
    }

    val location = prayerSettings.resolvedLocation()
    val now = remember(location) { ZonedDateTime.now(location.zone()) }
    val today = now.toLocalDate()
    val schedule = remember(today, location) {
        MuslimWorldLeagueCalculator.calculate(today, location.latitude, location.longitude, location.zone())
    }
    val nextPrayer = remember(now, location) {
        MuslimWorldLeagueCalculator.nextPrayer(now, location).takeIf { it.date == today }?.prayer
    }
    val prayerProgress = remember(now, schedule) {
        MuslimWorldLeagueCalculator.dailyPrayerProgress(now, schedule)
    }
    val hijriArabic = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.hijriDateArabicText(today, prayerSettings.hijriDayOffset)
    }
    val gregorianDate = remember(today) {
        MuslimWorldLeagueCalculator.gregorianDateText(today)
    }
    val moonPhase = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.moonPhaseFraction(today, prayerSettings.hijriDayOffset)
    }

    val accentColor = Color(config.digitalHourColor?.toInt() ?: colours.accent)
    val dateColor = Color(config.digitalDateColor?.toInt() ?: colours.onFace)
    val textColor = Color(config.digitalMinuteColor?.toInt() ?: colours.onFace)
    val minorColor = Color(colours.minor)
    val faceColor = Color(withBackgroundOpacity(colours.face, config.backgroundOpacity))
    val outlineColor = Color(colours.outline)

    val moonBitmap = remember(moonPhase, config.digitalHourColor, colours.accent, colours.onFace) {
        val lit = config.digitalHourColor?.toInt() ?: colours.accent
        MoonPhaseBitmap.render(
            phaseFraction = moonPhase,
            sizePx = 48,
            litColor = lit,
            shadowColor = ColorUtils.setAlphaComponent(colours.onFace, 44),
            rimColor = ColorUtils.setAlphaComponent(lit, 140),
        ).asImageBitmap()
    }

    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("prayer_widget_config_back"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = if (isNew) "Configure prayer widget" else "Edit prayer widget",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(Modifier.size(48.dp))
            }

            // Live 5x1 Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                PrayerCompactLivePreview(
                    backgroundStyle = config.digitalBackground,
                    faceColor = faceColor,
                    accentColor = accentColor,
                    dateColor = dateColor,
                    textColor = textColor,
                    minorColor = minorColor,
                    tertiaryColor = Color(colours.minuteHand),
                    outlineColor = outlineColor,
                    showDate = config.showDate,
                    showMoon = config.showDayOfWeek,
                    moonBitmap = moonBitmap,
                    gregorianDate = gregorianDate,
                    hijriArabic = hijriArabic,
                    prayerProgress = prayerProgress,
                    schedule = schedule,
                    today = today,
                    nextPrayer = nextPrayer,
                    use24h = use24h,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .progressiveFalloffs(
                        background = MaterialTheme.colorScheme.surface,
                        startBand = 16.dp,
                        endBand = 20.dp,
                        enabled = { scrollState.maxValue in 1 until Int.MAX_VALUE },
                    )
                    .verticalScroll(scrollState),
            ) {
                PrayerSectionHeader("Colour source")
                PrayerSegmentedRow(
                    value = config.colour,
                    options = ColourSource.entries,
                    label = { it.label },
                    onSelect = { source ->
                        config = config.copy(
                            colour = source,
                            digitalHourColor = if (source == ColourSource.PALETTE) config.digitalHourColor else null,
                        )
                    },
                )

                if (config.colour == ColourSource.PALETTE) {
                    PrayerSectionHeader("Theme palette")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(Palette.entries, key = { it.name }) { palette ->
                            val selected = config.palette == palette
                            FilterChip(
                                selected = selected,
                                onClick = { config = config.copy(palette = palette) },
                                label = { Text(palette.displayName) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }

                PrayerSectionHeader("Background")
                PrayerSegmentedRow(
                    value = config.digitalBackground,
                    options = DigitalBackground.entries,
                    label = { it.label },
                    onSelect = { config = config.copy(digitalBackground = it) },
                )

                if (config.digitalBackground == DigitalBackground.FILLED) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Background opacity · ${config.backgroundOpacity}%",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Slider(
                            value = config.backgroundOpacity.toFloat(),
                            onValueChange = { config = config.copy(backgroundOpacity = it.roundToInt()) },
                            valueRange = 0f..100f,
                            modifier = Modifier.testTag("prayer_widget_opacity_slider"),
                        )
                    }
                }

                PrayerSwitchRow(
                    title = "Show Gregorian date",
                    checked = config.showDate,
                    onChange = { config = config.copy(showDate = it) },
                    testTag = "prayer_widget_show_date_switch",
                )

                PrayerSwitchRow(
                    title = "Show moon phase",
                    checked = config.showDayOfWeek,
                    onChange = { config = config.copy(showDayOfWeek = it) },
                    testTag = "prayer_widget_show_moon_switch",
                )

                PrayerSectionHeader("Accent colour")
                PrayerSwatchRow(
                    selectedArgb = config.digitalHourColor,
                    onSelect = { argb -> config = config.copy(digitalHourColor = argb) },
                )

                PrayerSectionHeader("Dates colour")
                PrayerSwatchRow(
                    selectedArgb = config.digitalDateColor,
                    onSelect = { argb -> config = config.copy(digitalDateColor = argb) },
                )

                PrayerSectionHeader("Prayer times colour")
                PrayerSwatchRow(
                    selectedArgb = config.digitalMinuteColor,
                    onSelect = { argb -> config = config.copy(digitalMinuteColor = argb) },
                )

                Spacer(Modifier.height(24.dp))
            }

            Button(
                onClick = { onSave(config) },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .height(54.dp)
                    .testTag("prayer_widget_config_save"),
            ) {
                Text(
                    text = if (isNew) "Add widget" else "Save",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun PrayerCompactLivePreview(
    backgroundStyle: DigitalBackground,
    faceColor: Color,
    accentColor: Color,
    dateColor: Color,
    textColor: Color,
    minorColor: Color,
    tertiaryColor: Color,
    outlineColor: Color,
    showDate: Boolean,
    showMoon: Boolean,
    moonBitmap: androidx.compose.ui.graphics.ImageBitmap,
    gregorianDate: String,
    hijriArabic: String,
    prayerProgress: Float,
    schedule: app.expressiveclock.core.DailyPrayerSchedule,
    today: java.time.LocalDate,
    nextPrayer: PrayerName?,
    use24h: Boolean,
) {
    val containerColor by animateColorAsState(
        targetValue = if (backgroundStyle == DigitalBackground.FILLED) faceColor else Color.Transparent,
        label = "previewFaceColor",
    )
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(22.dp),
        border = if (backgroundStyle == DigitalBackground.OUTLINED) BorderStroke(2.dp, accentColor) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .drawBehind {
                    if (backgroundStyle == DigitalBackground.FILLED) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.16f),
                                    accentColor.copy(alpha = 0.04f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.78f, size.height * 0.28f),
                                radius = size.width * 0.42f,
                            ),
                            center = Offset(size.width * 0.78f, size.height * 0.28f),
                            radius = size.width * 0.42f,
                        )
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
                        val starHalf = size.height * 0.42f
                        val starCenter = Offset(size.width * 0.88f, size.height * 0.36f)
                        val topLeft = Offset(starCenter.x - starHalf, starCenter.y - starHalf)
                        val boxSize = Size(starHalf * 2f, starHalf * 2f)
                        val corner = CornerRadius(starHalf * 0.16f, starHalf * 0.16f)
                        val stroke = Stroke(width = 1.5.dp.toPx())
                        drawRoundRect(
                            color = accentColor.copy(alpha = 0.09f),
                            topLeft = topLeft,
                            size = boxSize,
                            cornerRadius = corner,
                            style = stroke,
                        )
                        rotate(45f, pivot = starCenter) {
                            drawRoundRect(
                                color = accentColor.copy(alpha = 0.09f),
                                topLeft = topLeft,
                                size = boxSize,
                                cornerRadius = corner,
                                style = stroke,
                            )
                        }
                        drawRoundRect(
                            color = outlineColor.copy(alpha = 0.42f),
                            topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                            size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                            cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showDate) {
                    Surface(
                        color = accentColor.copy(alpha = 0.12f),
                        shape = CircleShape,
                        modifier = Modifier.border(
                            width = 1.dp,
                            color = accentColor.copy(alpha = 0.24f),
                            shape = CircleShape,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showMoon) {
                                Image(
                                    bitmap = moonBitmap,
                                    contentDescription = "Current moon phase",
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                            }
                            Text(
                                text = gregorianDate,
                                color = dateColor,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = hijriArabic,
                    color = dateColor,
                    fontFamily = PrayerRuqaaFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        textDirection = TextDirection.Rtl,
                        fontSynthesis = FontSynthesis.None,
                        shadow = Shadow(
                            color = accentColor.copy(alpha = 0.35f),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 3f,
                        ),
                    ),
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(6.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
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
                        radius = 1.4.dp.toPx(),
                        center = Offset(startX + span * anchor, cy),
                    )
                }
                val dotX = startX + span * prayerProgress.coerceIn(0f, 1f)
                if (dotX > startX + 1f) {
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(tertiaryColor.copy(alpha = 0.75f), accentColor),
                            startX = startX,
                            endX = dotX,
                        ),
                        start = Offset(startX, cy),
                        end = Offset(dotX, cy),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                drawCircle(
                    color = accentColor.copy(alpha = 0.32f),
                    radius = 3.5.dp.toPx(),
                    center = Offset(dotX, cy),
                )
                drawCircle(
                    color = accentColor,
                    radius = 2.dp.toPx(),
                    center = Offset(dotX, cy),
                )
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val formatter = previewTime24
                PrayerName.entries.forEach { prayer ->
                    val active = prayer == nextPrayer
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (active) {
                                    Modifier
                                        .background(accentColor.copy(alpha = 0.14f))
                                        .border(1.dp, accentColor.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = prayer.displayLabel(today),
                            color = if (active) accentColor else minorColor,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = formatter.format(schedule.timeFor(prayer)),
                            color = if (active) accentColor else textColor,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrayerSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
private fun <T> PrayerSegmentedRow(
    value: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    val selectedIndex = options.indexOf(value).coerceAtLeast(0)
    val bias by animateFloatAsState(
        targetValue = if (options.size > 1) -1f + (2f * selectedIndex / (options.size - 1)) else -1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioLowBouncy),
        label = "prayerSegmentedBias",
    )

    Box(
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(1f / options.size)
                .fillMaxSize()
                .align(BiasAlignment(bias, 0f))
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val selected = option == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onSelect(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(option),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrayerSwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier.testTag(testTag),
        )
    }
}

@Composable
private fun PrayerSwatchRow(
    selectedArgb: Long?,
    onSelect: (Long?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Default theme colour reset chip
        val isAuto = selectedArgb == null
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable { onSelect(null) },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(
                        width = if (isAuto) 2.5.dp else 1.dp,
                        color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "A",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        WidgetColorSwatch.entries.forEach { swatch ->
            val selected = selectedArgb == swatch.colorArgb
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(swatch.colorArgb) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(swatch.colorArgb))
                        .border(
                            width = if (selected) 2.5.dp else 0.dp,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "${swatch.label} selected",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
