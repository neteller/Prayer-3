package app.expressiveclock

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import app.expressiveclock.alarm.AlarmReceiver
import app.expressiveclock.alarm.AlarmRingActivity
import app.expressiveclock.alarm.AlarmService
import app.expressiveclock.core.Alarm
import app.expressiveclock.data.ClockStore
import app.expressiveclock.data.SILENT
import java.io.File
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Real ringing window backed by a silent, disabled fixture with a valid occurrence token. */
class RingingLayoutInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun visibleAction(node: AccessibilityNodeInfo?, action: String, window: Rect): Boolean {
        if (node == null) return false
        val label = node.contentDescription?.toString() ?: node.text?.toString().orEmpty()
        val bounds = Rect().also(node::getBoundsInScreen)
        if (label.startsWith(action) && node.isVisibleToUser && !bounds.isEmpty && window.contains(bounds)) return true
        return (0 until node.childCount).any { visibleAction(node.getChild(it), action, window) }
    }

    override fun onStart() = runBlocking {
        val context = targetContext
        val store = ClockStore(context)
        val pm = context.packageManager
        val aliases = listOf("LauncherActivity", "ShortLauncherActivity").map {
            ComponentName(context.packageName, "app.expressiveclock.$it")
        }
        val originalStates = aliases.associateWith(pm::getComponentEnabledSetting)
        val label = "Ringing layout fixture ${SystemClock.elapsedRealtime()}"
        val report = Bundle()
        val cleanup = AlarmProbeCleanup(report)
        var code = Activity.RESULT_OK
        var fixture: Alarm? = null
        var token: String? = null
        var activity: Activity? = null
        try {
            check(AlarmService.ringingAlarm.value == null && AlarmService.ringingTimer.value == null)
            check(store.alarmsNow().none { alarm ->
                val now = java.time.ZonedDateTime.now()
                alarm.nextFire(now)?.isBefore(now.plusMinutes(2)) == true
            }) { "An existing alarm is imminent" }
            for (short in listOf(true, false)) {
                LauncherName.select(context, short)
                check(LauncherName.isShort(context) == short)
                val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
                val entry = pm.queryIntentActivities(query, 0).single()
                check(pm.getLaunchIntentForPackage(context.packageName)?.component == aliases[if (short) 1 else 0])
                val expected = context.getString(if (short) R.string.launcher_name_short else R.string.launcher_name)
                check(entry.loadLabel(pm).toString() == expected) { "Unexpected launcher label" }
            }

            val alarm = Alarm(store.nextId(), LocalTime.NOON, label, enabled = false, soundUri = SILENT, vibrate = false)
            fixture = alarm
            store.updateAlarms { it + alarm }
            ContextCompat.startForegroundService(context, Intent(context, AlarmService::class.java)
                .setAction(AlarmService.ACTION_START).putExtra(AlarmReceiver.EXTRA_ID, alarm.id))
            val occurrence = withTimeout(5_000) {
                var active = AlarmService.ringingAlarm.value
                while (active == null) {
                    delay(50)
                    active = AlarmService.ringingAlarm.value
                }
                active
            }
            token = occurrence
            val ring = startActivitySync(Intent(context, AlarmRingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(AlarmReceiver.EXTRA_ID, alarm.id)
                .putExtra(AlarmRingActivity.EXTRA_LABEL, label)
                .putExtra(AlarmService.EXTRA_RING_TOKEN, occurrence))
            activity = ring
            for (orientation in listOf(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)) {
                runOnMainSync { ring.requestedOrientation = orientation }
                delay(2_000)
                waitForIdleSync()
                val configuration = ring.resources.configuration
                if (configuration.smallestScreenWidthDp < 600) {
                    check(configuration.orientation == Configuration.ORIENTATION_PORTRAIT) { "Compact display did not return to portrait" }
                }
                val root = checkNotNull(uiAutomation.rootInActiveWindow)
                check(root.packageName == context.packageName)
                val bounds = Rect().also(root::getBoundsInScreen)
                for (action in listOf("Dismiss", "Snooze")) {
                    check(visibleAction(root, action, bounds)) { "$action clipped after orientation request $orientation" }
                }
                File(checkNotNull(context.getExternalFilesDir(null)), "ring-request-$orientation.png").outputStream().use {
                    check(checkNotNull(uiAutomation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            report.putString("stream", "PASS: launcher aliases and ringing controls after orientation requests")
        } catch (error: Throwable) {
            code = Activity.RESULT_CANCELED
            report.putString("stream", error.stackTraceToString())
        } finally {
            cleanup.attempt("Close ringing window and stop owned occurrence") {
                runOnMainSync {
                    activity?.finish()
                    AlarmService.finishAlarm(token ?: ownedAlarmToken(context, label))
                }
            }
            fixture?.let { alarm ->
                cleanup.attempt("Remove silent fixture") { store.updateAlarms { list -> list.filterNot { it.id == alarm.id } } }
            }
            originalStates.forEach { (alias, state) ->
                cleanup.attempt("Restore ${alias.shortClassName}") {
                    pm.setComponentEnabledSetting(alias, state, PackageManager.DONT_KILL_APP)
                }
            }
        }
        finish(cleanup.result(code), report)
    }
}
