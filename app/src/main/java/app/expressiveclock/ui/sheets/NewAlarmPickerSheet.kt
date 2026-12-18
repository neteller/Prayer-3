package app.expressiveclock.ui.sheets

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.expressiveclock.core.Alarm
import app.expressiveclock.data.WeekStart
import app.expressiveclock.data.order
import kotlinx.coroutines.launch
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewAlarmPickerSheet(
    initial: Alarm,
    weekStart: WeekStart,
    onDismiss: () -> Unit,
    onSave: (Alarm, onSaved: () -> Unit) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    fun finishClose(dismissKeyboard: suspend () -> Unit) {
        scope.launch {
            try {
                dismissKeyboard()
                sheetState.hide()
            } finally {
                onDismiss()
            }
        }
    }
    val context = LocalContext.current
    val is24Hour = app.expressiveclock.ui.LocalAlarmCards24Hour.current

    var hour by rememberSaveable { mutableStateOf(initial.time.hour) }
    var minute by rememberSaveable { mutableStateOf(initial.time.minute) }
    var pm by rememberSaveable { mutableStateOf(initial.time.hour >= 12) }
    var editingHour by rememberSaveable { mutableStateOf(true) }
    var label by rememberSaveable { mutableStateOf(initial.label.ifBlank { "Alarm" }) }
    var dayMask by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initial.days.fold(0) { mask, d -> mask or (1 shl d.ordinal) }) }
    val days = java.time.DayOfWeek.entries.filter { dayMask and (1 shl it.ordinal) != 0 }.toSet()
    var dateText by rememberSaveable { mutableStateOf(initial.specificDate?.toString() ?: initial.invalidSpecificDate) }
    val specificDate = dateText?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
    var vibrate by rememberSaveable { mutableStateOf(initial.vibrate) }
    var soundUri by rememberSaveable { mutableStateOf(initial.soundUri) }

    val openSoundSelector = rememberAlarmSoundSelector(soundUri) { soundUri = it }

    val soundLabel by androidx.compose.runtime.produceState(initialValue = "Default", key1 = soundUri, key2 = context) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            app.expressiveclock.ui.sheets.alarmSoundTitle(context, soundUri)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!closing) onDismiss() },
        sheetState = sheetState,
        modifier = Modifier.alarmEditorImeLift(),
        contentWindowInsets = { WindowInsets.navigationBars },
        shape = AlarmSheetShape,
        dragHandle = null,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
    ) {
        val dismissKeyboard = rememberAlarmKeyboardDismissal()
        AlarmEditorDragHandle(sheetState) { if (!closing) onDismiss() }
        AlarmPickerSheetContent(
            modal = true,
            title = "New Alarm",
            hour = hour,
            minute = minute,
            is24Hour = is24Hour,
            pm = pm,
            editingHour = editingHour,
            label = label,
            days = days,
            weekOrder = weekStart.order(systemFirstDay()),
            vibrate = vibrate,
            soundLabel = soundLabel,
            specificDate = specificDate,
            invalidSpecificDate = dateText != null && specificDate == null,
            onSpecificDateChange = { date ->
                dateText = date?.toString()
                if (date != null || initial.hasSpecificDate) dayMask = 0
            },
            showDelete = false,
            onHourChange = { hour = it; pm = it >= 12 },
            onMinuteChange = { minute = it },
            onPmChange = { pm = it; hour = hour % 12 + if (it) 12 else 0 },
            onEditingHourChange = { editingHour = it },
            onLabelChange = { label = it },
            onToggleDay = { day ->
                dayMask = if (dateText != null) (1 shl day.ordinal) else dayMask xor (1 shl day.ordinal)
                dateText = null
            },
            onVibrateChange = { vibrate = it },
            onSoundClick = openSoundSelector,
            actionsEnabled = !closing,
            onCancel = {
                if (!closing) {
                    closing = true
                    finishClose(dismissKeyboard)
                }
            },
            onSave = save@{
                if (closing) return@save
                val saveHour = if (is24Hour) hour else if (pm) (hour % 12) + 12 else hour % 12
                val updated = initial.copy(
                    time = LocalTime.of(saveHour, minute),
                    label = label.trim(),
                    days = days,
                    specificDate = specificDate,
                    invalidSpecificDate = dateText?.takeIf { specificDate == null },
                    enabled = true,
                    vibrate = vibrate,
                    soundUri = soundUri,
                )
                closing = true
                // Submit the draft before keyboard dismissal or any sheet animation.
                onSave(updated) { finishClose(dismissKeyboard) }
            },
            onDelete = {},
        )
    }
}
