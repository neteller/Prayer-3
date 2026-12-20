package app.expressiveclock.alarm

import app.expressiveclock.data.formatTimerIncrement
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationCompat.Metric.TimeDifference
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import app.expressiveclock.MainActivity
import app.expressiveclock.R
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.Stopwatch
import app.expressiveclock.core.TimerState
import app.expressiveclock.core.clockFormat
import java.time.Duration
import java.time.Instant

/**
 * Every channel and every notification the app posts.
 *
 * ## The timer and stopwatch notifications carry no service
 *
 * They do not need one. A countdown is a *deadline*, not a process: the remaining time is
 * `deadline − elapsedRealtime()`, correct whether or not this app has run since. So the ongoing
 * notification carries a metric or chronometer and the system renders the ticking digits
 * itself, at zero cost to the app, for as long as the notification exists. Notifications outlive
 * the process that posted them. A foreground service would burn a wakelock to recompute a number
 * the platform can derive from a timestamp.
 *
 * Timer expiry is an exact alarm, so nothing has to be awake to notice it.
 *
 * The ringer is the one thing that does take a foreground service, because looping audio is real
 * ongoing work (see [AlarmService]).
 */
object Notifications {

    const val CHANNEL_ALARM = "alarm"
    const val CHANNEL_TIMER = "timer"
    const val CHANNEL_STOPWATCH = "stopwatch"
    const val CHANNEL_PRAYER = "prayer"
    const val CHANNEL_CALENDAR = "calendar"
    const val CHANNEL_UPDATES = "updates"

    const val ID_RINGING = 1
    const val ID_TIMER = 2
    const val ID_STOPWATCH = 3
    const val ID_PRAYER = 4
    const val ID_UPDATE = 5

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService<NotificationManager>() ?: return

        // No sound on the channel: the ringer plays its own looping audio, and a channel sound
        // would fire a second, one-shot copy over the top of it.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALARM, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A ringing alarm"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TIMER, "Timers", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A running timer"
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_STOPWATCH, "Stopwatch", NotificationManager.IMPORTANCE_LOW).apply {
                description = "A running stopwatch"
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_PRAYER, "Prayer times", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Prayer time and pre-prayer alerts"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CALENDAR, "Calendar", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Upcoming calendar event reminders"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Notifications when a new APK release is available on GitHub"
            }
        )
    }

    /* ── Timer ──────────────────────────────────────────────────────────────────────────────── */

    fun showTimer(context: Context, timer: ClockTimer, incrementSeconds: Int) {
        val running = timer.state == TimerState.RUNNING
        val title = timer.label.ifBlank { "Timer" }
        val b = NotificationCompat.Builder(context, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_stat_timer)
            .setContentTitle(title)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context, TAB_TIMERS))
            .addAction(
                0,
                if (running) "Pause" else "Resume",
                broadcast(context, if (running) ClockActionReceiver.ACTION_TIMER_PAUSE
                    else ClockActionReceiver.ACTION_TIMER_RESUME, 20, timer.id),
            )
            .addAction(0, "+${formatTimerIncrement(incrementSeconds)}", broadcast(context, ClockActionReceiver.ACTION_TIMER_ADD, 21, timer.id))
            .addAction(0, "Cancel", broadcast(context, ClockActionReceiver.ACTION_TIMER_CANCEL, 22, timer.id))

        val now = SystemClock.elapsedRealtime()
        postActivity(context, ID_TIMER, b, title, running, timer.remaining(now), now, countdown = true)
    }

    fun hideTimer(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_TIMER)
    }

    /* ── Stopwatch ──────────────────────────────────────────────────────────────────────────── */

    fun showStopwatch(context: Context, sw: Stopwatch) {
        val b = NotificationCompat.Builder(context, CHANNEL_STOPWATCH)
            .setSmallIcon(R.drawable.ic_stat_stopwatch)
            .setContentTitle("Stopwatch")
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context, TAB_STOPWATCH))
            .addAction(
                0,
                if (sw.running) "Stop" else "Start",
                broadcast(context, ClockActionReceiver.ACTION_SW_TOGGLE, 30),
            )
            .addAction(
                0,
                if (sw.running) "Lap" else "Reset",
                broadcast(
                    context,
                    if (sw.running) ClockActionReceiver.ACTION_SW_LAP else ClockActionReceiver.ACTION_SW_RESET,
                    31,
                ),
            )

        val now = SystemClock.elapsedRealtime()
        postActivity(context, ID_STOPWATCH, b, "Stopwatch", sw.running, sw.elapsed(now), now, countdown = false)
    }

    fun hideStopwatch(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_STOPWATCH)
    }

    /* ── Plumbing ───────────────────────────────────────────────────────────────────────────── */

    const val TAB_ALARMS = "alarms"
    const val TAB_PRAYERS = "prayers"
    const val TAB_CALENDAR = "calendar"
    const val TAB_TIMERS = "timers"
    const val TAB_STOPWATCH = "stopwatch"
    const val EXTRA_TAB = "tab"
    const val EXTRA_OPEN_UPDATES = "open_updates"

    fun showUpdateAvailable(context: Context, release: app.expressiveclock.update.GitHubReleaseInfo) {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATES, true)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            ID_UPDATE,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val firstLine = release.releaseNotes.lineSequence()
            .map { it.trim().removePrefix("- ").removePrefix("* ").removePrefix("# ") }
            .firstOrNull { it.isNotBlank() && !it.startsWith("SHA-256", ignoreCase = true) && !it.startsWith("versionCode", ignoreCase = true) }
        val sizeText = app.expressiveclock.update.formatBytes(release.apkSizeBytes)
        val body = if (!firstLine.isNullOrBlank()) "$sizeText · $firstLine" else "Nouvelle version complète ($sizeText) disponible sur GitHub."
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Mise à jour disponible · ${release.versionName}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentPending)
            .addAction(0, "Mettre à jour maintenant", contentPending)
            .build()
        post(context, ID_UPDATE, notification)
    }

    fun hideUpdateAvailable(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_UPDATE)
    }

    fun openApp(context: Context, tab: String): PendingIntent = PendingIntent.getActivity(
        context,
        tab.hashCode(),
        Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_TAB, tab),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun broadcast(context: Context, action: String, requestCode: Int, id: Long = -1L, token: String? = null): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ClockActionReceiver::class.java).setAction(action)
                .putExtra(AlarmReceiver.EXTRA_ID, id).apply {
                    if (token != null) {
                        data = android.net.Uri.parse("expressiveclock://ring/$token")
                        putExtra(AlarmService.EXTRA_RING_TOKEN, token)
                    } else if (id != -1L) {
                        data = android.net.Uri.parse("expressiveclock://timer/$id")
                    }
                },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * Posts, unless the user said no.
     *
     * `POST_NOTIFICATIONS` is a runtime permission from API 33 and every one of these calls sits
     * on a path that must not throw, whether a receiver, a service or a coroutine with no UI.
     * Checking here once is cheaper than a try/catch at every call site and it fails the way it
     * should: the alarm still rings, it is just not announced.
     */
    private fun postActivity(
        context: Context, id: Int, builder: NotificationCompat.Builder, title: String,
        running: Boolean, duration: Duration, nowElapsed: Long, countdown: Boolean,
    ) {
        val time = ActivityNotificationTime(running, duration, nowElapsed, countdown)
        if (!running) builder.setContentText("Paused · ${time.display}")
        if (Build.VERSION.SDK_INT >= 37) {
            val label = when {
                !running -> "Paused"
                countdown -> "Remaining"
                else -> "Elapsed"
            }
            builder.setShowWhen(false)
                .setStyle(NotificationCompat.MetricStyle()
                    .addMetric(NotificationCompat.Metric(time.metric(System.currentTimeMillis()), label))
                    .setCriticalMetric(0))
        } else if (running) {
            // Legacy Live Updates require a system template. Keep its native chronometer.
            builder.setUsesChronometer(true)
                .setChronometerCountDown(countdown)
                .setWhen(System.currentTimeMillis() + (time.baseElapsed - nowElapsed))
                .setShowWhen(true)
        } else {
            builder.setShowWhen(false)
        }

        if (running && Build.VERSION.SDK_INT >= 36) {
            val manager = context.getSystemService<NotificationManager>()
            if (manager?.canPostPromotedNotifications() == true) {
                builder.setRequestPromotedOngoing(true)
                val candidate = builder.build()
                if (candidate.hasPromotableCharacteristics()) {
                    post(context, id, candidate)
                    return
                }
                builder.setRequestPromotedOngoing(false)
            }
        }
        if (Build.VERSION.SDK_INT < 37) {
            val layout = RemoteViews(context.packageName, R.layout.notification_activity_time)
            layout.setTextViewText(R.id.activity_time_label, if (running) title else "$title · Paused")
            layout.setChronometer(R.id.activity_time, time.baseElapsed, null, running)
            layout.setChronometerCountDown(R.id.activity_time, countdown)
            if (!running) layout.setTextViewText(R.id.activity_time, time.display)
            builder.setUsesChronometer(false)
                .setShowWhen(false)
                .setStyle(NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(layout)
                .setCustomBigContentView(layout)
        }
        post(context, id, builder.build())
    }

    // A snoozed or dismissed platform notification must never suppress a later timer.
    internal fun timerCompletionId(timerId: Long): Int = 0x40000000 or (timerId.toInt() and 0x3fffffff)

    internal fun hideTimerCompletion(context: Context, timerId: Long) {
        NotificationManagerCompat.from(context).cancel(timerCompletionId(timerId))
    }

    internal fun showTimerCompletionFallback(context: Context, timer: ClockTimer, increment: Int) {
        ensureChannels(context)
        post(context, timerCompletionId(timer.id), AlarmService.timerNotification(context, timer, increment, ringing = false))
    }

    private fun post(context: Context, id: Int, n: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        try { nm.notify(id, n) }
        catch (_: SecurityException) { /* Permission may be revoked between check and post. */ }
        catch (error: RuntimeException) { android.util.Log.w("ClockNotification", "Unable to post notification", error) }
    }
}

/** The same monotonic anchor drives metrics and both legacy chronometers. */
internal data class ActivityNotificationTime(
    val running: Boolean,
    val duration: Duration,
    val nowElapsed: Long,
    val countdown: Boolean,
) {
    val baseElapsed: Long
        get() = nowElapsed + if (countdown) duration.toMillis() else -duration.toMillis()

    val display: String
        get() = duration.clockFormat()

    @androidx.annotation.RequiresApi(37)
    fun metric(nowWallMillis: Long): TimeDifference {
        val format = TimeDifference.FORMAT_CHRONOMETER
        return when {
            running && countdown -> TimeDifference.forTimer(baseElapsed, format)
            running && baseElapsed >= 0 -> TimeDifference.forStopwatch(baseElapsed, format)
            // An accumulated session can resume shortly after reboot and predate this boot.
            running -> TimeDifference.forStopwatch(Instant.ofEpochMilli(nowWallMillis - duration.toMillis()), format)
            countdown -> TimeDifference.forPausedTimer(duration, format)
            else -> TimeDifference.forPausedStopwatch(duration, format)
        }
    }
}
