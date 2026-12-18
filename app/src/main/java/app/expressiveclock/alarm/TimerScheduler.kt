package app.expressiveclock.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.getSystemService
import app.expressiveclock.core.ClockTimer
import app.expressiveclock.core.TimerState
import app.expressiveclock.data.ClockStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the timer's expiry alarm and its ongoing notification in step with the stored timer.
 *
 * There is one entry point, [sync], and that is deliberate. Start, pause, resume, adding time and
 * cancel all reduce to "the timer is now *this*, make the world match", and giving each of them
 * its own method is how you end up with a paused timer that still has a live alarm behind it.
 *
 * The alarm is `ELAPSED_REALTIME_WAKEUP` because the timer is measured in elapsed time: a user who
 * changes the clock, or crosses a DST boundary, has not shortened their pasta timer.
 */
object TimerScheduler {

    private val changes = Mutex()

    internal suspend fun start(context: Context, store: ClockStore, timer: ClockTimer) {
        changes.withLock {
            val previous = store.timerNow()
            AlarmService.finishTimer()
            previous?.let { Notifications.hideTimerCompletion(context, it.id) }
            store.putTimer(timer)
            sync(context, timer)
        }
    }

    internal suspend fun toggle(
        context: Context,
        store: ClockStore,
        expectedId: Long = -1L,
        expectedState: TimerState? = null,
    ) {
        changes.withLock {
            val timer = store.timerNow()?.takeIf { expectedId == -1L || it.id == expectedId } ?: return
            if (expectedState != null && timer.state != expectedState) return
            val now = SystemClock.elapsedRealtime()
            val next = when (timer.state) {
                TimerState.RUNNING -> {
                    val remaining = timer.remaining(now)
                    if (remaining.isZero) return
                    timer.copy(state = TimerState.PAUSED, pausedRemaining = remaining)
                }
                TimerState.PAUSED -> timer.copy(state = TimerState.RUNNING,
                    deadlineElapsedMillis = now + timer.pausedRemaining.toMillis())
                else -> return
            }
            store.putTimer(next)
            sync(context, next)
        }
    }

    internal suspend fun cancel(context: Context, store: ClockStore, expectedId: Long = -1L) {
        changes.withLock {
            val timer = store.timerNow()
            if (expectedId != -1L && timer?.id != expectedId) return
            AlarmService.finishTimer()
            timer?.let { Notifications.hideTimerCompletion(context, it.id) }
            store.putTimer(null)
            sync(context, null)
        }
    }

    internal suspend fun addIncrement(
        context: Context,
        store: ClockStore,
        background: Boolean,
        expectedId: Long = -1L,
    ) {
        changes.withLock {
            val current = store.timerNow() ?: return
            if (expectedId != -1L && (current.id != expectedId || current.state == TimerState.FINISHED)) return
            val timer = store.addTimerIncrement(background) ?: return
            sync(context, timer)
        }
    }

    internal suspend fun complete(context: Context, store: ClockStore, id: Long, action: String) {
        changes.withLock {
            val timer = store.timerNow()?.takeIf { it.id == id && it.state == TimerState.FINISHED } ?: return
            val duration = when (action) {
                ClockActionReceiver.ACTION_TIMER_RESTART -> timer.originalDuration
                ClockActionReceiver.ACTION_TIMER_EXTEND_FINISHED ->
                    java.time.Duration.ofSeconds(store.settingsNow().timers.backgroundIncrementSeconds.toLong())
                else -> null
            }
            val next = duration?.let {
                ClockTimer(store.nextId(), timer.label, it, TimerState.RUNNING,
                    SystemClock.elapsedRealtime() + it.toMillis(), originalDuration = timer.originalDuration)
            }
            AlarmService.finishTimer()
            Notifications.hideTimerCompletion(context, id)
            store.putTimer(next)
            sync(context, next)
        }
    }

    internal suspend fun expire(context: Context, store: ClockStore, expectedId: Long? = null) {
        changes.withLock {
            val timer = store.timerNow() ?: return
            if (timer.state != TimerState.RUNNING || expectedId != null && timer.id != expectedId) return
            if (!timer.remaining(SystemClock.elapsedRealtime()).isZero) {
                if (expectedId == null) sync(context, timer)
                return
            }
            store.putTimer(timer.copy(state = TimerState.FINISHED))
            Notifications.hideTimer(context)
            try {
                androidx.core.content.ContextCompat.startForegroundService(
                    context, Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_START_TIMER)
                        .putExtra(AlarmReceiver.EXTRA_ID, timer.id),
                )
            } catch (error: IllegalStateException) {
                android.util.Log.w("TimerScheduler", "Android blocked the timer ringer", error)
                Notifications.showTimerCompletionFallback(context, timer, store.settingsNow().timers.backgroundIncrementSeconds)
            }
        }
    }

    internal suspend fun refreshIncrementLabel(context: Context, store: ClockStore) {
        changes.withLock {
            val increment = store.settingsNow().timers.backgroundIncrementSeconds
            val timer = store.timerNow()?.takeIf { it.state != TimerState.FINISHED } ?: return
            Notifications.showTimer(context, timer, increment)
        }
    }

    suspend fun sync(
        context: Context,
        timer: ClockTimer?,
    ) {
        val increment = timer?.let { ClockStore(context).settingsNow().timers.backgroundIncrementSeconds }
        val am = context.getSystemService<AlarmManager>() ?: return
        val pi = expiryIntent(context)
        am.cancel(pi)

        if (timer == null || timer.state == TimerState.FINISHED) {
            Notifications.hideTimer(context)
            return
        }
        if (timer.state == TimerState.RUNNING) {
            val at = timer.deadlineElapsedMillis
            if (at > SystemClock.elapsedRealtime()) {
                // `setAlarmClock`, not `setExactAndAllowWhileIdle`.
                //
                // The latter is the obvious choice and it is wrong: it is **quota-limited to one
                // firing per app per ~9 minutes**, and that was caught on device. A 15-second
                // timer started about a minute after the previous one expired never went off at
                // all, silently. Two short timers in a row is not an edge case for a kitchen
                // timer, it is the normal way one gets used.
                //
                // `setAlarmClock` carries no quota. The cost is the status-bar alarm glyph, which
                // is a fair description of what is pending anyway, and the trade is not close: a
                // timer that is occasionally silent is not a timer.
                //
                // It wants a wall-clock instant, while the deadline is deliberately elapsed-time,
                // so that changing the clock cannot shorten a countdown. Converting here keeps that
                // property: the *stored* timer stays immune, and only the scheduling handoff is in
                // wall time, over a window too short for a clock change to matter.
                val inMillis = at - SystemClock.elapsedRealtime()
                val show = Notifications.openApp(context, Notifications.TAB_TIMERS)
                am.setAlarmClock(
                    AlarmManager.AlarmClockInfo(System.currentTimeMillis() + inMillis, show),
                    pi,
                )
            }
        }
        Notifications.showTimer(context, timer, checkNotNull(increment))
    }

    private fun expiryIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        900,
        Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_TIMER_EXPIRED),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
