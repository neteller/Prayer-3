package app.expressiveclock

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import app.expressiveclock.core.Alarm
import app.expressiveclock.data.WeekStart
import app.expressiveclock.ui.responsive.LocalAppWindowSizeInfo
import app.expressiveclock.ui.responsive.rememberAppWindowSizeInfo
import app.expressiveclock.ui.screens.AlarmsScreen
import app.expressiveclock.ui.theme.ClockTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Opt-in visual fixture: real cards, in-memory state only; never reads or schedules alarms. */
class AlarmCardTransitionProbeActivity : ComponentActivity() {
    private var alarms by mutableStateOf(listOf(
        Alarm(-1, LocalTime.of(7, 30), "Enabled visual fixture", days = weekdays),
        Alarm(-2, LocalTime.of(8, 15), "Disabled visual fixture", days = weekdays, enabled = false),
    ))
    private var selectedId by mutableStateOf<Long?>(null)
    private var sequence: Job? = null
    private var sheet by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            ClockTheme {
                CompositionLocalProvider(LocalAppWindowSizeInfo provides rememberAppWindowSizeInfo()) {
                    if (sheet == "new") app.expressiveclock.ui.sheets.NewAlarmPickerSheet(
                        alarms.first(), WeekStart.MONDAY, { sheet = null }, { _, onSaved -> onSaved() })
                    if (sheet == "edit") app.expressiveclock.ui.sheets.AlarmEditSheet(
                        alarms.first(), WeekStart.MONDAY, { sheet = null }, { sheet = null }, null,
                        onCancelStarted = { selectedId = null })
                    Surface {
                        AlarmsScreen(
                            alarms = alarms, weekStart = WeekStart.MONDAY,
                            editingAlarm = alarms.firstOrNull { it.id == selectedId },
                            widePane = rememberAppWindowSizeInfo().isExpanded,
                            onToggle = { id -> alarms = alarms.map { if (it.id == id) it.copy(enabled = !it.enabled) else it } },
                            onEdit = { alarm -> setDate(!alarm.hasSpecificDate, alarm.id) },
                            contentPadding = PaddingValues(top = 40.dp, bottom = 24.dp),
                        )
                    }
                }
            }
        }
        runCommand(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        runCommand(intent)
    }

    private fun setDate(date: Boolean, id: Long? = null) {
        alarms = alarms.map {
            if (id == null || it.id == id) it.copy(
                specificDate = if (date) LocalDate.now().plusDays(2) else null,
                days = if (date) emptySet() else weekdays,
            ) else it
        }
        Log.i("CardTransitionProbe", "mode=${if (date) "date" else "weekdays"} id=$id")
    }

    private fun runCommand(intent: Intent) {
        sequence?.cancel()
        intent.getStringExtra("select")?.let {
            selectedId = when (it) { "first" -> -1L; "second" -> -2L; else -> null }
        }
        intent.getStringExtra("sheet")?.let { sheet = it }
        intent.getStringExtra("date")?.let { date ->
            runCatching { LocalDate.parse(date) }.onSuccess { parsed ->
                alarms = alarms.map { it.copy(specificDate = parsed, days = emptySet()) }
            }.onFailure { Log.w("CardTransitionProbe", "Ignoring invalid ISO date", it) }
        }
        when (intent.getStringExtra("mode")) {
            "date" -> setDate(true)
            "weekdays" -> setDate(false)
            "rapid" -> sequence = lifecycleScope.launch {
                repeat(40) { setDate(it % 2 == 0); delay(55) }
                setDate(true)
            }
        }
    }

    companion object {
        private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
    }
}
