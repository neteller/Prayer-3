package app.expressiveclock.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import app.expressiveclock.R
import app.expressiveclock.core.DailyPrayerSchedule
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.DigitalBackground
import app.expressiveclock.data.DigitalTypefaceWeight
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.clampPrayerFontScale
import app.expressiveclock.data.clampPrayerLabelScale
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-resolution renderer for the 5×1 Arabic prayer widget. Arabic text uses the bundled Adoody
 * font while non-Arabic text always uses the phone's default system font.
 */
internal object PrayerWidgetArtwork {
    private val timeFormat24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    fun accessibleDescription(
        hijriText: String,
        gregorianText: String,
        schedule: DailyPrayerSchedule,
        today: LocalDate,
        showDate: Boolean,
    ): String = buildString {
        append(hijriText)
        if (showDate) {
            append(", ")
            append(gregorianText)
        }
        PrayerName.entries.forEach { prayer ->
            append(", ")
            append(prayer.displayLabel(today))
            append(' ')
            append(timeFormat24.format(schedule.timeFor(prayer)))
        }
    }

    /** Creates a [TextPaint] using the phone's default system font and the requested weight. */
    fun createTextPaint(
        weight: DigitalTypefaceWeight,
        sizePx: Float,
        color: Int,
        tabularNumbers: Boolean = false,
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        this.color = color
        this.textSize = sizePx.coerceAtLeast(1f)
        if (tabularNumbers) {
            this.fontFeatureSettings = "tnum"
        }
        val bold = weight.weightInt >= 600
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, weight.weightInt, false)
        } else {
            Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    /** Renders the 5×1 Arabic calligraphic prayer widget. */
    fun renderCompact(
        context: Context,
        settings: PrayerSettings,
        config: WidgetConfig,
        colours: FaceRenderer.Colours,
        w: Int,
        h: Int,
    ): Pair<Bitmap, String> {
        val density = context.resources.displayMetrics.density
        val location = settings.resolvedLocation()
        val now = ZonedDateTime.now(location.zone())
        val today = now.toLocalDate()
        val schedule = MuslimWorldLeagueCalculator.calculate(today, location.latitude, location.longitude, location.zone())
        val nextPrayer = MuslimWorldLeagueCalculator.nextPrayer(now, location).takeIf { it.date == today }?.prayer
        val progress = MuslimWorldLeagueCalculator.dailyPrayerProgress(now, schedule)

        val hijriArabic = MuslimWorldLeagueCalculator.hijriDateArabicText(today, settings.hijriDayOffset)
        val gregorianText = MuslimWorldLeagueCalculator.gregorianDateText(today)
        val moonPhase = MuslimWorldLeagueCalculator.moonPhaseFraction(today, settings.hijriDayOffset)

        val accentColor = config.digitalHourColor?.toInt() ?: colours.accent
        val dateColor = config.digitalDateColor?.toInt() ?: colours.onFace

        val dateScale = clampPrayerFontScale(config.prayerDateFontScale)
        val labelScale = clampPrayerLabelScale(config.prayerLabelFontScale)
        val timeScale = clampPrayerFontScale(config.prayerTimeFontScale)

        val bmp = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawCompactBackground(canvas, config, colours, accentColor, w, h)

        val compact = w < 290 * density
        val tall = h >= 82 * density
        val padX = (if (compact) 8f else 10f) * density
        val padY = (if (tall) 4f else 2f) * density
        val innerW = (w - padX * 2f).coerceAtLeast(40f)
        val innerH = (h - padY * 2f).coerceAtLeast(32f)

        val horizonGap = (if (tall) 2.5f else 1.5f) * density
        val horizonH = (if (tall) 4f else 3f) * density
        val contentH = (innerH - horizonH - horizonGap * 2f).coerceAtLeast(24f)

        // Split vertical space dynamically according to the user's font scales so enlarging
        // either the dates or the prayer rows actually gives that row more room to grow.
        val topWeight = 0.85f * maxOf(dateScale, timeScale * 0.85f).coerceIn(0.65f, 1.60f)
        val bottomWeight = 1.15f * maxOf(labelScale, timeScale).coerceIn(0.65f, 2.50f)
        val topRowH = (contentH * (topWeight / (topWeight + bottomWeight)))
            .coerceIn(contentH * 0.20f, contentH * 0.56f)
        val bottomRowTop = padY + topRowH + horizonGap + horizonH + horizonGap
        val bottomRowH = (h - padY - bottomRowTop).coerceAtLeast(16f)

        // Left: moon + Gregorian date with year (no background pill)
        var hijriMaxW = innerW
        if (config.showDate) {
            val baseGregPx = (when {
                compact -> 11f
                tall -> 13.5f
                else -> 12f
            }) * density * timeScale
            val gregPaint = createTextPaint(
                weight = config.prayerWeight,
                sizePx = baseGregPx,
                color = dateColor,
            )
            val moonSize = if (config.showDayOfWeek) (min(topRowH * 0.56f, 15f * density * timeScale.coerceAtMost(1.25f))) else 0f
            val moonGap = if (config.showDayOfWeek) 5f * density else 0f
            val maxLeftW = innerW * 0.44f
            val maxGregTextW = (maxLeftW - moonSize - moonGap).coerceAtLeast(24f)
            fitTextWidth(gregPaint, gregorianText, maxGregTextW)

            val gregW = gregPaint.measureText(gregorianText)
            val leftW = (moonSize + moonGap + gregW).coerceAtMost(maxLeftW)
            val rowCy = padY + topRowH / 2f

            var cursorX = padX
            if (config.showDayOfWeek && moonSize >= 6f) {
                val moonBmp = MoonPhaseBitmap.render(
                    phaseFraction = moonPhase,
                    sizePx = moonSize.toInt().coerceAtLeast(12),
                    litColor = accentColor,
                    shadowColor = ColorUtils.setAlphaComponent(dateColor, 44),
                    rimColor = ColorUtils.setAlphaComponent(accentColor, 140),
                )
                canvas.drawBitmap(moonBmp, cursorX, rowCy - moonBmp.height / 2f, null)
                cursorX += moonBmp.width + moonGap
            }
            drawCenteredBaselineText(canvas, gregorianText, cursorX, rowCy, gregPaint, alignCenter = false)
            hijriMaxW = (innerW - leftW - 6f * density).coerceAtLeast(innerW * 0.42f)
        }

        // Right: crisp native-resolution Arabic Hijri date (drawn directly onto the main canvas
        // to avoid intermediate bitmap resampling or shadow blur on fine strokes and harakat)
        drawCrispArabicHijri(
            context = context,
            canvas = canvas,
            text = hijriArabic,
            color = dateColor,
            digitWeight = config.prayerWeight,
            rightX = (w - padX).roundToInt().toFloat(),
            centerY = padY + topRowH / 2f,
            maxWidthPx = hijriMaxW,
            maxHeightPx = topRowH * 1.04f,
            dateScale = dateScale,
        )

        // Horizon solar progress track
        drawHorizonTrack(
            canvas = canvas,
            colours = colours,
            accentColor = accentColor,
            progress = progress,
            left = padX,
            right = w - padX,
            cy = padY + topRowH + horizonGap + horizonH / 2f,
            trackH = horizonH,
        )

        // Bottom 5 prayer columns (Arabic prayer names in Adoody + 24h times in default system font)
        val baseLabelPx = (when {
            compact -> 9.5f
            tall -> 12f
            else -> 10.5f
        }) * density * labelScale
        val baseTimePx = (when {
            compact -> 10f
            tall -> 13f
            else -> 11f
        }) * density * timeScale

        drawPrayerColumns(
            context = context,
            canvas = canvas,
            config = config,
            schedule = schedule,
            today = today,
            nextPrayer = nextPrayer,
            accentColor = accentColor,
            labelColor = dateColor,
            timeColor = dateColor,
            left = padX,
            top = bottomRowTop,
            width = innerW,
            height = bottomRowH,
            baseLabelPx = baseLabelPx,
            baseTimePx = baseTimePx,
            density = density,
            highlightPill = true,
            useArabicLabels = true,
        )

        return bmp to accessibleDescription(hijriArabic, gregorianText, schedule, today, config.showDate)
    }

    private fun drawPrayerColumns(
        context: Context,
        canvas: Canvas,
        config: WidgetConfig,
        schedule: DailyPrayerSchedule,
        today: LocalDate,
        nextPrayer: PrayerName?,
        accentColor: Int,
        labelColor: Int,
        timeColor: Int,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        baseLabelPx: Float,
        baseTimePx: Float,
        density: Float,
        highlightPill: Boolean,
        useArabicLabels: Boolean = false,
    ) {
        val prayers = PrayerName.entries.reversed()
        val colW = width / prayers.size
        val textMaxW = (colW - 3f * density).coerceAtLeast(18f)

        fun createLabelPaint(sizePx: Float, color: Int): TextPaint = if (useArabicLabels) {
            createArabicTextPaint(context, sizePx, color)
        } else {
            createTextPaint(config.prayerWeight, sizePx, color)
        }
        fun labelFor(prayer: PrayerName): String =
            if (useArabicLabels) prayer.displayArabicLabel(today) else prayer.displayLabel(today)

        // Compute one uniform fitted label size and one uniform fitted time size across all 5 columns
        val probeLabelPaint = createLabelPaint(baseLabelPx, labelColor)
        val probeTimePaint = createTextPaint(config.prayerWeight, baseTimePx, timeColor, tabularNumbers = true)

        var fittedLabelPx = baseLabelPx
        var fittedTimePx = baseTimePx
        prayers.forEach { prayer ->
            val lbl = labelFor(prayer)
            val lw = probeLabelPaint.measureText(lbl)
            if (lw > textMaxW && lw > 0f) {
                fittedLabelPx = min(fittedLabelPx, baseLabelPx * (textMaxW / lw))
            }
            val tm = timeFormat24.format(schedule.timeFor(prayer))
            val tw = probeTimePaint.measureText(tm)
            if (tw > textMaxW && tw > 0f) {
                fittedTimePx = min(fittedTimePx, baseTimePx * (textMaxW / tw))
            }
        }

        // Also fit vertically inside the available column height using tight ink bounds
        probeLabelPaint.textSize = fittedLabelPx
        probeTimePaint.textSize = fittedTimePx
        val gap = (height * 0.04f).coerceIn(0.5f * density, 3f * density)
        val totalTextH = textHeight(probeLabelPaint) + gap + textHeight(probeTimePaint)
        val maxContentH = (height - (if (highlightPill) 1.5f else 1f) * density).coerceAtLeast(12f)
        if (totalTextH > maxContentH && totalTextH > 0f) {
            val vScale = maxContentH / totalTextH
            fittedLabelPx *= vScale
            fittedTimePx *= vScale
        }

        val labelPaint = createLabelPaint(fittedLabelPx, labelColor)
        val timePaint = createTextPaint(config.prayerWeight, fittedTimePx, timeColor, tabularNumbers = true)
        val labelH = textHeight(labelPaint)
        val timeH = textHeight(timePaint)
        val blockH = labelH + gap + timeH
        val blockTop = top + (height - blockH) / 2f
        val labelCy = blockTop + labelH / 2f
        val timeCy = blockTop + labelH + gap + timeH / 2f

        prayers.forEachIndexed { index, prayer ->
            val isNext = prayer == nextPrayer
            val colLeft = left + colW * index
            val cx = colLeft + colW / 2f

            if (isNext && highlightPill) {
                val pillRect = RectF(
                    colLeft + 1.5f * density,
                    top,
                    colLeft + colW - 1.5f * density,
                    top + height,
                )
                val pillR = min(pillRect.height() * 0.34f, 10f * density)
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(accentColor, 36)
                    style = Paint.Style.FILL
                }
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = ColorUtils.setAlphaComponent(accentColor, 78)
                    style = Paint.Style.STROKE
                    strokeWidth = 1f * density
                }
                canvas.drawRoundRect(pillRect, pillR, pillR, fill)
                canvas.drawRoundRect(pillRect, pillR, pillR, stroke)
            }

            labelPaint.color = labelColor
            timePaint.color = timeColor

            drawCenteredBaselineText(canvas, labelFor(prayer), cx, labelCy, labelPaint, alignCenter = true)
            drawCenteredBaselineText(canvas, timeFormat24.format(schedule.timeFor(prayer)), cx, timeCy, timePaint, alignCenter = true)
        }
    }

    private fun createArabicTextPaint(context: Context, sizePx: Float, color: Int): TextPaint {
        val typeface = ResourcesCompat.getFont(context, R.font.adoody)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa_bold)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa)
            ?: Typeface.DEFAULT
        return TextPaint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        ).apply {
            this.typeface = typeface
            this.color = color
            this.textSize = sizePx.coerceAtLeast(1f)
            this.isFakeBoldText = false
        }
    }

    private fun fitTextWidth(paint: TextPaint, text: String, maxWidth: Float) {
        val measured = paint.measureText(text)
        if (measured > maxWidth && measured > 0f) {
            paint.textSize = (paint.textSize * (maxWidth / measured)).coerceAtLeast(1f)
        }
    }

    private fun textHeight(paint: Paint): Float {
        val fm = paint.fontMetrics
        return (fm.descent - fm.ascent).coerceAtLeast(1f)
    }

    private fun drawCenteredBaselineText(
        canvas: Canvas,
        text: String,
        x: Float,
        centerY: Float,
        paint: Paint,
        alignCenter: Boolean,
    ) {
        paint.textAlign = if (alignCenter) Paint.Align.CENTER else Paint.Align.LEFT
        val fm = paint.fontMetrics
        val baseline = centerY - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, x, baseline, paint)
    }

    private fun drawCrispArabicHijri(
        context: Context,
        canvas: Canvas,
        text: String,
        color: Int,
        digitWeight: DigitalTypefaceWeight,
        rightX: Float,
        centerY: Float,
        maxWidthPx: Float,
        maxHeightPx: Float,
        dateScale: Float,
    ) {
        val arabicTypeface = ResourcesCompat.getFont(context, R.font.adoody)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa_bold)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa)
            ?: Typeface.DEFAULT
        val digitProbe = createTextPaint(digitWeight, 32f, color, tabularNumbers = true)

        // Apply the Latin font strictly to ASCII digit runs because adoody.ttf draws
        // U+0030..U+0039 using Arabic-Indic glyph shapes.
        val spanned = withWesternDigitFont(text, digitProbe)

        val paint = TextPaint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        ).apply {
            this.typeface = arabicTypeface
            this.color = color
            this.isFakeBoldText = false
        }

        val availW = maxWidthPx.coerceAtLeast(48f)
        val availH = maxHeightPx.coerceAtLeast(24f)
        var sizePx = (availH * 0.56f * dateScale.coerceIn(0.65f, 1.60f)).coerceAtLeast(1f)
        paint.textSize = sizePx

        val measuredW = Layout.getDesiredWidth(spanned, paint).coerceAtLeast(1f)
        if (measuredW > availW) {
            sizePx *= availW / measuredW
            paint.textSize = sizePx
        }
        val fm = paint.fontMetrics
        val measuredH = (fm.descent - fm.ascent).coerceAtLeast(1f)
        if (measuredH > availH) {
            sizePx *= availH / measuredH
            paint.textSize = sizePx
        }

        val layoutW = ceil(Layout.getDesiredWidth(spanned, paint) + 4f).toInt().coerceIn(24, availW.toInt().coerceAtLeast(24))
        val layout = StaticLayout.Builder
            .obtain(spanned, 0, spanned.length, paint, layoutW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setIncludePad(false)
            .setMaxLines(1)
            .build()

        val drawX = (rightX - layout.width).roundToInt().toFloat()
        val drawY = (centerY - layout.height / 2f).roundToInt().toFloat()
        canvas.save()
        canvas.translate(drawX, drawY)
        layout.draw(canvas)
        canvas.restore()
    }

    internal fun withWesternDigitFont(text: String, digitTemplate: TextPaint): CharSequence {
        if (text.none { it in '0'..'9' }) return text
        val spanned = SpannableString(text)
        val digitTypeface = digitTemplate.typeface
        val digitVariations = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            digitTemplate.fontVariationSettings
        } else {
            null
        }
        var i = 0
        while (i < text.length) {
            if (text[i] in '0'..'9') {
                val start = i
                while (i < text.length && text[i] in '0'..'9') i++
                spanned.setSpan(
                    object : MetricAffectingSpan() {
                        private fun apply(tp: TextPaint) {
                            tp.typeface = digitTypeface
                            tp.textSize *= 0.86f
                            tp.fontFeatureSettings = "tnum"
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && digitVariations != null) {
                                tp.fontVariationSettings = digitVariations
                            }
                            tp.isFakeBoldText = false
                        }
                        override fun updateDrawState(tp: TextPaint) = apply(tp)
                        override fun updateMeasureState(tp: TextPaint) = apply(tp)
                    },
                    start,
                    i,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            } else {
                i++
            }
        }
        return spanned
    }

    private fun drawCompactBackground(
        canvas: Canvas,
        config: WidgetConfig,
        colours: FaceRenderer.Colours,
        accentColor: Int,
        w: Int,
        h: Int,
    ) {
        if (config.digitalBackground == DigitalBackground.NONE) return
        val rx = w.coerceAtMost(h) * 0.28f
        val rect = RectF(3f, 3f, w - 3f, h - 3f)
        val clipPath = Path().apply { addRoundRect(rect, rx, rx, Path.Direction.CW) }

        if (config.digitalBackground == DigitalBackground.FILLED) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withBackgroundOpacity(colours.face, config.backgroundOpacity)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, rx, rx, fillPaint)

            canvas.save()
            canvas.clipPath(clipPath)

            val rightGlowRadius = (w * 0.42f).coerceAtLeast(1f)
            canvas.drawCircle(
                w * 0.78f,
                h * 0.28f,
                rightGlowRadius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.78f,
                        h * 0.28f,
                        rightGlowRadius,
                        intArrayOf(
                            ColorUtils.setAlphaComponent(accentColor, 38),
                            ColorUtils.setAlphaComponent(accentColor, 10),
                            0x00000000,
                        ),
                        floatArrayOf(0f, 0.52f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )

            val leftGlowRadius = (w * 0.28f).coerceAtLeast(1f)
            canvas.drawCircle(
                w * 0.14f,
                h * 0.24f,
                leftGlowRadius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.14f,
                        h * 0.24f,
                        leftGlowRadius,
                        intArrayOf(
                            ColorUtils.setAlphaComponent(colours.minuteHand, 26),
                            0x00000000,
                        ),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )

            drawRubElHizbWatermark(
                canvas = canvas,
                cx = w * 0.88f,
                cy = h * 0.36f,
                halfSize = h * 0.42f,
                color = ColorUtils.setAlphaComponent(accentColor, 24),
                strokeWidth = (h * 0.022f).coerceAtLeast(1.5f),
            )
            canvas.restore()

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(colours.outline, 105)
                style = Paint.Style.STROKE
                strokeWidth = (w.coerceAtMost(h) * 0.015f).coerceIn(1.2f, 2.4f)
            }
            canvas.drawRoundRect(rect, rx, rx, borderPaint)
        } else if (config.digitalBackground == DigitalBackground.OUTLINED) {
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.STROKE
                strokeWidth = (w.coerceAtMost(h) * 0.04f).coerceAtLeast(3f)
            }
            canvas.drawRoundRect(rect, rx, rx, strokePaint)
        }
    }

    private fun drawRubElHizbWatermark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        halfSize: Float,
        color: Int,
        strokeWidth: Float,
    ) {
        if (halfSize <= 4f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        val box = RectF(-halfSize, -halfSize, halfSize, halfSize)
        val corner = halfSize * 0.16f
        canvas.save()
        canvas.translate(cx, cy)
        canvas.drawRoundRect(box, corner, corner, paint)
        canvas.rotate(45f)
        canvas.drawRoundRect(box, corner, corner, paint)
        canvas.restore()
    }

    private fun drawHorizonTrack(
        canvas: Canvas,
        colours: FaceRenderer.Colours,
        accentColor: Int,
        progress: Float,
        left: Float,
        right: Float,
        cy: Float,
        trackH: Float,
    ) {
        val padX = trackH / 2f
        val startX = left + padX
        val endX = (right - padX).coerceAtLeast(startX + 1f)
        val span = endX - startX
        val trackThickness = (trackH * 0.30f).coerceIn(2f, 4f)

        canvas.drawLine(
            startX,
            cy,
            endX,
            cy,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(colours.outline, 95)
                style = Paint.Style.STROKE
                strokeWidth = trackThickness
                strokeCap = Paint.Cap.ROUND
            },
        )

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(colours.minor, 115)
            style = Paint.Style.FILL
        }
        val tickRadius = (trackH * 0.20f).coerceIn(1.5f, 3f)
        for (anchor in floatArrayOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f)) {
            canvas.drawCircle(startX + span * anchor, cy, tickRadius, tickPaint)
        }

        val dotX = endX - span * progress.coerceIn(0f, 1f)
        if (dotX < endX - 1f) {
            canvas.drawLine(
                endX,
                cy,
                dotX,
                cy,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        endX,
                        cy,
                        dotX,
                        cy,
                        ColorUtils.setAlphaComponent(colours.minuteHand, 180),
                        accentColor,
                        Shader.TileMode.CLAMP,
                    )
                    style = Paint.Style.STROKE
                    strokeWidth = trackThickness * 1.15f
                    strokeCap = Paint.Cap.ROUND
                },
            )
        }

        canvas.drawCircle(
            dotX,
            cy,
            (trackH * 0.52f).coerceAtLeast(3f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(accentColor, 82)
                style = Paint.Style.FILL
            },
        )
        canvas.drawCircle(
            dotX,
            cy,
            (trackH * 0.30f).coerceAtLeast(2f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.FILL
            },
        )
    }
}
