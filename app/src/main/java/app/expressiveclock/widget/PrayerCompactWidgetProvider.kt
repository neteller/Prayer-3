package app.expressiveclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import app.expressiveclock.MainActivity
import app.expressiveclock.R
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.DigitalBackground
import app.expressiveclock.data.HourFormat
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.WidgetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Second prayer widget: configurable 5x1 single-row strip matching existing widget settings &
 * themes while pairing a moon+Gregorian date pill ("Dec 20, 2026"), enlarged voweled Aref Ruqaa
 * Arabic Hijri calligraphy, an Islamic 8-pointed geometric watermark, a solar prayer-day progress
 * track, and enlarged prayer names and times underneath.
 */
class PrayerCompactWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        background(context) { store ->
            updateIds(context, manager, ids, store)
            store.sweepWidgetConfigs(ClockWidgetProvider.allPlacedWidgetIds(context))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        background(context) { store ->
            updateIds(context, manager, intArrayOf(appWidgetId), store)
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        background(context) { it.deleteWidgetConfigs(ids) }
    }

    override fun onRestored(context: Context, oldIds: IntArray, newIds: IntArray) {
        background(context) { store ->
            store.remapWidgetConfigs(oldIds, newIds)
            val manager = AppWidgetManager.getInstance(context)
            updateIds(context, manager, newIds, store)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> background(context) { store ->
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(component(context))
                updateIds(context, manager, ids, store)
            }
        }
    }

    private fun background(context: Context, work: suspend (ClockStore) -> Unit) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                work(ClockStore(app))
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val timeFormat24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

        fun component(context: Context) = ComponentName(context, PrayerCompactWidgetProvider::class.java)

        fun placedIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(component(context))

        fun refreshAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(component(app))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.Default).launch {
                updateIds(app, manager, ids, ClockStore(app))
            }
        }

        suspend fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int,
            store: ClockStore,
        ) {
            updateIds(context, manager, intArrayOf(widgetId), store)
        }

        private suspend fun updateIds(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            store: ClockStore,
        ) {
            if (ids.isEmpty()) return
            val prayerSettings = store.prayerSettingsNow()
            val appSettings = store.settingsNow()
            val use24Hour = when (appSettings.alarms.hourFormat) {
                HourFormat.H24 -> true
                HourFormat.H12 -> false
                HourFormat.SYSTEM -> DateFormat.is24HourFormat(context)
            }

            ids.forEach { widgetId ->
                val widgetConfig = store.widgetConfigNow(widgetId) ?: WidgetConfig(
                    type = WidgetType.DIGITAL,
                    digitalBackground = DigitalBackground.FILLED,
                )
                val colours = WidgetColours.resolve(context, widgetConfig, appSettings)
                val options = manager.getAppWidgetOptions(widgetId)
                val views = buildViews(
                    context = context,
                    prayerSettings = prayerSettings,
                    config = widgetConfig,
                    colours = colours,
                    use24Hour = use24Hour,
                    options = options,
                )
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun buildViews(
            context: Context,
            prayerSettings: PrayerSettings,
            config: WidgetConfig,
            colours: FaceRenderer.Colours,
            use24Hour: Boolean,
            options: Bundle,
        ): RemoteViews {
            val density = context.resources.displayMetrics.density
            fun px(dp: Int) = (dp * density).roundToInt().coerceAtLeast(1)

            val sizes: List<SizeF> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    ?.takeIf { it.isNotEmpty() }
                    ?: emptyList()
            } else {
                emptyList()
            }

            if (sizes.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val map = sizes.associateWith { size ->
                    renderOne(
                        context = context,
                        settings = prayerSettings,
                        config = config,
                        colours = colours,
                        use24Hour = use24Hour,
                        w = px(size.width.roundToInt()),
                        h = px(size.height.roundToInt()),
                    )
                }
                return RemoteViews(map)
            }

            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 64)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH)
            val portrait = renderOne(context, prayerSettings, config, colours, use24Hour, px(minW), px(maxH))
            val landscape = renderOne(context, prayerSettings, config, colours, use24Hour, px(maxW), px(minH))
            return RemoteViews(landscape, portrait)
        }

        private fun renderOne(
            context: Context,
            settings: PrayerSettings,
            config: WidgetConfig,
            colours: FaceRenderer.Colours,
            use24Hour: Boolean,
            w: Int,
            h: Int,
        ): RemoteViews {
            val location = settings.resolvedLocation()
            val now = ZonedDateTime.now(location.zone())
            val today = now.toLocalDate()
            val schedule = MuslimWorldLeagueCalculator.calculate(
                date = today,
                latitude = location.latitude,
                longitude = location.longitude,
                zone = location.zone(),
            )
            val nextPrayer = MuslimWorldLeagueCalculator.nextPrayer(now, location)
                .takeIf { it.date == today }?.prayer
            val progress = MuslimWorldLeagueCalculator.dailyPrayerProgress(now, schedule)

            val hijriArabic = MuslimWorldLeagueCalculator.hijriDateArabicText(today, settings.hijriDayOffset)
            // Always show the Gregorian year (e.g. "Dec 20, 2026") unless the user hides the date badge.
            val gregorianText = MuslimWorldLeagueCalculator.gregorianDateText(today)
            val moonPhase = MuslimWorldLeagueCalculator.moonPhaseFraction(today, settings.hijriDayOffset)

            val accentColor = config.digitalHourColor?.toInt() ?: colours.accent
            val dateColor = config.digitalDateColor?.toInt() ?: colours.onFace
            val textColor = config.digitalMinuteColor?.toInt() ?: colours.onFace
            val minorColor = colours.minor

            val density = context.resources.displayMetrics.density
            val compact = w < 290 * density
            val tall = h >= 82 * density

            val hijriReservedW = if (config.showDate) (if (compact) 114 else 128) else 12
            val hijriMaxW = (w - (hijriReservedW * density).roundToInt()).coerceAtLeast((136 * density).roundToInt())
            val hijriH = ((if (tall) 30 else 26) * density).roundToInt().coerceAtLeast(32)
            val hijriBitmap = CalligraphicHijriBitmap.render(
                context = context,
                text = hijriArabic,
                textColor = dateColor,
                shadowColor = ColorUtils.setAlphaComponent(accentColor, 90),
                maxWidthPx = hijriMaxW,
                heightPx = hijriH,
            )

            val moonBitmap = MoonPhaseBitmap.render(
                phaseFraction = moonPhase,
                sizePx = (14 * density).roundToInt().coerceAtLeast(18),
                litColor = accentColor,
                shadowColor = ColorUtils.setAlphaComponent(textColor, 44),
                rimColor = ColorUtils.setAlphaComponent(accentColor, 140),
            )

            val horizonW = (w - (20 * density).roundToInt()).coerceAtLeast(120)
            val horizonH = (5 * density).roundToInt().coerceAtLeast(7)
            val horizonBitmap = horizonBitmap(colours, accentColor, progress, horizonW, horizonH)

            val launchIntent = PendingIntent.getActivity(
                context,
                (Notifications.TAB_PRAYERS + "_compact").hashCode(),
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_PRAYERS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val views = RemoteViews(context.packageName, R.layout.widget_prayer_compact)
            views.setImageViewIcon(R.id.background_shape, backgroundBitmap(config, colours, accentColor, w, h).toIcon())
            views.setOnClickPendingIntent(R.id.prayer_compact_widget_root, launchIntent)

            views.setViewVisibility(R.id.prayer_compact_date_pill, if (config.showDate) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.prayer_compact_moon_phase, if (config.showDayOfWeek) View.VISIBLE else View.GONE)
            views.setImageViewIcon(R.id.prayer_compact_moon_phase, moonBitmap.toIcon())
            views.setTextViewText(R.id.prayer_compact_gregorian_date, gregorianText)
            views.setTextColor(R.id.prayer_compact_gregorian_date, dateColor)
            views.setTextViewTextSize(
                R.id.prayer_compact_gregorian_date,
                TypedValue.COMPLEX_UNIT_PX,
                (when {
                    compact -> 11f
                    tall -> 13.5f
                    else -> 12f
                }) * density,
            )

            views.setImageViewIcon(R.id.prayer_compact_hijri_image, hijriBitmap.toIcon())
            views.setContentDescription(R.id.prayer_compact_hijri_image, hijriArabic)
            views.setImageViewIcon(R.id.prayer_compact_horizon, horizonBitmap.toIcon())

            val labelSizePx = (when {
                compact -> 10.5f
                tall -> 12.5f
                else -> 11.5f
            }) * density
            val timeSizePx = (when {
                compact -> 13f
                tall -> 15.5f
                else -> 14f
            }) * density
            val formatter = timeFormat24
            val mapping = listOf(
                ColumnSlot(PrayerName.FAJR, R.id.prayer_compact_col_fajr, R.id.prayer_compact_label_fajr, R.id.prayer_compact_time_fajr),
                ColumnSlot(PrayerName.DHUHR, R.id.prayer_compact_col_dhuhr, R.id.prayer_compact_label_dhuhr, R.id.prayer_compact_time_dhuhr),
                ColumnSlot(PrayerName.ASR, R.id.prayer_compact_col_asr, R.id.prayer_compact_label_asr, R.id.prayer_compact_time_asr),
                ColumnSlot(PrayerName.MAGHRIB, R.id.prayer_compact_col_maghrib, R.id.prayer_compact_label_maghrib, R.id.prayer_compact_time_maghrib),
                ColumnSlot(PrayerName.ISHA, R.id.prayer_compact_col_isha, R.id.prayer_compact_label_isha, R.id.prayer_compact_time_isha),
            )
            mapping.forEach { slot ->
                val isNext = slot.prayer == nextPrayer
                views.setInt(
                    slot.colId,
                    "setBackgroundResource",
                    if (isNext) R.drawable.widget_prayer_active_col else 0,
                )
                views.setTextViewText(slot.labelId, slot.prayer.displayLabel(today))
                views.setTextColor(slot.labelId, if (isNext) accentColor else minorColor)
                views.setTextViewTextSize(slot.labelId, TypedValue.COMPLEX_UNIT_PX, labelSizePx)
                views.setTextViewText(slot.timeId, formatter.format(schedule.timeFor(slot.prayer)))
                views.setTextColor(slot.timeId, if (isNext) accentColor else textColor)
                views.setTextViewTextSize(slot.timeId, TypedValue.COMPLEX_UNIT_PX, timeSizePx)
            }
            return views
        }

        private data class ColumnSlot(
            val prayer: PrayerName,
            val colId: Int,
            val labelId: Int,
            val timeId: Int,
        )

        private fun backgroundBitmap(
            config: WidgetConfig,
            colours: FaceRenderer.Colours,
            accentColor: Int,
            w: Int,
            h: Int,
        ): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            if (config.digitalBackground == DigitalBackground.NONE) return bmp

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

                // Ambient radial glow behind the Arabic calligraphy (right) and moon pill (left).
                val rightGlowRadius = (w * 0.42f).coerceAtLeast(1f)
                val rightGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
                }
                canvas.drawCircle(w * 0.78f, h * 0.28f, rightGlowRadius, rightGlow)

                val leftGlowRadius = (w * 0.28f).coerceAtLeast(1f)
                val leftGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
                }
                canvas.drawCircle(w * 0.14f, h * 0.24f, leftGlowRadius, leftGlow)

                // Subtle 8-pointed Rub el Hizb Islamic geometric star watermark on the right edge.
                drawRubElHizbWatermark(
                    canvas = canvas,
                    cx = w * 0.88f,
                    cy = h * 0.36f,
                    halfSize = h * 0.42f,
                    color = ColorUtils.setAlphaComponent(accentColor, 24),
                    strokeWidth = (h * 0.022f).coerceAtLeast(1.5f),
                )

                canvas.restore()

                // Delicate inner hairline frame matching Material 3 tonal cards.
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
            return bmp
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

        private fun horizonBitmap(
            colours: FaceRenderer.Colours,
            accentColor: Int,
            progress: Float,
            w: Int,
            h: Int,
        ): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val cy = h / 2f
            val padX = h / 2f
            val startX = padX
            val endX = (w - padX).coerceAtLeast(startX + 1f)
            val span = endX - startX
            val trackThickness = (h * 0.28f).coerceIn(2f, 4f)

            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(colours.outline, 95)
                style = Paint.Style.STROKE
                strokeWidth = trackThickness
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(startX, cy, endX, cy, trackPaint)

            // Five column anchor ticks matching Fajr, Dhuhr, Asr, Maghrib, Isha.
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(colours.minor, 115)
                style = Paint.Style.FILL
            }
            val tickRadius = (h * 0.18f).coerceIn(1.5f, 3f)
            for (anchor in floatArrayOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f)) {
                canvas.drawCircle(startX + span * anchor, cy, tickRadius, tickPaint)
            }

            val clamped = progress.coerceIn(0f, 1f)
            val dotX = startX + span * clamped
            if (dotX > startX + 1f) {
                val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        startX,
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
                }
                canvas.drawLine(startX, cy, dotX, cy, activePaint)
            }

            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(accentColor, 82)
                style = Paint.Style.FILL
            }
            canvas.drawCircle(dotX, cy, (h * 0.50f).coerceAtLeast(3f), haloPaint)

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.FILL
            }
            canvas.drawCircle(dotX, cy, (h * 0.30f).coerceAtLeast(2f), dotPaint)

            return bmp
        }

        private fun Bitmap.toIcon(): Icon {
            val out = ByteArrayOutputStream(32 * 1024)
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            compress(format, 100, out)
            val bytes = out.toByteArray()
            return Icon.createWithData(bytes, 0, bytes.size)
        }
    }
}
