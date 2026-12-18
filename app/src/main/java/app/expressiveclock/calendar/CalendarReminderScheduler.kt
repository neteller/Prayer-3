package app.expressiveclock.calendar

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import app.expressiveclock.core.CalendarEvent
import java.time.ZoneId
import java.time.ZonedDateTime

object CalendarReminderScheduler {

    const val ACTION_CALENDAR_REMINDER = "app.expressiveclock.action.CALENDAR_REMINDER"
    const val EXTRA_EVENT_ID = "event_id"
    private const val REQUEST_CODE_BASE = 82_000

    fun schedule(context: Context, event: CalendarEvent) {
        cancel(context, event.id)
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val trigger = event.reminderTriggerTime(zone) ?: return
        if (!trigger.isAfter(now)) return

        val am = context.getSystemService<AlarmManager>() ?: return
        val pi = pendingIntent(context, event.id)
        val triggerMillis = trigger.toInstant().toEpochMilli()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
        }
    }

    fun cancel(context: Context, eventId: Long) {
        val am = context.getSystemService<AlarmManager>() ?: return
        am.cancel(pendingIntent(context, eventId))
    }

    fun scheduleAll(context: Context, events: List<CalendarEvent>) {
        events.forEach { schedule(context, it) }
    }

    private fun pendingIntent(context: Context, eventId: Long): PendingIntent {
        val requestCode = REQUEST_CODE_BASE + ((eventId and 0x7FFF).toInt())
        val intent = Intent(context, CalendarReminderReceiver::class.java)
            .setAction(ACTION_CALENDAR_REMINDER)
            .setData(android.net.Uri.parse("expressiveclock://calendar/$eventId"))
            .putExtra(EXTRA_EVENT_ID, eventId)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
