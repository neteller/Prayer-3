package app.expressiveclock.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import androidx.core.content.getSystemService
import app.expressiveclock.data.ClockSettings
import kotlinx.coroutines.delay
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

object HourlyChimeScheduler {
    const val ACTION_HOURLY_CHIME = "app.expressiveclock.HOURLY_CHIME"
    private const val REQUEST_CODE = 74_000

    fun sync(context: Context, settings: ClockSettings) {
        if (settings.hourlyChimeEnabled) scheduleNext(context)
        else cancel(context)
    }

    fun scheduleNext(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        val nextHour = now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
        val triggerMillis = nextHour.toInstant().toEpochMilli()
        val pi = pendingIntent(context)
        manager.cancel(pi)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        runCatching {
            if (canExact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        manager.cancel(pendingIntent(context))
    }

    fun shouldRespectDnd(context: Context): Boolean {
        val nm = context.getSystemService<NotificationManager>() ?: return false
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    suspend fun playBeep(context: Context, ignoreDnd: Boolean = false) {
        if (!ignoreDnd && shouldRespectDnd(context)) return
        val audio = context.getSystemService<AudioManager>() ?: return
        if (!ignoreDnd && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }.getOrNull() ?: return
        try {
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 180)
            delay(260)
        } finally {
            runCatching { tone.release() }
        }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, HourlyChimeReceiver::class.java).setAction(ACTION_HOURLY_CHIME),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
