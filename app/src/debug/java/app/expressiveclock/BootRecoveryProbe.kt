package app.expressiveclock

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import app.expressiveclock.alarm.AlarmService
import app.expressiveclock.alarm.AlarmScheduler
import app.expressiveclock.alarm.BootReceiver
import app.expressiveclock.data.ClockStore
import app.expressiveclock.core.Alarm
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.time.*

/** Opt-in device tests. Own IDs only; never replace the user's saved alarm list. */
class BootRecoveryProbe : Instrumentation() {
    private var command = "regression"
    private var minutes = 8L
    override fun onCreate(arguments: Bundle?) {
        command = arguments?.getString("command") ?: command
        minutes = arguments?.getString("minutes")?.toLongOrNull()?.coerceIn(4,30) ?: minutes
        super.onCreate(arguments); start()
    }
    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
        uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    /** Join actual system AlarmManager records to PendingIntent request codes (alarm identities). */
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
    override fun onStart() = runBlocking {
        val report = Bundle(); var code = Activity.RESULT_OK
        val store = ClockStore(targetContext)
        val marker = File(targetContext.filesDir, "boot-recovery-test.json")
        val cleanup = AlarmProbeCleanup(report)
        suspend fun removePrepared() {
            if (!marker.exists()) return
            val saved = JSONObject(marker.readText())
            val id = saved.getLong("id")
            val label = "BootRecovery-$id"
            check(store.alarmsNow().none { it.id == id && it.label != label }) { "Fixture ID belongs to another alarm" }
            cleanup.attempt("Stop fixture ringer") { runOnMainSync { AlarmService.finishAlarm(ownedAlarmToken(targetContext, label)) } }
            cleanup.attempt("Cancel fixture schedule") { AlarmScheduler.cancel(targetContext, id) }
            cleanup.attempt("Remove fixture") { store.updateAlarms { list -> list.filterNot { it.id == id } } }
            cleanup.attempt("Restore snooze duration") {
                store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = saved.getInt("snoozeMinutes"))) }
            }
            if (cleanup.result(Activity.RESULT_OK) == Activity.RESULT_OK) check(marker.delete())
        }
        try {
            when(command) {
                "prepare" -> {
                    check(!marker.exists()) { "Clean up the previous probe first" }
                    val now = ZonedDateTime.now()
                    check(store.alarmsNow().none { it.nextFire(now)?.let { t -> t.isBefore(now.plusMinutes(minutes+3)) } == true }) { "Personal alarm imminent; test refused" }
                    val id = store.nextId()
                    val due = now.plusMinutes(minutes).withSecond(0).withNano(0)
                    val alarm = Alarm(id,due.toLocalTime(),"BootRecovery-$id")
                    val originalMinutes = store.settingsNow().alarms.snoozeMinutes
                    marker.writeText(JSONObject().put("id",id).put("at",due.toInstant().toEpochMilli())
                        .put("snoozeMinutes",originalMinutes).toString())
                    try {
                        store.update { it.copy(alarms = it.alarms.copy(snoozeMinutes = 1)) }
                        store.updateAlarms { it + alarm }
                        AlarmScheduler.schedule(targetContext, alarm)
                        check(scheduled(setOf(id))[id] == due.toInstant().toEpochMilli()) { "System schedule mismatch before reboot" }
                    } catch (error: Exception) {
                        removePrepared()
                        throw error
                    }
                    report.putString("stream", "PREPARED id=$id at=${due.toInstant().toEpochMilli()} local=$due; snooze=1 minute\n")
                }
                "cleanup" -> {
                    removePrepared()
                    report.putString("stream", "Cleanup requested for the prepared reboot fixture\n")
                }
                "regression" -> {
                    val original = store.alarmsNow()
                    val ids = (1..5).map { store.nextId() }
                    val now = ZonedDateTime.now().withSecond(0).withNano(0)
                    val one = Alarm(ids[0],now.plusHours(2).toLocalTime(),"Recovery regression one")
                    val recurring = Alarm(ids[1],now.plusHours(3).toLocalTime(),"Recovery regression repeat",DayOfWeek.entries.toSet())
                    val disabled = Alarm(ids[2],now.plusHours(4).toLocalTime(),"Recovery regression disabled",enabled=false)
                    val skipBase = Alarm(ids[3],now.plusHours(5).toLocalTime(),"Recovery regression skipped",DayOfWeek.entries.toSet())
                    val skipped = skipBase.copy(skippedOccurrenceDate=skipBase.nextFire(now)!!.toLocalDate())
                    val consumedBase = Alarm(ids[4],now.plusHours(6).toLocalTime(),"Recovery regression consumed")
                    val consumed = consumedBase.copy(skippedOccurrenceMillis=consumedBase.nextFire(now)!!.toInstant().toEpochMilli())
                    val fixtures = listOf(one,recurring,disabled,skipped,consumed)
                    try {
                        store.updateAlarms { it + fixtures }
                        val persisted = ClockStore(targetContext).alarmsNow().filter { it.id in ids }
                        check(persisted==fixtures) { "User alarm fixture round trip changed" }
                        val expected = fixtures.mapNotNull { a -> a.nextFire(now)?.let { a.id to it.toInstant().toEpochMilli() } }.toMap()
                        repeat(3) {
                            BootReceiver().reschedule(targetContext)
                            check(scheduled(ids.toSet())==expected) { "Restoration identity/trigger mismatch: ${scheduled(ids.toSet())} != $expected" }
                        }
                        val zone=ZoneId.of("Pacific/Honolulu")
                        fixtures.forEach { AlarmScheduler.schedule(targetContext,it,zone) }
                        val zonedNow=ZonedDateTime.now(zone)
                        val zoned=fixtures.mapNotNull { a -> a.nextFire(zonedNow)?.let { a.id to it.toInstant().toEpochMilli() } }.toMap()
                        check(scheduled(ids.toSet())==zoned) { "Timezone schedules mismatch" }
                        check(store.alarmsNow().filterNot { it.id in ids }==original) { "Existing records changed" }
                        report.putString("stream", "PASS actual AlarmManager identities/triggers: one-shot, recurring, disabled, skipped date, consumed occurrence; 3 repeated restorations; explicit scheduling zone=$zone; saved alarms preserved\n")
                    } finally {
                        ids.forEach { id -> cleanup.attempt("Cancel alarm $id") { AlarmScheduler.cancel(targetContext, id) } }
                        cleanup.attempt("Remove regression fixtures") { store.updateAlarms { list -> list.filterNot { it.id in ids } } }
                    }
                }
                else -> error("Unknown command: $command")
            }
        } catch(e:Throwable) { code=Activity.RESULT_CANCELED; report.putString("stream",e.stackTraceToString()) }
        finish(cleanup.result(code), report)
    }
}
