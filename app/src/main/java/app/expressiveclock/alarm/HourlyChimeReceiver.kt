package app.expressiveclock.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.expressiveclock.data.ClockStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class HourlyChimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != HourlyChimeScheduler.ACTION_HOURLY_CHIME) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val settings = ClockStore(app).settingsNow()
                if (settings.hourlyChimeEnabled) {
                    HourlyChimeScheduler.scheduleNext(app)
                    HourlyChimeScheduler.playBeep(app)
                } else {
                    HourlyChimeScheduler.cancel(app)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
