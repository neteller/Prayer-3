package app.expressiveclock.prayer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import app.expressiveclock.MainActivity
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.core.MuslimWorldLeagueCalculator
import app.expressiveclock.core.PrayerName
import app.expressiveclock.core.PrayerSettings
import java.time.LocalDate
import java.time.ZonedDateTime

object PrayerScheduler {
    const val ACTION_PRAYER_TIME = "app.expressiveclock.PRAYER_TIME"
    const val ACTION_PRAYER_PRE_ALERT = "app.expressiveclock.PRAYER_PRE_ALERT"
    const val ACTION_DUHA_TIME = "app.expressiveclock.DUHA_TIME"
    const val ACTION_DUHA_PRE_ALERT = "app.expressiveclock.DUHA_PRE_ALERT"
    const val ACTION_PRAYER_DND_START = "app.expressiveclock.PRAYER_DND_START"
    const val ACTION_PRAYER_DND_END = "app.expressiveclock.PRAYER_DND_END"
    const val ACTION_PRAYER_DAILY_REFRESH = "app.expressiveclock.PRAYER_DAILY_REFRESH"

    const val EXTRA_PRAYER_NAME = "prayerName"
    const val EXTRA_PRE_MINUTES = "preMinutes"

    private const val BASE_PRAYER_CODE = 70_000
    private const val CODE_DUHA_TIME = 70_100
    private const val BASE_PRE_CODE = 71_000
    private const val CODE_DUHA_PRE = 71_100
    private const val CODE_DND_END = 72_000
    private const val CODE_DAILY_REFRESH = 72_100
    private const val BASE_DND_START_CODE = 72_200

    fun scheduleAll(context: Context, settings: PrayerSettings, now: ZonedDateTime = ZonedDateTime.now()) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        val location = settings.resolvedLocation(now.zone)
        val zone = location.zone()
        val localNow = now.withZoneSameInstant(zone)
        val today = localNow.toLocalDate()
        val tomorrow = today.plusDays(1)
        val todaySchedule = MuslimWorldLeagueCalculator.calculate(today, location.latitude, location.longitude, zone)
        val tomorrowSchedule = MuslimWorldLeagueCalculator.calculate(tomorrow, location.latitude, location.longitude, zone)

        PrayerName.entries.forEach { prayer ->
            val config = settings.configFor(prayer)
            cancelPrayer(context, manager, prayer)
            cancelPreAlert(context, manager, prayer)
            cancelDndStart(context, manager, prayer)

            if (config.enabled) {
                val prayerAt = todaySchedule.zonedTimeFor(prayer)
                    .takeIf { it.isAfter(localNow) }
                    ?: tomorrowSchedule.zonedTimeFor(prayer)
                scheduleExact(
                    context = context,
                    manager = manager,
                    triggerMillis = prayerAt.toInstant().toEpochMilli(),
                    pi = prayerPendingIntent(context, prayer, ACTION_PRAYER_TIME, BASE_PRAYER_CODE + prayer.ordinal),
                )

                if (config.preAlertEnabled) {
                    val preToday = todaySchedule.zonedTimeFor(prayer).plusMinutes(config.preAlertMinutes.toLong())
                    val preTomorrow = tomorrowSchedule.zonedTimeFor(prayer).plusMinutes(config.preAlertMinutes.toLong())
                    val preAt = preToday.takeIf { it.isAfter(localNow) } ?: preTomorrow
                    scheduleExact(
                        context = context,
                        manager = manager,
                        triggerMillis = preAt.toInstant().toEpochMilli(),
                        pi = prayerPendingIntent(
                            context,
                            prayer,
                            ACTION_PRAYER_PRE_ALERT,
                            BASE_PRE_CODE + prayer.ordinal,
                            preMinutes = config.preAlertMinutes,
                        ),
                    )
                }

                if (config.dndEnabled && config.dndStartMinutes != 0) {
                    val dndStartToday = todaySchedule.zonedTimeFor(prayer).plusMinutes(config.dndStartMinutes.toLong())
                    val dndStartTomorrow = tomorrowSchedule.zonedTimeFor(prayer).plusMinutes(config.dndStartMinutes.toLong())
                    val dndStartAt = dndStartToday.takeIf { it.isAfter(localNow) } ?: dndStartTomorrow
                    scheduleRefresh(
                        manager = manager,
                        triggerMillis = dndStartAt.toInstant().toEpochMilli(),
                        pi = prayerPendingIntent(
                            context,
                            prayer,
                            ACTION_PRAYER_DND_START,
                            BASE_DND_START_CODE + prayer.ordinal,
                        ),
                    )
                }
            }
        }

        // Schedule optional Duha alarm and pre-prayer alert (no DND mode).
        manager.cancel(duhaPendingIntent(context, ACTION_DUHA_TIME, CODE_DUHA_TIME))
        manager.cancel(duhaPendingIntent(context, ACTION_DUHA_PRE_ALERT, CODE_DUHA_PRE))
        val duhaConfig = settings.duhaConfig
        if (duhaConfig.enabled) {
            val duhaToday = todaySchedule.date.atTime(todaySchedule.duha).atZone(zone)
            val duhaTomorrow = tomorrowSchedule.date.atTime(tomorrowSchedule.duha).atZone(zone)
            val duhaAt = duhaToday.takeIf { it.isAfter(localNow) } ?: duhaTomorrow
            scheduleExact(
                context = context,
                manager = manager,
                triggerMillis = duhaAt.toInstant().toEpochMilli(),
                pi = duhaPendingIntent(context, ACTION_DUHA_TIME, CODE_DUHA_TIME),
            )
            if (duhaConfig.preAlertEnabled) {
                val preToday = duhaToday.plusMinutes(duhaConfig.preAlertMinutes.toLong())
                val preTomorrow = duhaTomorrow.plusMinutes(duhaConfig.preAlertMinutes.toLong())
                val preAt = preToday.takeIf { it.isAfter(localNow) } ?: preTomorrow
                scheduleExact(
                    context = context,
                    manager = manager,
                    triggerMillis = preAt.toInstant().toEpochMilli(),
                    pi = duhaPendingIntent(
                        context = context,
                        action = ACTION_DUHA_PRE_ALERT,
                        requestCode = CODE_DUHA_PRE,
                        preMinutes = duhaConfig.preAlertMinutes,
                    ),
                )
            }
        }

        // Schedule midnight refresh so widgets update Hijri date, moon phase, and Jumaah label promptly.
        val nextRefresh = localNow.toLocalDate().plusDays(1).atTime(0, 1).atZone(zone)
        scheduleRefresh(manager, nextRefresh.toInstant().toEpochMilli(), refreshPendingIntent(context))
    }

    fun scheduleDndRestore(context: Context, endMillis: Long) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        val pi = dndEndPendingIntent(context)
        manager.cancel(pi)
        scheduleRefresh(manager, endMillis, pi)
    }

    fun cancelDndRestore(context: Context) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        manager.cancel(dndEndPendingIntent(context))
    }

    private fun cancelPrayer(context: Context, manager: AlarmManager, prayer: PrayerName) {
        manager.cancel(prayerPendingIntent(context, prayer, ACTION_PRAYER_TIME, BASE_PRAYER_CODE + prayer.ordinal))
    }

    private fun cancelPreAlert(context: Context, manager: AlarmManager, prayer: PrayerName) {
        manager.cancel(prayerPendingIntent(context, prayer, ACTION_PRAYER_PRE_ALERT, BASE_PRE_CODE + prayer.ordinal))
    }

    private fun cancelDndStart(context: Context, manager: AlarmManager, prayer: PrayerName) {
        manager.cancel(prayerPendingIntent(context, prayer, ACTION_PRAYER_DND_START, BASE_DND_START_CODE + prayer.ordinal))
    }

    private fun scheduleExact(context: Context, manager: AlarmManager, triggerMillis: Long, pi: PendingIntent) {
        val showIntent = PendingIntent.getActivity(
            context,
            73_000,
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_PRAYERS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerMillis, showIntent), pi)
        }.onFailure {
            scheduleRefresh(manager, triggerMillis, pi)
        }
    }

    private fun scheduleRefresh(manager: AlarmManager, triggerMillis: Long, pi: PendingIntent) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        runCatching {
            if (canExact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
        }
    }

    private fun prayerPendingIntent(
        context: Context,
        prayer: PrayerName,
        action: String,
        requestCode: Int,
        preMinutes: Int = 0,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, PrayerReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_PRAYER_NAME, prayer.name)
            .putExtra(EXTRA_PRE_MINUTES, preMinutes),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun duhaPendingIntent(
        context: Context,
        action: String,
        requestCode: Int,
        preMinutes: Int = 0,
    ): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, PrayerReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_PRE_MINUTES, preMinutes),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun dndEndPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        CODE_DND_END,
        Intent(context, PrayerReceiver::class.java).setAction(ACTION_PRAYER_DND_END),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun refreshPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        CODE_DAILY_REFRESH,
        Intent(context, PrayerReceiver::class.java).setAction(ACTION_PRAYER_DAILY_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
