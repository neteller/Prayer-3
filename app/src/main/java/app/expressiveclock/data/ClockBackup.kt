package app.expressiveclock.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.expressiveclock.core.Alarm
import app.expressiveclock.core.WorldCity
import java.io.InputStream
import java.time.ZonedDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal data class ClockBackup(
    val settings: ClockSettings,
    val alarms: List<Alarm>,
    val cities: List<WorldCity>,
    val widgetStyles: List<WidgetConfig> = emptyList(),
) {
    fun forRestore(now: ZonedDateTime, availableSound: (String) -> Boolean): ClockBackup {
        fun sound(uri: String?) = uri?.takeIf { it == SILENT || availableSound(it) }
        return copy(
            settings = settings.copy(timers = settings.timers.copy(soundUri = sound(settings.timers.soundUri))),
            alarms = alarms.map { original ->
                val alarm = original.copy(
                    soundUri = sound(original.soundUri),
                    snoozedUntilMillis = null,
                    skippedOccurrenceMillis = null,
                    skippedOccurrenceDate = null,
                )
                if (alarm.enabled && alarm.nextFire(now) == null) alarm.copy(enabled = false) else alarm
            },
        )
    }
}

internal object ClockBackupCodec {
    private const val FORMAT = "Expressive Clock"
    private const val VERSION = 1
    private const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_RECORDS = 1000

    fun encode(backup: ClockBackup): String = JSONObject()
        .put("format", FORMAT)
        .put("version", VERSION)
        .put("settings", JSONObject(settingsPreferences(backup.settings).asMap().mapKeys { it.key.name }))
        .put("alarms", JSONArray(encodeAlarms(backup.alarms.map {
            it.copy(snoozedUntilMillis = null, skippedOccurrenceMillis = null, skippedOccurrenceDate = null)
        })))
        .put("cities", JSONArray(encodeCities(backup.cities)))
        .put("widgetStyles", JSONArray().apply {
            backup.widgetStyles.distinct().forEach { put(JSONObject(encodeWidgetConfig(it))) }
        })
        .toString(2)

    fun read(input: InputStream): ClockBackup {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_BYTES) { "This backup is too large." }
            output.write(buffer, 0, count)
        }
        return decode(output.toString(Charsets.UTF_8.name()))
    }

    fun decode(text: String): ClockBackup {
        val reader = JSONTokener(text)
        val root = reader.nextValue() as? JSONObject
        require(root != null && reader.nextClean() == '\u0000' && root.opt("format") == FORMAT) {
            "Choose an Expressive Clock backup."
        }
        require(root.opt("version") == VERSION) { "This backup version is unsupported." }

        val rawSettings = root.getJSONObject("settings")
        val defaults = settingsPreferences(ClockSettings(timers = TimerSettings(soundUri = SILENT)))
        val preferences = mutablePreferencesOf()
        val optionalKeys = setOf(
            "timerSound",
            "stopwatchShowHours",
            timerPresetIdsKey.name,
            "updateRepo",
            "updateAutoCheck",
            "updateLastCheckMillis",
            "updateNotifiedTag",
            "updateLastSeenVersionCode",
        )
        defaults.asMap().forEach { (key, example) ->
            val optionalKey = key.name in optionalKeys
            if (optionalKey && !rawSettings.has(key.name)) return@forEach
            val value = rawSettings.get(key.name)
            when (example) {
                is String -> {
                    require(value is String)
                    preferences[stringPreferencesKey(key.name)] = value
                }
                is Boolean -> {
                    require(value is Boolean)
                    preferences[androidx.datastore.preferences.core.booleanPreferencesKey(key.name)] = value
                }
                is Int -> {
                    require(value is Int)
                    preferences[androidx.datastore.preferences.core.intPreferencesKey(key.name)] = value
                }
                is Long -> {
                    require(value is Int || value is Long)
                    preferences[androidx.datastore.preferences.core.longPreferencesKey(key.name)] =
                        (value as Number).toLong()
                }
                is Float -> {
                    require(value is Number && value.toFloat().isFinite())
                    preferences[androidx.datastore.preferences.core.floatPreferencesKey(key.name)] = value.toFloat()
                }
            }
        }
        val settings = preferences.toSettings()
        val canonical = settingsPreferences(settings).asMap().filterKeys {
            it.name !in optionalKeys || rawSettings.has(it.name)
        }
        require(canonical == preferences.asMap()) { "Invalid clock settings." }

        val rawAlarms = root.records("alarms")
        val alarms = parseAlarms(rawAlarms.toString())
        require(alarms.size == rawAlarms.length() && alarms.map { it.id }.distinct().size == alarms.size)
        require(alarms.none { it.invalidSpecificDate != null }) { "Invalid alarm date." }
        for (index in alarms.indices) {
            val row = rawAlarms.getJSONObject(index)
            require(row.opt("enabled") is Boolean && row.opt("vibrate") is Boolean &&
                row.opt("label") is String && row.opt("time") is Number &&
                (!row.has("sound") || row.opt("sound") is String)) { "Invalid alarm." }
        }

        val rawCities = root.records("cities")
        val cities = parseCities(rawCities.toString())
        require(cities.size == rawCities.length() && cities.map { it.id }.distinct().size == cities.size)
        require(cities.all { it.city.isNotBlank() }) { "Invalid World Clock city." }

        val rawStyles = root.records("widgetStyles")
        val styles = List(rawStyles.length()) { index ->
            val row = rawStyles.getJSONObject(index)
            require(row.opt("v") == 1 && WidgetType.entries.any { it.name == row.opt("type") })
            parseWidgetConfig(row.toString())
        }
        return ClockBackup(settings, alarms, cities, styles)
    }

    private fun settingsPreferences(settings: ClockSettings) = mutablePreferencesOf().apply {
        writeSettings(settings)
    }

    private fun JSONObject.records(name: String) = getJSONArray(name).also {
        require(it.length() <= MAX_RECORDS) { "Too many records in the backup." }
    }
}

internal fun Context.canReadBackupSound(value: String): Boolean = runCatching {
    val uri = Uri.parse(value)
    uri.scheme == "content" && contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } == true
}.getOrDefault(false)
