package app.expressiveclock.prayer

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.expressiveclock.alarm.AlarmService
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.PrayerName
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.SILENT
import app.expressiveclock.widget.PrayerCompactWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

class PrayerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Notifications.ensureChannels(app)
                val store = ClockStore(app)
                when (intent.action) {
                    PrayerScheduler.ACTION_PRAYER_TIME -> {
                        val prayer = parsePrayer(intent.getStringExtra(PrayerScheduler.EXTRA_PRAYER_NAME)) ?: return@launch
                        handlePrayerTime(app, store, prayer)
                    }
                    PrayerScheduler.ACTION_PRAYER_PRE_ALERT -> {
                        val prayer = parsePrayer(intent.getStringExtra(PrayerScheduler.EXTRA_PRAYER_NAME)) ?: return@launch
                        val preMin = intent.getIntExtra(PrayerScheduler.EXTRA_PRE_MINUTES, 10)
                        handlePreAlert(app, store, prayer, preMin)
                    }
                    PrayerScheduler.ACTION_DUHA_TIME -> handleDuhaTime(app, store)
                    PrayerScheduler.ACTION_DUHA_PRE_ALERT -> {
                        val preMin = intent.getIntExtra(PrayerScheduler.EXTRA_PRE_MINUTES, 10)
                        handleDuhaPreAlert(app, store, preMin)
                    }
                    PrayerScheduler.ACTION_PRAYER_DND_START -> {
                        val prayer = parsePrayer(intent.getStringExtra(PrayerScheduler.EXTRA_PRAYER_NAME)) ?: return@launch
                        handleDndStart(app, store, prayer)
                    }
                    PrayerScheduler.ACTION_PRAYER_DND_END -> handleDndEnd(app, store)
                    PrayerScheduler.ACTION_PRAYER_DAILY_REFRESH -> {
                        val settings = store.prayerSettingsNow()
                        PrayerScheduler.scheduleAll(app, settings)
                        PrayerCompactWidgetProvider.refreshAll(app)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handlePrayerTime(context: Context, store: ClockStore, prayer: PrayerName) {
        val settings = store.prayerSettingsNow()
        val config = settings.configFor(prayer)
        val now = ZonedDateTime.now(settings.resolvedLocation().zone())
        val label = prayer.displayArabicLabel(now.toLocalDate())

        // Always re-arm next day's occurrence and update widget immediately.
        PrayerScheduler.scheduleAll(context, settings, now.plusSeconds(2))
        PrayerCompactWidgetProvider.refreshAll(context)

        if (!config.enabled) return

        val startDndNow = config.dndEnabled && config.dndStartMinutes == 0
        if (startDndNow) {
            enableDnd(context, store, config.dndDurationMinutes)
        }

        val soundUri = config.soundUri
        if (soundUri != SILENT) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_START_PRAYER)
                    .putExtra(AlarmService.EXTRA_PRAYER_TITLE, label)
                    .putExtra(AlarmService.EXTRA_PRAYER_SUBTITLE, if (startDndNow) "Prayer time · Do Not Disturb on" else "Prayer time")
                    .putExtra(AlarmService.EXTRA_PRAYER_SOUND, soundUri)
                    .putExtra(AlarmService.EXTRA_PRAYER_VIBRATE, true),
            )
        }
    }

    private suspend fun handlePreAlert(context: Context, store: ClockStore, prayer: PrayerName, preMinutes: Int) {
        val settings = store.prayerSettingsNow()
        val config = settings.configFor(prayer)
        val now = ZonedDateTime.now(settings.resolvedLocation().zone())
        val label = prayer.displayArabicLabel(now.toLocalDate())

        PrayerScheduler.scheduleAll(context, settings, now.plusSeconds(2))

        if (!config.enabled || !config.preAlertEnabled) return

        val (title, subtitle) = reminderNotificationText(label, preMinutes)
        val preSound = config.preAlertSoundUri
        if (preSound != SILENT) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_START_PRAYER)
                    .putExtra(AlarmService.EXTRA_PRAYER_TITLE, title)
                    .putExtra(AlarmService.EXTRA_PRAYER_SUBTITLE, subtitle)
                    .putExtra(AlarmService.EXTRA_PRAYER_SOUND, preSound)
                    .putExtra(AlarmService.EXTRA_PRAYER_VIBRATE, true),
            )
        }
    }

    private suspend fun handleDuhaTime(context: Context, store: ClockStore) {
        val settings = store.prayerSettingsNow()
        val config = settings.duhaConfig
        val now = ZonedDateTime.now(settings.resolvedLocation().zone())
        PrayerScheduler.scheduleAll(context, settings, now.plusSeconds(2))
        if (!config.enabled) return
        val soundUri = config.soundUri
        if (soundUri != SILENT) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_START_PRAYER)
                    .putExtra(AlarmService.EXTRA_PRAYER_TITLE, "الضحى")
                    .putExtra(AlarmService.EXTRA_PRAYER_SUBTITLE, "Prayer time")
                    .putExtra(AlarmService.EXTRA_PRAYER_SOUND, soundUri)
                    .putExtra(AlarmService.EXTRA_PRAYER_VIBRATE, true),
            )
        }
    }

    private suspend fun handleDuhaPreAlert(context: Context, store: ClockStore, preMinutes: Int) {
        val settings = store.prayerSettingsNow()
        val config = settings.duhaConfig
        val now = ZonedDateTime.now(settings.resolvedLocation().zone())
        PrayerScheduler.scheduleAll(context, settings, now.plusSeconds(2))
        if (!config.enabled || !config.preAlertEnabled) return
        val (title, subtitle) = reminderNotificationText("الضحى", preMinutes)
        val preSound = config.preAlertSoundUri
        if (preSound != SILENT) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AlarmService::class.java)
                    .setAction(AlarmService.ACTION_START_PRAYER)
                    .putExtra(AlarmService.EXTRA_PRAYER_TITLE, title)
                    .putExtra(AlarmService.EXTRA_PRAYER_SUBTITLE, subtitle)
                    .putExtra(AlarmService.EXTRA_PRAYER_SOUND, preSound)
                    .putExtra(AlarmService.EXTRA_PRAYER_VIBRATE, true),
            )
        }
    }

    private suspend fun handleDndStart(context: Context, store: ClockStore, prayer: PrayerName) {
        val settings = store.prayerSettingsNow()
        val config = settings.configFor(prayer)
        val now = ZonedDateTime.now(settings.resolvedLocation().zone())
        PrayerScheduler.scheduleAll(context, settings, now.plusSeconds(2))
        if (!config.enabled || !config.dndEnabled) return
        enableDnd(context, store, config.dndDurationMinutes)
    }

    private fun reminderNotificationText(label: String, offsetMinutes: Int): Pair<String, String> = when {
        offsetMinutes < 0 -> "$label in ${-offsetMinutes} min" to "Upcoming prayer reminder"
        offsetMinutes > 0 -> "$label +$offsetMinutes min" to "After prayer reminder"
        else -> label to "Prayer time reminder"
    }

    private suspend fun enableDnd(context: Context, store: ClockStore, durationMinutes: Int) {
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        val currentFilter = nm.currentInterruptionFilter
        // Persist original filter only if we aren't already inside a prayer DND window.
        val updated = store.updatePrayerSettings { s ->
            if (s.dndPreviousFilter != null) s else s.copy(dndPreviousFilter = currentFilter)
        }
        if (updated.dndPreviousFilter != null) {
            runCatching {
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
            }
            val endMillis = System.currentTimeMillis() + durationMinutes.coerceIn(5, 120) * 60_000L
            PrayerScheduler.scheduleDndRestore(context, endMillis)
        }
    }

    private suspend fun handleDndEnd(context: Context, store: ClockStore) {
        val settings = store.prayerSettingsNow()
        val previous = settings.dndPreviousFilter ?: return
        store.updatePrayerSettings { it.copy(dndPreviousFilter = null) }
        val nm = context.getSystemService<NotificationManager>() ?: return
        if (!nm.isNotificationPolicyAccessGranted) return
        runCatching { nm.setInterruptionFilter(previous) }
    }

    private fun parsePrayer(name: String?): PrayerName? =
        name?.let { runCatching { PrayerName.valueOf(it) }.getOrNull() }
}
