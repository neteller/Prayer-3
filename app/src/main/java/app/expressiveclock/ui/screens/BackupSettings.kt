package app.expressiveclock.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.expressiveclock.alarm.AlarmScheduler
import app.expressiveclock.data.ClockBackup
import app.expressiveclock.data.ClockBackupCodec
import app.expressiveclock.data.ClockStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun BackupSettings() {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val store = remember(context) { ClockStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<ClockBackup?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun runBackup(error: String, work: suspend () -> Unit) {
        if (busy) return
        scope.launch {
            busy = true
            try {
                work()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (exception: Exception) {
                android.util.Log.w("ClockBackup", error, exception)
                Toast.makeText(context, error, Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runBackup("Couldn’t export the backup.") {
            withContext(Dispatchers.IO) {
                val text = ClockBackupCodec.encode(store.backupSnapshot())
                checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
            }
            Toast.makeText(context, "Backup saved", Toast.LENGTH_SHORT).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runBackup("Couldn’t read this backup. Check that the file is intact and the version is supported.") {
            pending = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(uri)).use(ClockBackupCodec::read)
            }
        }
    }

    SettingsNavigateRow(
        icon = Icons.Outlined.Save,
        title = "Export backup",
        subtitle = "Save your clocks and preferences to a file",
        onClick = { if (!busy) export.launch("Expressive Clock backup.json") },
    )
    SettingsDivider()
    SettingsNavigateRow(
        icon = Icons.Outlined.Save,
        title = "Restore backup",
        subtitle = "Import a previously saved backup",
        onClick = { if (!busy) import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
    )

    pending?.let { backup ->
        val timing = if (AlarmScheduler.canScheduleExact(context)) "" else
            "\n\nExact alarm permission is off. Android may deliver restored alarms late."
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Replace data with this backup?") },
            text = {
                Text(
                    "This replaces your settings, alarms, timer presets and saved cities with the contents of the file. " +
                        "Active countdowns, the stopwatch and placed widgets stay as they are. " +
                        "Imported widget styles will be available in the editor. " +
                        "Missing custom sounds use the default, and past dated alarms stay off." + timing,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    runBackup("Couldn’t finish restoring the backup. Check your alarm settings.") {
                        withContext(Dispatchers.IO) { store.restoreBackup(backup) }
                        Toast.makeText(context, "Backup restored", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Replace and restore") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
}
