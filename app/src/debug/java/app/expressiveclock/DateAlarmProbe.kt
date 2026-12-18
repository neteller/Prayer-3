package app.expressiveclock

import android.app.Activity
import android.app.Instrumentation
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.graphics.Rect
import android.graphics.Bitmap
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.expressiveclock.alarm.*
import app.expressiveclock.core.*
import app.expressiveclock.data.ClockStore
import kotlinx.coroutines.*
import java.time.*
import java.io.File
import org.json.JSONObject

/** Opt-in, debug-only tests; owns temporary IDs and never replaces existing alarm records. */
class DateAlarmProbe : Instrumentation() {
    private var command = "regression"
    private var cleanupId = -1L
    override fun onCreate(arguments: Bundle?) {
        command = arguments?.getString("command") ?: command
        cleanupId = arguments?.getString("cleanupId")?.toLongOrNull() ?: -1L
        super.onCreate(arguments); start()
    }
    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
        uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    private fun scheduled(ids: Set<Long>): Map<Long, Long> {
        val pkg = Regex.escape(targetContext.packageName)
        val intents = shell("dumpsys activity intents")
        val tokens = mutableMapOf<String, Long>()
        val records = Regex("PendingIntentRecord\\{([a-f0-9]+) $pkg broadcastIntent[^}]*\\}([\\s\\S]*?)(?=\\n    #|\\n  \\*|\\z)")
        for (record in records.findAll(intents)) {
            val body = record.groupValues[2]
            if (!body.contains("act=app.expressiveclock.FIRE ")) continue
            val id = Regex("requestCode=(-?\\d+)").find(body)?.groupValues?.get(1)?.toLong() ?: continue
            if (id in ids) tokens[record.groupValues[1]] = id
        }
        val dump = shell("dumpsys alarm")
        val result = mutableMapOf<Long,Long>()
        val alarms = Regex("Alarm\\{[^\\n]*origWhen (\\d+)[^\\n]* $pkg\\}")
        for (alarm in alarms.findAll(dump)) {
            val operation = Regex("operation=PendingIntent\\{[^\\n]*PendingIntentRecord\\{([a-f0-9]+) ")
                .find(dump, alarm.range.last + 1) ?: continue
            if (operation.range.first - alarm.range.last > 2200) continue
            val id = tokens[operation.groupValues[1]] ?: continue
            result[id] = alarm.groupValues[1].toLong()
        }
        return result
    }

    private fun nodes(node: AccessibilityNodeInfo?, match: (AccessibilityNodeInfo) -> Boolean): List<AccessibilityNodeInfo> {
        if (node == null) return emptyList()
        return (if (match(node)) listOf(node) else emptyList()) +
            (0 until node.childCount).flatMap { nodes(node.getChild(it), match) }
    }
    private fun freshRoot(): AccessibilityNodeInfo? {
        if (android.os.Build.VERSION.SDK_INT >= 34) uiAutomation.clearCache()
        return uiAutomation.rootInActiveWindow
    }
    private fun find(text: String, contains: Boolean = false): List<AccessibilityNodeInfo> = nodes(freshRoot()) {
        it.isVisibleToUser && if (contains) {
            it.contentDescription?.toString()?.contains(text) == true || it.text?.toString()?.contains(text) == true
        } else {
            it.text?.toString() == text || it.contentDescription?.toString()?.startsWith(text) == true
        }
    }
    private suspend fun tap(text: String, last: Boolean = false, contains: Boolean = false) {
        var candidates = find(text, contains)
        repeat(20) { if (candidates.isEmpty()) { delay(250); candidates = find(text, contains) } }
        val node = (if (last) candidates.lastOrNull() else candidates.firstOrNull()) ?: error("Missing UI: $text")
        val bounds = Rect().also(node::getBoundsInScreen)
        check(!bounds.isEmpty)
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { delay(900); return }
        val at = SystemClock.uptimeMillis()
        for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(at, SystemClock.uptimeMillis(), kind, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            uiAutomation.injectInputEvent(event, false); event.recycle()
        }
        delay(750)
    }
    private fun capture(name: String) {
        File(targetContext.getExternalFilesDir(null), "date-$name-tree.txt").writeText(
            nodes(uiAutomation.rootInActiveWindow) { true }.joinToString("\n") {
                "${it.className} text=${it.text} desc=${it.contentDescription} visible=${it.isVisibleToUser} clickable=${it.isClickable}"
            })
        File(targetContext.getExternalFilesDir(null), "date-$name.png").outputStream().use {
            checkNotNull(uiAutomation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private suspend fun runAdaptive(
        store: ClockStore, report: Bundle, openEditor: suspend (String) -> Unit,
    ) {
        val ctx = targetContext
        val recurring = "Adaptive recurring test"
        val dated = "Adaptive date test"
        fun editorVisible() = find("Edit Alarm").isNotEmpty()
        suspend fun awaitEditor(shown: Boolean) {
            withTimeout(5000) { while (editorVisible() != shown) delay(100) }
        }
        fun card(label: String) = nodes(freshRoot()) {
            it.isVisibleToUser && it.contentDescription?.toString()?.contains(label) == true
        }.first()
        suspend fun press(label: String, hold: Long = 50) {
            val r = Rect().also(card(label)::getBoundsInScreen)
            val down = SystemClock.uptimeMillis()
            for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind, r.exactCenterX(), r.exactCenterY(), 0)
                uiAutomation.injectInputEvent(e, true); e.recycle()
                if (kind == MotionEvent.ACTION_DOWN) delay(hold)
            }
        }
        suspend fun awaitHardware(markerName: String, status: String) {
            val marker = File(ctx.filesDir, markerName); marker.delete()
            sendStatus(0, Bundle().apply { putString("stream", status + "\n") })
            withTimeout(15 * 60_000L) { while (!marker.exists()) delay(250) }
            marker.delete(); delay(1500)
        }
        if (command == "adaptive-ui") {
            openEditor(recurring); awaitEditor(true); check(find("Drag handle").size == 1)
            tap("Cancel"); awaitEditor(false)
            shell("input swipe 500 1700 500 700 350"); delay(700)
            openEditor(dated); awaitEditor(true)
            withTimeout(5000) { while (nodes(freshRoot()) { it.isEditable && it.text?.toString() == dated }.isEmpty()) delay(100) }
            val field = nodes(freshRoot()) { it.isEditable && it.text?.toString() == dated }.single()
            check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Unsaved adaptive draft")
            }))
            tap("Cancel"); awaitEditor(false)
            openEditor(dated); awaitEditor(true)
            withTimeout(5000) { while (nodes(freshRoot()) { it.isEditable && it.text?.toString() == dated }.isEmpty()) delay(100) }
            shell("input keyevent KEYCODE_BACK"); awaitEditor(false)
            val testId = store.alarmsNow().single { it.label == recurring }.id
            val bounds = Rect().also(card(recurring)::getBoundsInScreen)
            val dp = ctx.resources.displayMetrics.density
            repeat(2) { n ->
                val down = SystemClock.uptimeMillis()
                for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind,
                        bounds.right - 44 * dp, bounds.bottom - 34 * dp, 0)
                    uiAutomation.injectInputEvent(e, true); e.recycle()
                }
                delay(700)
                check(store.alarmsNow().single { it.id == testId }.enabled == (n == 0))
                awaitEditor(false)
            }
            val rapidBounds = Rect().also(card(recurring)::getBoundsInScreen)
            repeat(6) {
                val down = SystemClock.uptimeMillis()
                for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), kind,
                        rapidBounds.exactCenterX(), rapidBounds.exactCenterY(), 0)
                    uiAutomation.injectInputEvent(e, true); e.recycle()
                    if (kind == MotionEvent.ACTION_DOWN) delay(50)
                }
                delay(70)
            }; delay(700)
            check(find("Edit Alarm").size <= 1)
            if (editorVisible()) { tap("Cancel"); awaitEditor(false) }
            press(recurring, 750); delay(400); check(find("Clear selection").isNotEmpty())
            tap("Clear selection"); awaitEditor(false)
            tap(dated, contains = true); awaitEditor(true); capture("adaptive-unfolded")
            awaitHardware("adaptive-fold-continue", "READY_FOLD: unfolded modal Edit, unsaved Cancel, toggle independence, rapid taps and long press passed")
        }
        if (!editorVisible()) {
            sendStatus(0, Bundle().apply { putString("stream", "NOTE: fold/recreation closed editor cleanly; reopening owned fixture\n") })
            openEditor(dated); awaitEditor(true)
        }
        check(find("Edit Alarm").size == 1); check(find("Drag handle").size == 1)
        tap("Cancel"); awaitEditor(false)
        tap(recurring, contains = true); awaitEditor(true); check(find("Drag handle").size == 1)
        tap("Cancel"); tap(recurring, contains = true); awaitEditor(true)
        capture("adaptive-folded")
        awaitHardware("adaptive-unfold-continue", "READY_UNFOLD: folded modal editing passed; sheet open for return transition")
        if (!editorVisible()) {
            sendStatus(0, Bundle().apply { putString("stream", "NOTE: unfold/recreation closed editor cleanly; reopening owned fixture\n") })
            openEditor(recurring); awaitEditor(true)
        }
        check(find("Edit Alarm").size == 1); check(find("Drag handle").size == 1)
        tap("Cancel"); awaitEditor(false)
        capture("adaptive-unfolded-dismissed")
        report.putString("stream", "PASS modal Edit on both layouts, unsaved Cancel, independent toggle, rapid taps, long press, fold/unfold without duplicate editors")
    }

    override fun onStart() = runBlocking {
        val ctx = targetContext
        val store = ClockStore(ctx)
        val report = Bundle()
        val cleanup = AlarmProbeCleanup(report)
        var result = Activity.RESULT_OK
        val ids = mutableSetOf<Long>()
        val createdLabel = "Date create test-${SystemClock.uptimeMillis()}"
        val original = store.alarmsNow()
        var activity: Activity? = null
        var adaptiveOwned = false
        var openedShade = false
        var wasInteractive: Boolean? = null
        val adaptiveMarker = File(ctx.filesDir, "adaptive-editor-test.json")
        val rebootMarker = File(ctx.filesDir, "date-alarm-reboot-test.json")
        val ringMarker = File(ctx.filesDir, "date-alarm-ring-test.json")
        val ringLabel = "Date alarm ringing test"
        val rebootLabel = "Date reboot test"
        suspend fun removeFixtures(fixtureIds: Set<Long>) {
            fixtureIds.forEach { id -> cleanup.attempt("Cancel alarm $id") { AlarmScheduler.cancel(ctx, id) } }
            cleanup.attempt("Remove alarm fixtures") { store.updateAlarms { list -> list.filterNot { it.id in fixtureIds } } }
        }
        suspend fun removePrepared(marker: File, label: String) {
            if (!marker.exists()) return
            val saved = JSONObject(marker.readText())
            val id = saved.getLong("id")
            check(store.alarmsNow().none { it.id == id && it.label != label }) { "Fixture ID belongs to another alarm" }
            cleanup.attempt("Stop fixture ringer") { runOnMainSync { AlarmService.finishAlarm(ownedAlarmToken(ctx, label)) } }
            removeFixtures(setOf(id))
            if (saved.has("snoozeMinutes")) cleanup.attempt("Restore snooze") {
                store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = saved.getInt("snoozeMinutes"))) }
            }
            if (cleanup.result(Activity.RESULT_OK) == Activity.RESULT_OK) check(marker.delete())
        }
        suspend fun removeAdaptive() {
            if (!adaptiveMarker.exists()) return
            val array = JSONObject(adaptiveMarker.readText()).getJSONArray("ids")
            val fixtureIds = (0 until array.length()).map { array.getLong(it) }.toSet()
            removeFixtures(fixtureIds)
            if (cleanup.result(Activity.RESULT_OK) == Activity.RESULT_OK) check(adaptiveMarker.delete())
        }
        suspend fun add(alarm: Alarm): Alarm {
            val a = alarm.copy(id = store.nextId()); ids += a.id
            store.updateAlarms { it + a }; AlarmScheduler.schedule(ctx, a)
            return a
        }
        suspend fun own(id: Long) = store.alarmsNow().single { it.id == id }
        fun ringing() = AlarmService.ringingAlarm.value != null
        fun ownedRinging() = ownedAlarmToken(ctx, ringLabel) != null
        suspend fun awaitRing() {
            repeat(1000) { if (ownedRinging()) return; delay(200) }
            error("No native ringing notification")
        }
        suspend fun openEditor(label: String) {
            shell("cmd statusbar collapse")
            if (activity == null) activity = startActivitySync(
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_ALARMS),
            )
            delay(1500)
            repeat(6) {
                if (find(label, true).isNotEmpty()) { tap(label, contains = true); return }
                shell("input swipe 500 1700 500 700 300"); delay(500)
            }
            error("Temporary card not visible")
        }
        try {
            if (cleanupId >= 0 || command in setOf("cleanup", "adaptive-cleanup", "ring-cleanup")) {
                when {
                    cleanupId >= 0 -> {
                        check(store.alarmsNow().none { it.id == cleanupId && it.label != "Date scheduling test" })
                        removeFixtures(setOf(cleanupId))
                    }
                    command == "cleanup" -> removePrepared(rebootMarker, rebootLabel)
                    command == "ring-cleanup" -> removePrepared(ringMarker, ringLabel)
                    else -> removeAdaptive()
                }
                report.putString("stream", "Cleanup requested for the date alarm fixture")
                finish(cleanup.result(result), report)
                return@runBlocking
            }
            if (command == "adaptive-prepare") {
                check(!adaptiveMarker.exists()) { "Run adaptive-cleanup first" }
                val a = Alarm(store.nextId(), LocalTime.of(7, 30), "Adaptive recurring test",
                    days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), enabled = false)
                val b = Alarm(store.nextId(), LocalTime.of(8, 15), "Adaptive date test",
                    specificDate = LocalDate.now().plusDays(2), enabled = false)
                adaptiveMarker.writeText(JSONObject().put("ids", org.json.JSONArray(listOf(a.id, b.id))).toString())
                try { store.updateAlarms { it + a + b } } catch (error: Exception) {
                    removeAdaptive()
                    throw error
                }
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "Prepared disabled fixtures ${a.id}, ${b.id}") })
                return@runBlocking
            }
            check(!ringing() && AlarmService.ringingTimer.value == null) { "A ringer is already active" }
            val now = ZonedDateTime.now()
            check(original.none { a -> a.nextFire(now)?.toInstant()?.toEpochMilli()?.let { it - System.currentTimeMillis() < 15 * 60_000L } == true }) { "Personal alarm imminent; refused" }
            if (command == "prepare") {
                check(!rebootMarker.exists()) { "Run cleanup for the previous fixture first" }
                val due = now.plusMinutes(8).withSecond(0).withNano(0)
                val id = store.nextId()
                val alarm = Alarm(id, due.toLocalTime(), rebootLabel, specificDate = due.toLocalDate())
                rebootMarker.writeText(JSONObject().put("id", id).put("at", due.toInstant().toEpochMilli()).toString())
                try {
                    store.updateAlarms { it + alarm }
                    AlarmScheduler.schedule(ctx, alarm)
                    check(scheduled(setOf(id))[id] == due.toInstant().toEpochMilli())
                } catch (error: Exception) {
                    removePrepared(rebootMarker, rebootLabel)
                    throw error
                }
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream", "PREPARED date id=$id at=$due") })
                return@runBlocking
            }
            when (command) {
                "adaptive-ui", "adaptive-folded" -> {
                    check(adaptiveMarker.exists()) { "Run adaptive-prepare first" }
                    adaptiveOwned = true
                    if (command == "adaptive-folded") {
                        activity = startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_ALARMS))
                    }
                    runAdaptive(store, report, ::openEditor)
                }
                "new-ui" -> {
                    val label = createdLabel
                    activity = startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(Notifications.EXTRA_TAB, Notifications.TAB_ALARMS))
                    delay(1500); shell("cmd statusbar collapse"); tap("Add alarm")
                    tap("Schedule alarm"); tap("Done")
                    val edit = nodes(uiAutomation.rootInActiveWindow) { it.isEditable }.single()
                    val bounds = Rect().also(edit::getBoundsInScreen)
                    val time = SystemClock.uptimeMillis()
                    for (kind in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val e = MotionEvent.obtain(time, SystemClock.uptimeMillis(), kind, bounds.exactCenterX(), bounds.exactCenterY(), 0)
                        uiAutomation.injectInputEvent(e, true); e.recycle()
                    }
                    delay(500)
                    val field = nodes(uiAutomation.rootInActiveWindow) { it.isEditable }.single()
                    check(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, label)
                    }))
                    delay(500); shell("input keyevent KEYCODE_BACK"); delay(500)
                    capture("new-selected"); tap("Save"); delay(800)
                    val created = store.alarmsNow().single { it.label == label && original.none { old -> old.id == it.id } }
                    ids += created.id
                    check(created.specificDate == now.toLocalDate().plusDays(1) && created.days.isEmpty())
                    check(scheduled(setOf(created.id))[created.id] == created.nextFire(ZonedDateTime.now())!!.toInstant().toEpochMilli())
                    report.putString("stream", "PASS New Alarm UI creates tomorrow's date with exact native schedule\n")
                }
                "ui" -> {
                    val label = "Date scheduling test"
                    val a = add(Alarm(0, now.plusHours(1).toLocalTime().withSecond(0).withNano(0), label, days = setOf(DayOfWeek.MONDAY)))
                    openEditor(label); capture("default"); tap("Schedule alarm"); capture("picker"); tap("Cancel"); tap("Save")
                    check(own(a.id).days == setOf(DayOfWeek.MONDAY) && own(a.id).specificDate == null)
                    openEditor(label); tap("Schedule alarm"); tap("Done"); capture("selected")
                    tap("Save")
                    check(own(a.id).specificDate == now.toLocalDate().plusDays(1) && own(a.id).days.isEmpty())
                    capture("card")
                    openEditor(label); capture("reopened"); tap(DayOfWeek.MONDAY.getDisplayName(java.time.format.TextStyle.NARROW, ctx.resources.configuration.locales[0])); tap("Save")
                    check(own(a.id).specificDate == null && own(a.id).days == setOf(DayOfWeek.MONDAY))
                    openEditor(label); tap("Schedule alarm"); tap("Done"); tap("Cancel", last = true); tap("Save")
                    check(own(a.id).specificDate == null && own(a.id).days.isEmpty())
                    store.updateAlarms { list -> list.map { if (it.id == a.id) it.copy(time = LocalTime.MIDNIGHT,
                        specificDate = now.toLocalDate(), enabled = false) else it } }
                    AlarmScheduler.cancel(ctx, a.id)
                    openEditor(label); capture("past-error")
                    check(find("Choose a future date or time.", true).isNotEmpty())
                    tap("Save")
                    check(find("Choose a future date or time.", true).isNotEmpty())
                    check(!own(a.id).enabled)
                    tap("Cancel")
                    report.putString("stream", "PASS UI: picker Cancel preserves weekdays; tomorrow default; date persistence/reopen; date/weekday switching; clear to once; past time inline error and blocked Save\n")
                }
                "ring", "ring-recurring" -> {
                    wasInteractive = ctx.getSystemService(android.os.PowerManager::class.java).isInteractive
                    check(ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) { "Notifications are required" }
                    check(!ringMarker.exists()) { "Run ring-cleanup for the previous fixture first" }
                    val due = now.plusMinutes(2).withSecond(0).withNano(0)
                    val recurring = command == "ring-recurring"
                    val a = Alarm(store.nextId(), due.toLocalTime(), ringLabel,
                        days = if (recurring) DayOfWeek.entries.toSet() else emptySet(),
                        specificDate = if (recurring) null else due.toLocalDate())
                    ringMarker.writeText(JSONObject().put("id", a.id)
                        .put("snoozeMinutes", store.settingsNow().alarms.snoozeMinutes).toString())
                    ids += a.id
                    store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = 1)) }
                    store.updateAlarms { it + a }
                    AlarmScheduler.schedule(ctx, a)
                    check(scheduled(setOf(a.id))[a.id] == due.toInstant().toEpochMilli())
                    sendStatus(0, Bundle().apply { putString("stream", "Date alarm id=${a.id} scheduled at $due\n") })
                    shell("input keyevent KEYCODE_SLEEP")
                    awaitRing(); delay(2500); capture("first-ring")
                    if (find("Snooze").isEmpty()) { openedShade = true; shell("cmd statusbar expand-notifications"); delay(1000) }
                    tap("Snooze"); delay(1000)
                    val snoozed = own(a.id)
                    check(!ringing() && snoozed.enabled && snoozed.specificDate == a.specificDate)
                    check(scheduled(setOf(a.id))[a.id] == snoozed.snoozedUntilMillis)
                    sendStatus(0, Bundle().apply { putString("stream", "Snooze stopped sound; exact snoozed identity/trigger verified; waiting for re-ring\n") })
                    shell("input keyevent KEYCODE_SLEEP")
                    awaitRing(); delay(2500); capture("rering")
                    if (find("Dismiss").isEmpty()) { openedShade = true; shell("cmd statusbar expand-notifications"); delay(1000) }
                    tap("Dismiss"); delay(1200)
                    val fired = own(a.id)
                    check(!ringing() && fired.enabled == recurring && fired.specificDate == a.specificDate && fired.time == a.time)
                    if (recurring) check(scheduled(setOf(a.id))[a.id] == fired.nextFire(ZonedDateTime.now())!!.toInstant().toEpochMilli())
                    else check(scheduled(setOf(a.id)).isEmpty())
                    report.putString("stream", "PASS actual alarm (recurring=$recurring): exact initial trigger, Snooze trigger/re-ring, Dismiss and consumed state retained original date/time\n")
                }
                "regression" -> {
                    val dates = listOf(
                        Alarm(0, now.plusHours(3).toLocalTime().withSecond(0).withNano(0), "Date restoration", specificDate = now.toLocalDate().plusDays(1)),
                        Alarm(0, LocalTime.of(6, 30), "Months ahead", specificDate = now.toLocalDate().plusMonths(6)),
                        Alarm(0, LocalTime.of(7, 0), "Disabled date", specificDate = now.toLocalDate().plusDays(2), enabled = false),
                        Alarm(0, LocalTime.of(8, 0), "Dismissed date", specificDate = now.toLocalDate().plusDays(2), skippedOccurrenceDate = now.toLocalDate().plusDays(2)),
                        Alarm(0, LocalTime.of(9, 0), "Expired date", specificDate = now.toLocalDate().minusDays(1)),
                        Alarm(0, LocalTime.of(10, 0), "Legacy weekly", days = DayOfWeek.entries.toSet()),
                    )
                    val fixtures = dates.map { add(it) }
                    val loaded = ClockStore(ctx).alarmsNow().filter { it.id in ids }
                    check(loaded == fixtures)
                    repeat(3) {
                        BootReceiver().reschedule(ctx)
                        val expected = fixtures.mapNotNull { a -> a.nextFire(ZonedDateTime.now())?.let { a.id to it.toInstant().toEpochMilli() } }.toMap()
                        check(scheduled(ids) == expected) { "Actual system schedules do not match persisted date/recurring identities" }
                    }
                    val zone = ZoneId.of("Pacific/Honolulu")
                    fixtures.forEach { AlarmScheduler.schedule(ctx, it, zone) }
                    val zoned = fixtures.mapNotNull { a -> a.nextFire(ZonedDateTime.now(zone))?.let { a.id to it.toInstant().toEpochMilli() } }.toMap()
                    check(scheduled(ids) == zoned)
                    val expiredFixture = fixtures[4]
                    val staleAt = expiredFixture.specificDateTime(ZoneId.systemDefault())!!.toInstant().toEpochMilli()
                    ctx.sendBroadcast(Intent(ctx, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_FIRE)
                        .putExtra(AlarmReceiver.EXTRA_ID, expiredFixture.id).putExtra(UpcomingAlarm.AT, staleAt))
                    delay(1200)
                    check(!ringing() && !own(expiredFixture.id).enabled && own(expiredFixture.id).specificDate == expiredFixture.specificDate)
                    val owner = androidx.lifecycle.ViewModelStore()
                    val vm = androidx.lifecycle.ViewModelProvider(owner,
                        androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(ctx.applicationContext as android.app.Application))[
                            app.expressiveclock.ui.ClockViewModel::class.java]
                    try {
                        delay(1200)
                        val future = own(fixtures[0].id)
                        var rejected = false
                        vm.saveAlarm(future.copy(specificDate = now.toLocalDate(), time = LocalTime.MIDNIGHT),
                            onInvalid = { rejected = true }).join()
                        check(rejected && own(future.id) == future) { "VM admitted past date" }
                        vm.saveAlarm(future.copy(days = DayOfWeek.entries.toSet())).join()
                        check(own(future.id).days.isEmpty())
                        val expired = fixtures[4]
                        store.updateAlarms { list -> list.map { if (it.id == expired.id) it.copy(enabled = false) else it } }
                        rejected = false
                        vm.toggleAlarm(expired.id, onInvalid = { rejected = true }).join()
                        check(rejected && !own(expired.id).enabled) { "VM re-armed expired date" }
                        vm.toggleAlarm(fixtures[2].id).join()
                        val rearmed = own(fixtures[2].id)
                        check(rearmed.enabled && scheduled(setOf(rearmed.id))[rearmed.id] == rearmed.nextFire(ZonedDateTime.now())!!.toInstant().toEpochMilli())
                        store.updateAlarms { list -> list.map { if (it.id == future.id) it.copy(enabled = true,
                            skippedOccurrenceDate = future.specificDate) else it } }
                        vm.toggleAlarm(future.id).join()
                        check(own(future.id).enabled && own(future.id).skippedOccurrenceDate == null)
                        check(scheduled(setOf(future.id))[future.id] == own(future.id).nextFire(ZonedDateTime.now())!!.toInstant().toEpochMilli())
                        val at = future.nextFire(ZonedDateTime.now())!!.toInstant().toEpochMilli()
                        ctx.sendBroadcast(Intent(ctx, AlarmReceiver::class.java).setAction(UpcomingAlarm.SKIP)
                            .putExtra(AlarmReceiver.EXTRA_ID, future.id).putExtra(UpcomingAlarm.AT, at))
                        delay(1200)
                        check(!own(future.id).enabled && own(future.id).specificDate == future.specificDate)
                        check(scheduled(setOf(future.id)).isEmpty())
                    } finally { runOnMainSync { owner.clear() } }
                    check(store.alarmsNow().filterNot { it.id in ids } == original) { "Existing records changed" }
                    report.putString("stream", "PASS expired queued fire rejected; VM save/re-arm rejection and normalization; future re-arm exact trigger; upcoming Dismiss consumes date; actual AlarmManager IDs and epochs: tomorrow, six months, disabled, dismissed, expired, legacy recurrence; three restorations; explicit scheduling-zone comparison\n")
                }
                else -> error("Unknown command: $command")
            }
        } catch (e: Throwable) {
            result = Activity.RESULT_CANCELED
            report.putString("failure", e.stackTraceToString())
            cleanup.attempt("Capture failure") { capture("failure") }
        } finally {
            if (ids.isNotEmpty() && command in setOf("ring", "ring-recurring")) {
                cleanup.attempt("Restore ringing fixture") { removePrepared(ringMarker, ringLabel) }
            }
            if (command == "new-ui") cleanup.attempt("Find newly saved fixture") {
                ids += store.alarmsNow().filter { it.label == createdLabel && it.id !in original.map(Alarm::id) }.map(Alarm::id)
            }
            if (ids.isNotEmpty()) removeFixtures(ids)
            if (adaptiveOwned) cleanup.attempt("Remove adaptive fixtures") { removeAdaptive() }
            if (adaptiveOwned) cleanup.attempt("Remove hardware handoff markers") {
                for (name in listOf("adaptive-fold-continue", "adaptive-unfold-continue")) {
                    val marker = File(ctx.filesDir, name)
                    if (marker.exists()) check(marker.delete())
                }
            }
            if (openedShade) cleanup.attempt("Close notification shade") { shell("cmd statusbar collapse") }
            wasInteractive?.let {
                cleanup.attempt("Restore screen state") { shell("input keyevent " + if (it) "KEYCODE_WAKEUP" else "KEYCODE_SLEEP") }
            }
            cleanup.attempt("Close activity") { runOnMainSync { activity?.finish() } }
        }
        finish(cleanup.result(result), report)
    }
}
