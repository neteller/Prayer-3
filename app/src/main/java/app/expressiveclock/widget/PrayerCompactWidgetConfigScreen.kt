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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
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
import app.expressiveclock.core.DailyPrayerSchedule
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.ClockSettings
import app.expressiveclock.data.ColourSource
import app.expressiveclock.data.DEFAULT_PRAYER_FONT_SCALE
import app.expressiveclock.data.DigitalBackground
import app.expressiveclock.data.DigitalTypefaceWeight
import app.expressiveclock.data.MAX_PRAYER_FONT_SCALE
import app.expressiveclock.data.MIN_PRAYER_FONT_SCALE
import app.expressiveclock.data.WidgetColorSwatch
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.WidgetFontFamily
import app.expressiveclock.data.clampPrayerFontScale
import app.expressiveclock.ui.progressiveFalloffs
import app.expressiveclock.ui.theme.Palette
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val PrayerArabicFontFamily = FontFamily(
    Font(R.font.adoody, FontWeight.Normal),
)

internal fun arabicWithWesternDigits(
    text: String,
    arabicFont: FontFamily,
    digitFont: FontFamily,
    digitWeight: FontWeight,
    digitScale: Float = 0.86f,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val isDigit = text[i] in '0'..'9'
        val start = i
        while (i < text.length && (text[i] in '0'..'9') == isDigit) i++
        val segment = text.substring(start, i)
        if (isDigit) {
            pushStyle(
                SpanStyle(
                    fontFamily = digitFont,
                    fontWeight = digitWeight,
                    fontFeatureSettings = "tnum",
                    fontSize = (1f * digitScale).let { androidx.compose.ui.unit.TextUnit(it, androidx.compose.ui.unit.TextUnitType.Em) },
                )
            )
            append(segment)
            pop()
        } else {
            pushStyle(
                SpanStyle(
                    fontFamily = arabicFont,
                    fontWeight = FontWeight.Normal,
                    fontSynthesis = FontSynthesis.None,
                )
            )
            append(segment)
            pop()
        }
    }
}

private val previewTime24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/**
 * Shared configuration screen for BOTH prayer widgets: the 5×1 Arabic calligraphic widget
 * (`isCompact = true`) and the classic prayer times widget (`isCompact = false`).
 * Offers colour source, palette, background, opacity, toggles, colour swatches, font family,
 * font weight, and independent font size sliders for dates, prayer names, and prayer times.
 */
@Composable
fun PrayerCompactWidgetConfigScreen(
    initial: WidgetConfig,
    settings: ClockSettings,
    prayerSettings: PrayerSettings,
    isNew: Boolean = true,
    isCompact: Boolean = true,
    onCancel: () -> Unit,
    onSave: (WidgetConfig) -> Unit,
) {
    var config by remember(initial) { mutableStateOf(initial) }
    val scrollState = rememberScrollState()
    val context = LocalContext.current

    val colours = remember(context, config, settings) {
        WidgetColours.resolve(context, config, settings)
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
    val hijriEnglish = remember(today, prayerSettings.hijriDayOffset) {
        MuslimWorldLeagueCalculator.hijriDateText(today, prayerSettings.hijriDayOffset)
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

    val availableWeights = remember(config.prayerFont) {
        when (config.prayerFont) {
            WidgetFontFamily.GOOGLE_SANS, WidgetFontFamily.GOOGLE_SANS_NORMAL -> DigitalTypefaceWeight.entries
            WidgetFontFamily.SERIF, WidgetFontFamily.MONOSPACE -> listOf(
                DigitalTypefaceWeight.REGULAR,
                DigitalTypefaceWeight.MEDIUM,
                DigitalTypefaceWeight.BOLD,
            )
            WidgetFontFamily.CURSIVE -> listOf(
                DigitalTypefaceWeight.REGULAR,
                DigitalTypefaceWeight.BOLD,
            )
        }
    }
    val effectiveWeight = if (config.prayerWeight in availableWeights) config.prayerWeight else availableWeights.last()
    val previewFontFamily = config.prayerFont.toComposeFontFamily(effectiveWeight.weightInt)
    val previewFontWeight = remember(effectiveWeight) {
        FontWeight(effectiveWeight.weightInt)
    }

    val moonBitmap = remember(moonPhase, config.digitalHourColor, colours.accent, colours.onFace, isCompact) {
        val lit = if (isCompact) (config.digitalHourColor?.toInt() ?: colours.accent) else (config.digitalDateColor?.toInt() ?: colours.onFace)
        MoonPhaseBitmap.render(
            phaseFraction = moonPhase,
            sizePx = 48,
            litColor = lit,
            shadowColor = ColorUtils.setAlphaComponent(colours.onFace, 44),
            rimColor = if (isCompact) ColorUtils.setAlphaComponent(lit, 140) else colours.outline,
        ).asImageBitmap()
    }

    val hasCustomFontScale = config.prayerDateFontScale != DEFAULT_PRAYER_FONT_SCALE ||
        config.prayerLabelFontScale != DEFAULT_PRAYER_FONT_SCALE ||
        config.prayerTimeFontScale != DEFAULT_PRAYER_FONT_SCALE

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
                    text = if (isNew) {
                        if (isCompact) "Configure 5×1 prayer widget" else "Configure prayer widget"
                    } else {
                        if (isCompact) "Edit 5×1 prayer widget" else "Edit prayer widget"
                    },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(48.dp))
            }

            // Live Preview matching whichever prayer widget is being configured
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                if (isCompact) {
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
                        fontFamily = previewFontFamily,
                        fontWeight = previewFontWeight,
                        dateScale = clampPrayerFontScale(config.prayerDateFontScale),
                        labelScale = clampPrayerFontScale(config.prayerLabelFontScale),
                        timeScale = clampPrayerFontScale(config.prayerTimeFontScale),
                    )
                } else {
                    PrayerClassicLivePreview(
                        backgroundStyle = config.digitalBackground,
                        faceColor = faceColor,
                        accentColor = accentColor,
                        dateColor = dateColor,
                        textColor = textColor,
                        minorColor = minorColor,
                        showDate = config.showDate,
                        showMoon = config.showDayOfWeek,
                        moonBitmap = moonBitmap,
                        hijriText = hijriEnglish,
                        gregorianDate = gregorianDate.uppercase(Locale.ENGLISH),
                        schedule = schedule,
                        today = today,
                        nextPrayer = nextPrayer,
                        fontFamily = previewFontFamily,
                        fontWeight = previewFontWeight,
                        dateScale = clampPrayerFontScale(config.prayerDateFontScale),
                        labelScale = clampPrayerFontScale(config.prayerLabelFontScale),
                        timeScale = clampPrayerFontScale(config.prayerTimeFontScale),
                    )
                }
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
                PrayerSectionHeader("Font style")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(WidgetFontFamily.entries, key = { it.name }) { fontOption ->
                        val selected = config.prayerFont == fontOption
                        val optionFamily = fontOption.toComposeFontFamily(400)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val nextWeights = when (fontOption) {
                                    WidgetFontFamily.GOOGLE_SANS, WidgetFontFamily.GOOGLE_SANS_NORMAL -> DigitalTypefaceWeight.entries
                                    WidgetFontFamily.SERIF, WidgetFontFamily.MONOSPACE -> listOf(
                                        DigitalTypefaceWeight.REGULAR,
                                        DigitalTypefaceWeight.MEDIUM,
                                        DigitalTypefaceWeight.BOLD,
                                    )
                                    WidgetFontFamily.CURSIVE -> listOf(
                                        DigitalTypefaceWeight.REGULAR,
                                        DigitalTypefaceWeight.BOLD,
                                    )
                                }
                                val safeWeight = if (config.prayerWeight in nextWeights) config.prayerWeight else nextWeights.last()
                                config = config.copy(prayerFont = fontOption, prayerWeight = safeWeight)
                            },
                            label = { Text(fontOption.label, fontFamily = optionFamily) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("prayer_font_${fontOption.name.lowercase(Locale.ROOT)}"),
                        )
                    }
                }

                if (isCompact) {
                    Text(
                        text = "Arabic date & prayer names use Adoody; this style applies to times & Gregorian date.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                    )
                }

                if (availableWeights.size > 1) {
                    PrayerSectionHeader("Font weight")
                    PrayerSegmentedRow(
                        value = effectiveWeight,
                        options = availableWeights,
                        label = { it.label },
                        onSelect = { config = config.copy(prayerWeight = it) },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Font size",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (hasCustomFontScale) {
                        TextButton(
                            onClick = {
                                config = config.copy(
                                    prayerDateFontScale = DEFAULT_PRAYER_FONT_SCALE,
                                    prayerLabelFontScale = DEFAULT_PRAYER_FONT_SCALE,
                                    prayerTimeFontScale = DEFAULT_PRAYER_FONT_SCALE,
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("prayer_font_scale_reset"),
                        ) {
                            Text("Reset")
                        }
                    }
                }

                PrayerScaleSliderRow(
                    title = "Dates size",
                    value = clampPrayerFontScale(config.prayerDateFontScale),
                    onValueChange = { config = config.copy(prayerDateFontScale = clampPrayerFontScale(it)) },
                    testTag = "prayer_date_font_scale_slider",
                )
                PrayerScaleSliderRow(
                    title = "Prayer names size",
                    value = clampPrayerFontScale(config.prayerLabelFontScale),
                    onValueChange = { config = config.copy(prayerLabelFontScale = clampPrayerFontScale(it)) },
                    testTag = "prayer_label_font_scale_slider",
                )
                PrayerScaleSliderRow(
                    title = "Prayer times size",
                    value = clampPrayerFontScale(config.prayerTimeFontScale),
                    onValueChange = { config = config.copy(prayerTimeFontScale = clampPrayerFontScale(it)) },
                    testTag = "prayer_time_font_scale_slider",
                )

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
private fun PrayerScaleSliderRow(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    testTag: String,
) {
    val pct = (value * 100f).roundToInt()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = MIN_PRAYER_FONT_SCALE..MAX_PRAYER_FONT_SCALE,
            steps = 18,
            modifier = Modifier.testTag(testTag),
        )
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
    schedule: DailyPrayerSchedule,
    today: LocalDate,
    nextPrayer: PrayerName?,
    fontFamily: FontFamily,
    fontWeight: FontWeight,
    dateScale: Float,
    labelScale: Float,
    timeScale: Float,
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showMoon) {
                            Image(
                                bitmap = moonBitmap,
                                contentDescription = "Current moon phase",
                                modifier = Modifier.size((13f * dateScale.coerceAtMost(1.2f)).dp),
                            )
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(
                            text = gregorianDate,
                            color = dateColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = (12f * dateScale).coerceIn(9f, 18f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                val arabicHijriStyled = remember(hijriArabic, fontFamily, fontWeight) {
                    arabicWithWesternDigits(
                        text = hijriArabic,
                        arabicFont = PrayerArabicFontFamily,
                        digitFont = fontFamily,
                        digitWeight = fontWeight,
                    )
                }
                Text(
                    text = arabicHijriStyled,
                    color = dateColor,
                    fontSize = (18f * dateScale).coerceIn(11f, 30f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(
                        textDirection = TextDirection.Rtl,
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
                            text = prayer.displayArabicLabel(today),
                            color = if (active) accentColor else minorColor,
                            fontFamily = PrayerArabicFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = (13f * labelScale).coerceIn(8.5f, 22f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(
                                textDirection = TextDirection.Rtl,
                                fontSynthesis = FontSynthesis.None,
                            ),
                        )
                        Text(
                            text = previewTime24.format(schedule.timeFor(prayer)),
                            color = if (active) accentColor else textColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = (13f * timeScale).coerceIn(8.5f, 22f).sp,
                            maxLines = 1,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrayerClassicLivePreview(
    backgroundStyle: DigitalBackground,
    faceColor: Color,
    accentColor: Color,
    dateColor: Color,
    textColor: Color,
    minorColor: Color,
    showDate: Boolean,
    showMoon: Boolean,
    moonBitmap: androidx.compose.ui.graphics.ImageBitmap,
    hijriText: String,
    gregorianDate: String,
    schedule: DailyPrayerSchedule,
    today: LocalDate,
    nextPrayer: PrayerName?,
    fontFamily: FontFamily,
    fontWeight: FontWeight,
    dateScale: Float,
    labelScale: Float,
    timeScale: Float,
) {
    val containerColor by animateColorAsState(
        targetValue = if (backgroundStyle == DigitalBackground.FILLED) faceColor else Color.Transparent,
        label = "classicPreviewFaceColor",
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showMoon) {
                    Image(
                        bitmap = moonBitmap,
                        contentDescription = "Current moon phase",
                        modifier = Modifier.size((20f * dateScale.coerceAtMost(1.25f)).dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = hijriText,
                    color = dateColor,
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontSize = (15f * dateScale).coerceIn(11f, 22f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (showDate) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = gregorianDate,
                        color = dateColor.copy(alpha = 0.78f),
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontSize = (11.5f * dateScale).coerceIn(9f, 17f).sp,
                        maxLines = 1,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PrayerName.entries.forEach { prayer ->
                    val active = prayer == nextPrayer
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = prayer.displayLabel(today),
                            color = if (active) accentColor else minorColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = (12f * labelScale).coerceIn(9f, 18f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = previewTime24.format(schedule.timeFor(prayer)),
                            color = if (active) accentColor else textColor,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            fontSize = (15f * timeScale).coerceIn(11f, 22f).sp,
                            maxLines = 1,
                            style = TextStyle(fontFeatureSettings = "tnum"),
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
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "auto") {
            val isAuto = selectedArgb == null
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(null) }
                    .testTag("prayer_swatch_auto"),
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
        }

        items(WidgetColorSwatch.entries, key = { it.name }) { swatch ->
            val selected = selectedArgb == swatch.colorArgb
            val swatchColor = Color(swatch.colorArgb)
            val isLight = swatchColor.luminance() > 0.65f
            val borderWidth = if (selected) 2.5.dp else if (isLight) 1.dp else 0.dp
            val borderColor = when {
                selected -> MaterialTheme.colorScheme.onSurface
                isLight -> MaterialTheme.colorScheme.outlineVariant
                else -> Color.Transparent
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(swatch.colorArgb) }
                    .testTag("prayer_swatch_${swatch.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = borderWidth,
                            color = borderColor,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "${swatch.label} selected",
                            tint = if (isLight) Color(0xFF1F2937) else Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
