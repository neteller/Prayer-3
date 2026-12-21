package app.expressiveclock.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import app.expressiveclock.MainActivity
import app.expressiveclock.R
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.PrayerSettings
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.DigitalBackground
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.WidgetType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Second prayer widget: configurable 5×1 single-row strip with moon+Gregorian date pill, voweled
 * Aref Ruqaa Arabic Hijri calligraphy, solar prayer-day progress track, and customizable font
 * family, weight, and date/label/time font scales shared with [PrayerWidgetProvider].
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
            val portrait = renderOne(context, prayerSettings, config, colours, px(minW), px(maxH))
            val landscape = renderOne(context, prayerSettings, config, colours, px(maxW), px(minH))
            return RemoteViews(landscape, portrait)
        }

        private fun renderOne(
            context: Context,
            settings: PrayerSettings,
            config: WidgetConfig,
            colours: FaceRenderer.Colours,
            w: Int,
            h: Int,
        ): RemoteViews {
            val (bitmap, description) = PrayerWidgetArtwork.renderCompact(
                context = context,
                settings = settings,
                config = config,
                colours = colours,
                w = w,
                h = h,
            )

            val launchIntent = PendingIntent.getActivity(
                context,
                (Notifications.TAB_PRAYERS + "_compact").hashCode(),
                Intent(context, MainActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_PRAYERS),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            return RemoteViews(context.packageName, R.layout.widget_prayer_compact).apply {
                setViewVisibility(R.id.prayer_compact_content_fallback, View.GONE)
                setImageViewIcon(R.id.background_shape, bitmap.toIcon())
                setOnClickPendingIntent(R.id.prayer_compact_widget_root, launchIntent)
                setContentDescription(R.id.prayer_compact_widget_root, description)
            }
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
