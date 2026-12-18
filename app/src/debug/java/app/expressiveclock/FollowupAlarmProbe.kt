package app.expressiveclock

import android.app.Activity
import android.app.Instrumentation
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.expressiveclock.alarm.*
import app.expressiveclock.core.Alarm
import app.expressiveclock.data.ClockStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.ZonedDateTime
import org.json.JSONObject

/** Opt-in physical-device test. Own alarm only; restores the snooze preference in finally. */
class FollowupAlarmProbe : Instrumentation() {
    private var presentation = "off"
    private var cleanupOnly = false
    override fun onCreate(arguments: Bundle?) {
        presentation = arguments?.getString("presentation") ?: "off"
        cleanupOnly = arguments?.getString("command") == "cleanup"
        super.onCreate(arguments); start()
    }
    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
        uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun action(node: AccessibilityNodeInfo?, name: String): AccessibilityNodeInfo? {
        if (node == null) return null
        if (node.contentDescription?.toString()?.startsWith(name) == true || node.text?.toString() == name) return node
        for (i in 0 until node.childCount) action(node.getChild(i), name)?.let { return it }
        return null
    }
    private fun tap(name: String) {
        val root = uiAutomation.rootInActiveWindow ?: error("No active window")
        val window = Rect().also(root::getBoundsInScreen)
        for (label in listOf("Snooze", "Dismiss")) {
            val node = action(root, label) ?: error("Missing $label")
            val bounds = Rect().also(node::getBoundsInScreen)
            check(node.isVisibleToUser && !bounds.isEmpty && window.contains(bounds)) { "$label clipped: $bounds in $window" }
        }
        val bounds = Rect().also(action(root, name)!!::getBoundsInScreen)
        val now = SystemClock.uptimeMillis()
        for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, SystemClock.uptimeMillis(), kind, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            uiAutomation.injectInputEvent(event, true); event.recycle()
        }
    }
    override fun onStart() = runBlocking {
        val context = targetContext
        val store = ClockStore(context)
        val report = Bundle()
        val cleanup = AlarmProbeCleanup(report)
        val marker = File(context.filesDir, "followup-alarm-test.json")
        val manager = context.getSystemService(NotificationManager::class.java)
        val label = "Follow-up physical alarm"
        var id = -1L
        var main: Activity? = null
        var code = Activity.RESULT_OK
        var openedShade = false
        var wasInteractive: Boolean? = null
        suspend fun restoreFixture() {
            if (!marker.exists()) return
            val saved = JSONObject(marker.readText())
            val fixtureId = saved.getLong("id")
            check(store.alarmsNow().none { it.id == fixtureId && it.label != label }) { "Fixture ID belongs to another alarm" }
            cleanup.attempt("Stop fixture ringer") { runOnMainSync { AlarmService.finishAlarm(ownedAlarmToken(context, label)) } }
            cleanup.attempt("Cancel fixture") { AlarmScheduler.cancel(context, fixtureId) }
            cleanup.attempt("Remove fixture") { store.updateAlarms { list -> list.filterNot { it.id == fixtureId } } }
            cleanup.attempt("Restore snooze") {
                store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = saved.getInt("snoozeMinutes"))) }
            }
            if (saved.has("rotation")) cleanup.attempt("Restore rotation") {
                val rotation = saved.getString("rotation")
                check(rotation == "free" || Regex("lock [0-3]").matches(rotation))
                shell("wm user-rotation $rotation")
                check(shell("wm user-rotation").trim() == rotation) { "Rotation restore failed" }
            }
            if (cleanup.result(Activity.RESULT_OK) == Activity.RESULT_OK) check(marker.delete())
        }
        fun ringing() = ownedAlarmToken(context, label) != null
        suspend fun awaitRing() {
            repeat(450) { if (ringing()) return; delay(200) }
            error("No ringing notification within 90 seconds")
        }
        fun capture(name: String) {
            val directory = context.getExternalFilesDir(null)!!
            for (part in listOf("notification", "activity activities", "activity services", "window", "alarm", "power")) {
                File(directory, "$presentation-${name.removeSuffix(".png")}-${part.replace(' ', '_')}.txt")
                    .writeText(shell("dumpsys $part"))
            }

            File(context.getExternalFilesDir(null), name).outputStream().use {
                checkNotNull(uiAutomation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            if (cleanupOnly) {
                restoreFixture()
                report.putString("stream", "Cleanup requested for the follow-up fixture")
                finish(cleanup.result(code), report)
                return@runBlocking
            }
            check(!marker.exists()) { "Run cleanup for the previous probe first" }
            check(presentation in setOf("off", "on", "foreground", "other", "landscape"))
            check(AlarmService.ringingAlarm.value == null && AlarmService.ringingTimer.value == null) { "A ringer is already active" }
            check(manager.areNotificationsEnabled()) { "Notifications are required" }
            val now = ZonedDateTime.now()
            check(store.alarmsNow().none { alarm -> alarm.nextFire(now)?.toInstant()?.toEpochMilli()?.let { it - System.currentTimeMillis() < 120_000 } == true }) { "User alarm imminent" }
            wasInteractive = context.getSystemService(android.os.PowerManager::class.java).isInteractive
            val launched = startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            main = launched
            check(launched.requestedOrientation == activityOrientation(launched.resources.configuration.smallestScreenWidthDp)) { "Active display orientation policy mismatch" }
            report.putString("orientation", "PASS: active display sw=${launched.resources.configuration.smallestScreenWidthDp}, requestedOrientation=${launched.requestedOrientation}")
            report.putString("permission", "canUseFullScreenIntent=${if (android.os.Build.VERSION.SDK_INT >= 34) manager.canUseFullScreenIntent() else true}, notifications=${manager.areNotificationsEnabled()}, channel=${manager.getNotificationChannel(Notifications.CHANNEL_ALARM)?.importance}")
            val saved = JSONObject().put("snoozeMinutes", store.settingsNow().alarms.snoozeMinutes)
            if (presentation == "landscape") {
                val rotation = shell("wm user-rotation").trim()
                check(rotation == "free" || Regex("lock [0-3]").matches(rotation)) { "Unrecognized rotation: $rotation" }
                saved.put("rotation", rotation)
            }
            val fixtureId = store.nextId()
            marker.writeText(saved.put("id", fixtureId).toString())
            id = fixtureId
            store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = 1)) }
            val alarm = Alarm(id, now.toLocalTime(), label, days = if (presentation == "landscape") java.time.DayOfWeek.entries.toSet() else emptySet(), snoozedUntilMillis = System.currentTimeMillis() + 6000)
            store.updateAlarms { it + alarm }
            AlarmScheduler.schedule(context, alarm)
            when (presentation) {
                "foreground" -> Unit
                "other", "landscape" -> {
                    shell("am start -a android.settings.SETTINGS")
                    if (presentation == "landscape") shell("wm user-rotation lock 1")
                }
                "on" -> { shell("input keyevent KEYCODE_SLEEP"); delay(1000); shell("input keyevent KEYCODE_WAKEUP") }
                else -> shell("input keyevent KEYCODE_SLEEP")
            }
            awaitRing(); delay(2500)
            capture("followup-first-ring.png")
            if (action(uiAutomation.rootInActiveWindow, "Snooze") == null) {
                openedShade = true
                shell("cmd statusbar expand-notifications"); delay(1500)
                capture("followup-shade.png")
            }
            tap("Snooze")
            delay(1500)
            val snoozed = store.alarmsNow().first { it.id == id }
            check(snoozed.enabled && snoozed.snoozedUntilMillis!! > System.currentTimeMillis())
            check(!ringing()) { "Snooze left ringer active" }
            report.putString("snooze", "PASS: screen Snooze tap stopped ringer and persisted future deadline")
            sendStatus(0, Bundle().apply { putString("stream", "Snooze tapped; waiting for actual one-minute re-ring\n") })
            if (presentation in listOf("off", "on")) shell("input keyevent KEYCODE_SLEEP")
            awaitRing(); delay(2500)
            capture("followup-rering.png")
            if (action(uiAutomation.rootInActiveWindow, "Snooze") == null) {
                openedShade = true
                shell("cmd statusbar expand-notifications"); delay(1500)
                capture("followup-rering-shade.png")
            }
            tap("Dismiss"); delay(1500)
            check(!ringing()) { "Dismiss left ringer active" }
            val consumed = store.alarmsNow().first { it.id == id }
            check(consumed.enabled == (presentation == "landscape") && consumed.snoozedUntilMillis == null)
            report.putString("reringDismiss", "PASS: native re-ring delivered; Dismiss stopped notification; expected one-shot/recurring enabled state preserved")
        } catch (e: Throwable) {
            code = Activity.RESULT_CANCELED
            report.putString("failure", e.stackTraceToString())
        } finally {
            if (id >= 0) cleanup.attempt("Restore follow-up fixture") { restoreFixture() }
            if (openedShade) cleanup.attempt("Close notification shade") { shell("cmd statusbar collapse") }
            wasInteractive?.let {
                cleanup.attempt("Restore screen state") { shell("input keyevent " + if (it) "KEYCODE_WAKEUP" else "KEYCODE_SLEEP") }
            }
            cleanup.attempt("Close activity") { runOnMainSync { main?.finish() } }
        }
        finish(cleanup.result(code), report)
    }
}
