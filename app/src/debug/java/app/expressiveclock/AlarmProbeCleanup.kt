package app.expressiveclock

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import app.expressiveclock.alarm.AlarmService
import app.expressiveclock.alarm.Notifications

/** Attempt every cleanup step and report failures alongside the probe result. */
internal class AlarmProbeCleanup(private val report: Bundle) {
    suspend fun attempt(description: String, action: suspend () -> Unit) {
        try {
            action()
        } catch (error: Exception) {
            report.putString("cleanupFailure", listOfNotNull(
                report.getString("cleanupFailure"), "$description: $error",
            ).joinToString("\n"))
        }
    }

    fun result(code: Int) = if (report.containsKey("cleanupFailure")) Activity.RESULT_CANCELED else code
}

/** Only claim the current occurrence when the notification identifies this probe's fixture. */
internal fun ownedAlarmToken(context: Context, label: String): String? {
    val manager = context.getSystemService(NotificationManager::class.java)
    return AlarmService.ringingAlarm.value?.takeIf {
        manager.activeNotifications.any { entry ->
            entry.id == Notifications.ID_RINGING &&
                entry.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() == label
        }
    }
}
