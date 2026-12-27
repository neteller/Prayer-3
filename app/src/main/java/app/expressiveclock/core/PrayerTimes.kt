package app.expressiveclock.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

const val PRAYER_OFFSET_MIN = -30
const val PRAYER_OFFSET_MAX = 30
const val PRE_ALERT_OFFSET_MIN = -30
const val PRE_ALERT_OFFSET_MAX = 0
const val PRAYER_TIME_ADJUST_MIN = -30
const val PRAYER_TIME_ADJUST_MAX = 30
const val PRAYER_OFFSET_STEP = 5
val PRAYER_OFFSET_OPTIONS: List<Int> = (PRAYER_OFFSET_MIN..PRAYER_OFFSET_MAX step PRAYER_OFFSET_STEP).toList()

fun snapPrayerOffset(value: Int): Int {
    val clamped = value.coerceIn(PRAYER_OFFSET_MIN, PRAYER_OFFSET_MAX)
    val steps = ((clamped - PRAYER_OFFSET_MIN).toFloat() / PRAYER_OFFSET_STEP).roundToInt()
    return (PRAYER_OFFSET_MIN + steps * PRAYER_OFFSET_STEP).coerceIn(PRAYER_OFFSET_MIN, PRAYER_OFFSET_MAX)
}

fun snapPrayerOffset(value: Float): Int = snapPrayerOffset(value.roundToInt())

fun snapPreAlertOffset(value: Int): Int {
    val clamped = value.coerceIn(PRE_ALERT_OFFSET_MIN, PRE_ALERT_OFFSET_MAX)
    val steps = ((clamped - PRE_ALERT_OFFSET_MIN).toFloat() / PRAYER_OFFSET_STEP).roundToInt()
    return (PRE_ALERT_OFFSET_MIN + steps * PRAYER_OFFSET_STEP).coerceIn(PRE_ALERT_OFFSET_MIN, PRE_ALERT_OFFSET_MAX)
}

fun snapPreAlertOffset(value: Float): Int = snapPreAlertOffset(value.roundToInt())

fun formatPrayerOffset(minutes: Int): String = when {
    minutes < 0 -> "$minutes min"
    minutes > 0 -> "+$minutes min"
    else -> "0 min"
}

fun formatPrayerOffsetCompact(minutes: Int): String = when {
    minutes < 0 -> "${minutes}m"
    minutes > 0 -> "+${minutes}m"
    else -> "0m"
}

fun formatPrayerOffsetDescription(minutes: Int): String = when {
    minutes < 0 -> "${-minutes} min before"
    minutes > 0 -> "$minutes min after"
    else -> "At prayer time"
}

enum class PrayerName(
    val label: String,
    val fridayLabel: String? = null,
    val arabicLabel: String,
    val arabicFridayLabel: String? = null,
) {
    FAJR("Fajr", arabicLabel = "الفجر"),
    DHUHR("Dhuhr", fridayLabel = "Jumaah", arabicLabel = "الظهر", arabicFridayLabel = "الجمعة"),
    ASR("Asr", arabicLabel = "العصر"),
    MAGHRIB("Maghrib", arabicLabel = "المغرب"),
    ISHA("Isha", arabicLabel = "العشاء");

    fun displayLabel(date: LocalDate): String =
        if (date.dayOfWeek == DayOfWeek.FRIDAY && fridayLabel != null) fridayLabel else label

    fun displayArabicLabel(date: LocalDate): String =
        if (date.dayOfWeek == DayOfWeek.FRIDAY && arabicFridayLabel != null) arabicFridayLabel else arabicLabel
}

data class PrayerConfig(
    val enabled: Boolean = true,
    /** Null = bundled default prayer alert sound; [app.expressiveclock.data.SILENT] = silent; else content URI. */
    val soundUri: String? = null,
    val preAlertEnabled: Boolean = false,
    /** Signed offset in minutes relative to the prayer time (-30..+30; negative = before, positive = after). */
    val preAlertMinutes: Int = -10,
    /** Independent sound URI for the pre-prayer reminder (null = bundled default pre-prayer alert sound). */
    val preAlertSoundUri: String? = null,
    val dndEnabled: Boolean = false,
    /** Signed start offset in minutes relative to the prayer time (-30..+30). */
    val dndStartMinutes: Int = 0,
    /** Signed end offset in minutes relative to the prayer time (-30..+30). */
    val dndEndMinutes: Int = 15,
    /** Manual fine-tuning offset in minutes applied to this prayer's calculated time (-30..+30). */
    val timeOffsetMinutes: Int = 0,
) {
    val dndDurationMinutes: Int get() = (dndEndMinutes - dndStartMinutes).coerceAtLeast(PRAYER_OFFSET_STEP)
}

data class PrayerLocation(
    val city: String,
    val region: String,
    val latitude: Double,
    val longitude: Double,
    val zoneId: String,
) {
    fun zone(): ZoneId = runCatching { ZoneId.of(zoneId) }.getOrElse { ZoneId.systemDefault() }
}

data class PrayerSettings(
    val location: PrayerLocation? = null,
    val configs: Map<PrayerName, PrayerConfig> = PrayerName.entries.associateWith { PrayerConfig() },
    val duhaConfig: PrayerConfig = PrayerConfig(enabled = false, dndEnabled = false),
    val hijriDayOffset: Int = 0,
    /** Saved interruption filter to restore after a prayer DND window ends. */
    val dndPreviousFilter: Int? = null,
) {
    fun configFor(name: PrayerName): PrayerConfig = configs[name] ?: PrayerConfig()

    fun resolvedLocation(systemZone: ZoneId = ZoneId.systemDefault()): PrayerLocation =
        location ?: defaultPrayerLocation(systemZone)
}

data class DailyPrayerSchedule(
    val date: LocalDate,
    val zone: ZoneId,
    val sunrise: LocalTime,
    val times: Map<PrayerName, LocalTime>,
    val duhaOffsetMinutes: Int = 0,
) {
    /** Salat al-Duha start time (15 minutes after sunrise, plus optional manual adjustment). */
    val duha: LocalTime get() = sunrise.plusMinutes(15L + duhaOffsetMinutes.toLong())

    fun timeFor(prayer: PrayerName): LocalTime = times.getValue(prayer)
    fun zonedTimeFor(prayer: PrayerName): ZonedDateTime = date.atTime(timeFor(prayer)).atZone(zone)

    fun withAdjustments(settings: PrayerSettings): DailyPrayerSchedule = copy(
        times = times.mapValues { (prayer, time) ->
            time.plusMinutes(
                settings.configFor(prayer).timeOffsetMinutes
                    .coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX)
                    .toLong(),
            )
        },
        duhaOffsetMinutes = settings.duhaConfig.timeOffsetMinutes
            .coerceIn(PRAYER_TIME_ADJUST_MIN, PRAYER_TIME_ADJUST_MAX),
    )
}

data class NextPrayerInfo(
    val prayer: PrayerName,
    val date: LocalDate,
    val time: ZonedDateTime,
)

/**
 * Offline astronomical calculator implementing the Muslim World League (MWL) convention:
 * - Fajr twilight angle: 18.0°
 * - Isha twilight angle: 17.0°
 * - Asr shadow factor: 1 (Shafi'i / standard)
 * - Sunrise / Sunset refraction angle: 0.833°
 */
object MuslimWorldLeagueCalculator {
    private const val FAJR_ANGLE = 18.0
    private const val ISHA_ANGLE = 17.0
    private const val SUNRISE_ANGLE = 0.833
    private const val SYNODIC_MONTH = 29.530588853
    private const val REF_NEW_MOON_JD = 2451550.1

    private val hijriFormatter = DateTimeFormatter.ofPattern("EEE, MMMM d, yyyy", Locale.ENGLISH)
    private val gregorianFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)
    private val gregorianShortFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)

    private val arabicWeekdays = mapOf(
        DayOfWeek.MONDAY to "الإِثْنَيْن",
        DayOfWeek.TUESDAY to "الثُّلَاثَاء",
        DayOfWeek.WEDNESDAY to "الأَرْبِعَاء",
        DayOfWeek.THURSDAY to "الخَمِيس",
        DayOfWeek.FRIDAY to "الجُمُعَة",
        DayOfWeek.SATURDAY to "السَّبْت",
        DayOfWeek.SUNDAY to "الأَحَد",
    )

    private val arabicHijriMonths = listOf(
        "مُحَرَّم",
        "صَفَر",
        "رَبِيع الأَوَّل",
        "رَبِيع الثَّانِي",
        "جُمَادَى الأُولَى",
        "جُمَادَى الآخِرَة",
        "رَجَب",
        "شَعْبَان",
        "رَمَضَان",
        "شَوَّال",
        "ذُو القَعْدَة",
        "ذُو الحِجَّة",
    )

    private val arabicPlainWeekdays = mapOf(
        DayOfWeek.MONDAY to "الاثنين",
        DayOfWeek.TUESDAY to "الثلاثاء",
        DayOfWeek.WEDNESDAY to "الأربعاء",
        DayOfWeek.THURSDAY to "الخميس",
        DayOfWeek.FRIDAY to "الجمعة",
        DayOfWeek.SATURDAY to "السبت",
        DayOfWeek.SUNDAY to "الأحد",
    )

    private val arabicPlainHijriMonths = listOf(
        "محرم",
        "صفر",
        "ربيع الأول",
        "ربيع الثاني",
        "جمادى الأولى",
        "جمادى الآخرة",
        "رجب",
        "شعبان",
        "رمضان",
        "شوال",
        "ذو القعدة",
        "ذو الحجة",
    )

    private val arabicGregorianMonths = listOf(
        "يناير",
        "فبراير",
        "مارس",
        "أبريل",
        "مايو",
        "يونيو",
        "يوليو",
        "أغسطس",
        "سبتمبر",
        "أكتوبر",
        "نوفمبر",
        "ديسمبر",
    )

    fun calculate(
        date: LocalDate,
        latitude: Double,
        longitude: Double,
        zone: ZoneId,
    ): DailyPrayerSchedule {
        val jd = julianDate(date.year, date.monthValue, date.dayOfMonth)
        val tzOffsetHours = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val lat = latitude.coerceIn(-65.0, 65.0)

        var fajr = 5.0 / 24.0
        var sunrise = 6.0 / 24.0
        var dhuhr = 12.0 / 24.0
        var asr = 15.0 / 24.0
        var maghrib = 18.0 / 24.0
        var isha = 19.5 / 24.0

        repeat(2) {
            val lonFraction = longitude / 360.0
            val fajrPos = sunPosition(jd + fajr - lonFraction)
            val sunrisePos = sunPosition(jd + sunrise - lonFraction)
            val dhuhrPos = sunPosition(jd + dhuhr - lonFraction)
            val asrPos = sunPosition(jd + asr - lonFraction)
            val maghribPos = sunPosition(jd + maghrib - lonFraction)
            val ishaPos = sunPosition(jd + isha - lonFraction)

            val fajrHours = midDay(dhuhrPos.eqt, longitude, tzOffsetHours) -
                hourAngle(lat, fajrPos.declination, -FAJR_ANGLE)
            val sunriseHours = midDay(sunrisePos.eqt, longitude, tzOffsetHours) -
                hourAngle(lat, sunrisePos.declination, -SUNRISE_ANGLE)
            val dhuhrHours = midDay(dhuhrPos.eqt, longitude, tzOffsetHours)
            val asrAlt = asrAltitudeDegrees(lat, asrPos.declination)
            val asrHours = midDay(asrPos.eqt, longitude, tzOffsetHours) +
                hourAngle(lat, asrPos.declination, asrAlt)
            val maghribHours = midDay(maghribPos.eqt, longitude, tzOffsetHours) +
                hourAngle(lat, maghribPos.declination, -SUNRISE_ANGLE)
            val ishaHours = midDay(ishaPos.eqt, longitude, tzOffsetHours) +
                hourAngle(lat, ishaPos.declination, -ISHA_ANGLE)

            fajr = fajrHours / 24.0
            sunrise = sunriseHours / 24.0
            dhuhr = dhuhrHours / 24.0
            asr = asrHours / 24.0
            maghrib = maghribHours / 24.0
            isha = ishaHours / 24.0
        }

        val times = linkedMapOf(
            PrayerName.FAJR to hoursToLocalTime(fajr * 24.0),
            PrayerName.DHUHR to hoursToLocalTime(dhuhr * 24.0),
            PrayerName.ASR to hoursToLocalTime(asr * 24.0),
            PrayerName.MAGHRIB to hoursToLocalTime(maghrib * 24.0),
            PrayerName.ISHA to hoursToLocalTime(isha * 24.0),
        )
        return DailyPrayerSchedule(
            date = date,
            zone = zone,
            sunrise = hoursToLocalTime(sunrise * 24.0),
            times = times,
        )
    }

    fun nextPrayer(now: ZonedDateTime, location: PrayerLocation): NextPrayerInfo {
        val zone = location.zone()
        val localNow = now.withZoneSameInstant(zone)
        val today = localNow.toLocalDate()
        val todaySchedule = calculate(today, location.latitude, location.longitude, zone)
        for (prayer in PrayerName.entries) {
            val zdt = todaySchedule.zonedTimeFor(prayer)
            if (zdt.isAfter(localNow)) return NextPrayerInfo(prayer, today, zdt)
        }
        val tomorrow = today.plusDays(1)
        val tomorrowSchedule = calculate(tomorrow, location.latitude, location.longitude, zone)
        return NextPrayerInfo(PrayerName.FAJR, tomorrow, tomorrowSchedule.zonedTimeFor(PrayerName.FAJR))
    }

    fun nextPrayer(now: ZonedDateTime, settings: PrayerSettings): NextPrayerInfo {
        val location = settings.resolvedLocation(now.zone)
        val zone = location.zone()
        val localNow = now.withZoneSameInstant(zone)
        val today = localNow.toLocalDate()
        val todaySchedule = calculate(today, location.latitude, location.longitude, zone).withAdjustments(settings)
        for (prayer in PrayerName.entries) {
            val zdt = todaySchedule.zonedTimeFor(prayer)
            if (zdt.isAfter(localNow)) return NextPrayerInfo(prayer, today, zdt)
        }
        val tomorrow = today.plusDays(1)
        val tomorrowSchedule = calculate(tomorrow, location.latitude, location.longitude, zone).withAdjustments(settings)
        return NextPrayerInfo(PrayerName.FAJR, tomorrow, tomorrowSchedule.zonedTimeFor(PrayerName.FAJR))
    }

    fun hijriDateText(date: LocalDate, offsetDays: Int = 0): String {
        val adjusted = date.plusDays(offsetDays.toLong())
        return runCatching {
            val hijri = HijrahDate.from(adjusted)
            hijriFormatter.format(hijri)
        }.getOrElse { gregorianFormatter.format(adjusted) }
    }

    fun hijriDateArabicText(date: LocalDate, offsetDays: Int = 0): String {
        val adjusted = date.plusDays(offsetDays.toLong())
        return runCatching {
            val hijri = HijrahDate.from(adjusted)
            val weekday = arabicWeekdays.getValue(date.dayOfWeek)
            val day = hijri.get(ChronoField.DAY_OF_MONTH)
            val month = arabicHijriMonths[(hijri.get(ChronoField.MONTH_OF_YEAR) - 1).coerceIn(0, 11)]
            val year = hijri.get(ChronoField.YEAR)
            "$weekday، $day $month $year"
        }.getOrElse { gregorianShortFormatter.format(adjusted) }
    }

    /**
     * Full Arabic date line with Western (0-9) digits, e.g.:
     * `السبت؛ 16 رجب 1448 الموافق لـ 27 ديسمبر 2026`
     */
    fun fullDateArabicText(
        date: LocalDate,
        offsetDays: Int = 0,
        includeGregorian: Boolean = true,
    ): String {
        val adjusted = date.plusDays(offsetDays.toLong())
        val weekday = arabicPlainWeekdays.getValue(date.dayOfWeek)
        val hijriPart = runCatching {
            val hijri = HijrahDate.from(adjusted)
            val day = hijri.get(ChronoField.DAY_OF_MONTH)
            val month = arabicPlainHijriMonths[(hijri.get(ChronoField.MONTH_OF_YEAR) - 1).coerceIn(0, 11)]
            val year = hijri.get(ChronoField.YEAR)
            "$weekday؛ $day $month $year"
        }.getOrElse { "" }
        if (!includeGregorian) return hijriPart.ifEmpty { gregorianShortFormatter.format(adjusted) }
        val gregMonth = arabicGregorianMonths[(date.monthValue - 1).coerceIn(0, 11)]
        val gregPart = "${date.dayOfMonth} $gregMonth ${date.year}"
        return if (hijriPart.isNotEmpty()) "$hijriPart الموافق لـ $gregPart" else "$weekday؛ $gregPart"
    }

    fun gregorianDateText(date: LocalDate): String = gregorianFormatter.format(date)

    fun gregorianShortText(date: LocalDate): String = gregorianShortFormatter.format(date)

    /**
     * Normalized progress across the 5 daily prayer columns (`0.1` at Fajr, `0.3` at Dhuhr,
     * `0.5` at Asr, `0.7` at Maghrib, `0.9` at Isha) so a horizontal horizon bar's indicator
     * aligns directly with the 5 equal prayer columns.
     */
    fun dailyPrayerProgress(now: ZonedDateTime, schedule: DailyPrayerSchedule): Float {
        val prayers = PrayerName.entries
        val anchors = floatArrayOf(0.10f, 0.30f, 0.50f, 0.70f, 0.90f)
        val times = prayers.map { schedule.zonedTimeFor(it).toEpochSecond().toDouble() }
        val current = now.toEpochSecond().toDouble()
        if (current <= times.first()) {
            val preStart = times.first() - 3600.0 * 3.0
            val frac = ((current - preStart) / (times.first() - preStart)).coerceIn(0.0, 1.0)
            return (frac * anchors.first()).toFloat()
        }
        for (i in 0 until times.lastIndex) {
            if (current <= times[i + 1]) {
                val span = (times[i + 1] - times[i]).coerceAtLeast(1.0)
                val frac = ((current - times[i]) / span).coerceIn(0.0, 1.0)
                return (anchors[i] + frac * (anchors[i + 1] - anchors[i])).toFloat()
            }
        }
        val postEnd = times.last() + 3600.0 * 2.0
        val frac = ((current - times.last()) / (postEnd - times.last())).coerceIn(0.0, 1.0)
        return (anchors.last() + frac * (1f - anchors.last())).toFloat()
    }

    /** Returns lunar phase in `[0f, 1f)`: 0 = new, 0.25 = first quarter, 0.5 = full, 0.75 = last quarter. */
    fun moonPhaseFraction(date: LocalDate, offsetDays: Int = 0): Float {
        val adjusted = date.plusDays(offsetDays.toLong())
        val jd = julianDate(adjusted.year, adjusted.monthValue, adjusted.dayOfMonth) + 0.5
        val raw = ((jd - REF_NEW_MOON_JD) / SYNODIC_MONTH) % 1.0
        return (if (raw < 0.0) raw + 1.0 else raw).toFloat()
    }

    private data class SunPosition(val declination: Double, val eqt: Double)

    private fun julianDate(year: Int, month: Int, day: Int): Double {
        var y = year
        var m = month
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = floor(y / 100.0)
        val b = 2.0 - a + floor(a / 4.0)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + day + b - 1524.5
    }

    private fun sunPosition(jd: Double): SunPosition {
        val d = jd - 2451545.0
        val g = fixAngle(357.529 + 0.98560028 * d)
        val q = fixAngle(280.459 + 0.98564736 * d)
        val l = fixAngle(q + 1.915 * sinDeg(g) + 0.020 * sinDeg(2.0 * g))
        val e = 23.439 - 0.00000036 * d
        val ra = fixHour(atan2(cosDeg(e) * sinDeg(l), cosDeg(l)) * 180.0 / Math.PI / 15.0)
        val decl = asin(sinDeg(e) * sinDeg(l)) * 180.0 / Math.PI
        var eqt = q / 15.0 - ra
        if (eqt > 12.0) eqt -= 24.0
        if (eqt < -12.0) eqt += 24.0
        return SunPosition(decl, eqt)
    }

    private fun midDay(eqt: Double, longitude: Double, tzOffsetHours: Double): Double =
        fixHour(12.0 - eqt - longitude / 15.0 + tzOffsetHours)

    private fun hourAngle(latitude: Double, declination: Double, altitudeDeg: Double): Double {
        val cosH = (sinDeg(altitudeDeg) - sinDeg(latitude) * sinDeg(declination)) /
            (cosDeg(latitude) * cosDeg(declination))
        val clamped = cosH.coerceIn(-1.0, 1.0)
        return acos(clamped) * 180.0 / Math.PI / 15.0
    }

    private fun asrAltitudeDegrees(latitude: Double, declination: Double): Double {
        val shadow = 1.0 + tanDeg(abs(latitude - declination))
        return atan(1.0 / shadow) * 180.0 / Math.PI
    }

    private fun hoursToLocalTime(hours: Double): LocalTime {
        val normalized = fixHour(hours)
        val totalMinutes = (normalized * 60.0).roundToInt().let { ((it % 1440) + 1440) % 1440 }
        return LocalTime.of(totalMinutes / 60, totalMinutes % 60)
    }

    private fun sinDeg(d: Double) = sin(Math.toRadians(d))
    private fun cosDeg(d: Double) = cos(Math.toRadians(d))
    private fun tanDeg(d: Double) = tan(Math.toRadians(d))
    private fun fixAngle(a: Double): Double = (a % 360.0).let { if (it < 0) it + 360.0 else it }
    private fun fixHour(h: Double): Double = (h % 24.0).let { if (it < 0) it + 24.0 else it }
}

fun defaultPrayerLocation(zone: ZoneId = ZoneId.systemDefault()): PrayerLocation {
    val id = zone.id
    return COMMON_ZONE_LOCATIONS[id] ?: COMMON_ZONE_LOCATIONS.entries
        .firstOrNull { id.startsWith(it.key.substringBefore('/') + "/") && it.key.contains('/') }
        ?.let {
            when (id.substringBefore('/')) {
                "Europe" -> PrayerLocation("Paris", "France", 48.8566, 2.3522, id)
                "Africa" -> PrayerLocation("Algiers", "Algeria", 36.7538, 3.0588, id)
                "America" -> PrayerLocation("New York", "United States", 40.7128, -74.0060, id)
                "Asia" -> PrayerLocation("Makkah", "Saudi Arabia", 21.4225, 39.8262, id)
                else -> it.value.copy(zoneId = id)
            }
        }
        ?: PrayerLocation("Makkah", "Saudi Arabia", 21.4225, 39.8262, "Asia/Riyadh")
}

private val COMMON_ZONE_LOCATIONS = mapOf(
    "Africa/Algiers" to PrayerLocation("Algiers", "Algeria", 36.7538, 3.0588, "Africa/Algiers"),
    "Africa/Casablanca" to PrayerLocation("Casablanca", "Morocco", 33.5731, -7.5898, "Africa/Casablanca"),
    "Africa/Tunis" to PrayerLocation("Tunis", "Tunisia", 36.8065, 10.1815, "Africa/Tunis"),
    "Africa/Cairo" to PrayerLocation("Cairo", "Egypt", 30.0444, 31.2357, "Africa/Cairo"),
    "Europe/Paris" to PrayerLocation("Paris", "France", 48.8566, 2.3522, "Europe/Paris"),
    "Europe/London" to PrayerLocation("London", "United Kingdom", 51.5072, -0.1276, "Europe/London"),
    "Europe/Brussels" to PrayerLocation("Brussels", "Belgium", 50.8503, 4.3517, "Europe/Brussels"),
    "Europe/Berlin" to PrayerLocation("Berlin", "Germany", 52.5200, 13.4050, "Europe/Berlin"),
    "Europe/Madrid" to PrayerLocation("Madrid", "Spain", 40.4168, -3.7038, "Europe/Madrid"),
    "Europe/Rome" to PrayerLocation("Rome", "Italy", 41.9028, 12.4964, "Europe/Rome"),
    "Europe/Istanbul" to PrayerLocation("Istanbul", "Turkey", 41.0082, 28.9784, "Europe/Istanbul"),
    "Asia/Riyadh" to PrayerLocation("Makkah", "Saudi Arabia", 21.4225, 39.8262, "Asia/Riyadh"),
    "Asia/Dubai" to PrayerLocation("Dubai", "United Arab Emirates", 25.2048, 55.2708, "Asia/Dubai"),
    "Asia/Kuala_Lumpur" to PrayerLocation("Kuala Lumpur", "Malaysia", 3.1390, 101.6869, "Asia/Kuala_Lumpur"),
    "Asia/Jakarta" to PrayerLocation("Jakarta", "Indonesia", -6.2088, 106.8456, "Asia/Jakarta"),
    "America/New_York" to PrayerLocation("New York", "United States", 40.7128, -74.0060, "America/New_York"),
    "America/Toronto" to PrayerLocation("Toronto", "Canada", 43.6532, -79.3832, "America/Toronto"),
    "America/Montreal" to PrayerLocation("Montreal", "Canada", 45.5017, -73.5673, "America/Montreal"),
    "America/Los_Angeles" to PrayerLocation("Los Angeles", "United States", 34.0522, -118.2437, "America/Los_Angeles"),
    "Australia/Sydney" to PrayerLocation("Sydney", "Australia", -33.8688, 151.2093, "Australia/Sydney"),
)
