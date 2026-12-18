package app.expressiveclock.calendar

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.expressiveclock.R
import app.expressiveclock.alarm.Notifications
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.HourFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.util.Locale

class CalendarReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != CalendarReminderScheduler.ACTION_CALENDAR_REMINDER) return
        val eventId = intent.getLongExtra(CalendarReminderScheduler.EXTRA_EVENT_ID, -1L)
        if (eventId <= 0L) return

        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                Notifications.ensureChannels(app)
                val store = ClockStore(app)
                val event = store.calendarEventsNow().firstOrNull { it.id == eventId } ?: return@launch
                val settings = store.settingsNow()
                val use24h = when (settings.alarms.hourFormat) {
                    HourFormat.H24 -> true
                    HourFormat.H12 -> false
                    HourFormat.SYSTEM -> DateFormat.is24HourFormat(app)
                }
                val fmt = DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault())
                val timeLabel = if (event.allDay) {
                    "All day"
                } else {
                    "${fmt.format(event.startTime)} – ${fmt.format(event.endTime)}"
                }
                val content = buildString {
                    append(timeLabel)
                    if (event.location.isNotBlank()) {
                        append(" · ")
                        append(event.location)
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) return@launch
                val nm = NotificationManagerCompat.from(app)
                if (!nm.areNotificationsEnabled()) return@launch
                val notification = NotificationCompat.Builder(app, Notifications.CHANNEL_CALENDAR)
                    .setSmallIcon(R.drawable.ic_stat_alarm)
                    .setContentTitle(event.title.ifBlank { "Event" })
                    .setContentText(content)
                    .setColor(event.color.argb.toInt())
                    .setCategory(NotificationCompat.CATEGORY_EVENT)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .setContentIntent(Notifications.openApp(app, Notifications.TAB_CALENDAR))
                    .build()
                val notificationId = 0x50000000 or ((event.id and 0x3FFFFFFF).toInt())
                try {
                    nm.notify(notificationId, notification)
                } catch (_: SecurityException) {
                }
            } finally {
                pending.finish()
            }
        }
    }
}
