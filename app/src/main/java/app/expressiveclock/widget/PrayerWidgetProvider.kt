package app.expressiveclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import app.expressiveclock.MainActivity
import app.expressiveclock.R
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.data.ClockSettings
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

class PrayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        background(context) { store ->
            updateIds(context, manager, ids, store)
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
        private val timeFormat12 = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH)

        fun component(context: Context) = ComponentName(context, PrayerWidgetProvider::class.java)

        fun refreshAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(component(app))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.Default).launch {
                updateIds(app, manager, ids, ClockStore(app))
            }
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
            val widgetConfig = WidgetConfig(
                type = WidgetType.DIGITAL,
                digitalBackground = DigitalBackground.FILLED,
            )
            val colours = WidgetColours.resolve(context, widgetConfig, appSettings)
            val use24Hour = when (appSettings.alarms.hourFormat) {
                HourFormat.H24 -> true
                HourFormat.H12 -> false
                HourFormat.SYSTEM -> DateFormat.is24HourFormat(context)
            }

            ids.forEach { widgetId ->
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
            prayerSettings: app.expressiveclock.core.PrayerSettings,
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

            val minW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280)
            val maxW = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, minW)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 84)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, minH)
            val portrait = renderOne(context, prayerSettings, config, colours, use24Hour, px(minW), px(maxH))
            val landscape = renderOne(context, prayerSettings, config, colours, use24Hour, px(maxW), px(minH))
            return RemoteViews(landscape, portrait)
        }

        private fun renderOne(
            context: Context,
            settings: app.expressiveclock.core.PrayerSettings,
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
            val hijri = MuslimWorldLeagueCalculator.hijriDateText(today, settings.hijriDayOffset)
            val gregorian = MuslimWorldLeagueCalculator.gregorianDateText(today)
            val moonPhase = MuslimWorldLeagueCalculator.moonPhaseFraction(today, settings.hijriDayOffset)
            val moonBitmap = MoonPhaseBitmap.render(
                phaseFraction = moonPhase,
                sizePx = 96,
                litColor = colours.onFace,
                shadowColor = ColorUtils.setAlphaComponent(colours.onFace, 40),
                rimColor = colours.outline,
            )

            val launchIntent = PendingIntent.getActivity(
                context,
                Notifications.TAB_PRAYERS.hashCode(),
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_PRAYERS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val views = RemoteViews(context.packageName, R.layout.widget_prayer_times)
            views.setImageViewIcon(R.id.background_shape, backgroundBitmap(config, colours, w, h).toIcon())
            views.setOnClickPendingIntent(R.id.prayer_widget_root, launchIntent)
            views.setImageViewIcon(R.id.prayer_moon_phase, moonBitmap.toIcon())
            views.setTextViewText(R.id.prayer_hijri_date, hijri)
            views.setTextColor(R.id.prayer_hijri_date, colours.onFace)
            views.setTextViewText(R.id.prayer_gregorian_date, gregorian)
            views.setTextColor(R.id.prayer_gregorian_date, colours.minor)

            val density = context.resources.displayMetrics.density
            val compact = w < 260 * density
            val headerSizePx = (if (compact) 13f else 15f) * density
            val gregorianSizePx = (if (compact) 10f else 11.5f) * density
            val labelSizePx = (if (compact) 10.5f else 12f) * density
            val timeSizePx = (if (compact) 13f else 15f) * density
            views.setTextViewTextSize(R.id.prayer_hijri_date, TypedValue.COMPLEX_UNIT_PX, headerSizePx)
            views.setTextViewTextSize(R.id.prayer_gregorian_date, TypedValue.COMPLEX_UNIT_PX, gregorianSizePx)

            val formatter = if (use24Hour) timeFormat24 else timeFormat12
            val mapping = listOf(
                Triple(PrayerName.FAJR, R.id.prayer_label_fajr, R.id.prayer_time_fajr),
                Triple(PrayerName.DHUHR, R.id.prayer_label_dhuhr, R.id.prayer_time_dhuhr),
                Triple(PrayerName.ASR, R.id.prayer_label_asr, R.id.prayer_time_asr),
                Triple(PrayerName.MAGHRIB, R.id.prayer_label_maghrib, R.id.prayer_time_maghrib),
                Triple(PrayerName.ISHA, R.id.prayer_label_isha, R.id.prayer_time_isha),
            )
            mapping.forEach { (prayer, labelId, timeId) ->
                val isNext = prayer == nextPrayer
                views.setTextViewText(labelId, prayer.displayLabel(today))
                views.setTextColor(labelId, if (isNext) colours.accent else colours.minor)
                views.setTextViewTextSize(labelId, TypedValue.COMPLEX_UNIT_PX, labelSizePx)
                views.setTextViewText(timeId, formatter.format(schedule.timeFor(prayer)))
                views.setTextColor(timeId, if (isNext) colours.accent else colours.onFace)
                views.setTextViewTextSize(timeId, TypedValue.COMPLEX_UNIT_PX, timeSizePx)
            }
            return views
        }

        private fun backgroundBitmap(
            config: WidgetConfig,
            colours: FaceRenderer.Colours,
            w: Int,
            h: Int,
        ): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            if (config.digitalBackground != DigitalBackground.NONE) {
                val rx = w.coerceAtMost(h) * 0.22f
                val rect = RectF(4f, 4f, w - 4f, h - 4f)
                if (config.digitalBackground == DigitalBackground.FILLED) {
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = withBackgroundOpacity(colours.face, config.backgroundOpacity)
                        style = Paint.Style.FILL
                    }
                    canvas.drawRoundRect(rect, rx, rx, fillPaint)
                } else if (config.digitalBackground == DigitalBackground.OUTLINED) {
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = colours.outline
                        style = Paint.Style.STROKE
                        strokeWidth = (w.coerceAtMost(h) * 0.03f).coerceAtLeast(3f)
                    }
                    canvas.drawRoundRect(rect, rx, rx, strokePaint)
                }
            }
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
