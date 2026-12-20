package app.expressiveclock.core

import app.expressiveclock.data.SILENT
import app.expressiveclock.data.encodePrayerSettings
import app.expressiveclock.data.parsePrayerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class PrayerTimesTest {

    @Test
    fun mwlScheduleIsOrderedAndReasonable() {
        val date = LocalDate.of(2026, 12, 18)
        val schedule = MuslimWorldLeagueCalculator.calculate(
            date = date,
            latitude = 36.7538,
            longitude = 3.0588,
            zone = ZoneId.of("Africa/Algiers"),
        )
        val fajr = schedule.timeFor(PrayerName.FAJR)
        val sunrise = schedule.sunrise
        val dhuhr = schedule.timeFor(PrayerName.DHUHR)
        val asr = schedule.timeFor(PrayerName.ASR)
        val maghrib = schedule.timeFor(PrayerName.MAGHRIB)
        val isha = schedule.timeFor(PrayerName.ISHA)

        assertTrue("Expected Fajr < Sunrise: $fajr < $sunrise", fajr.isBefore(sunrise))
        assertTrue("Expected Sunrise < Dhuhr: $sunrise < $dhuhr", sunrise.isBefore(dhuhr))
        assertTrue("Expected Dhuhr < Asr: $dhuhr < $asr", dhuhr.isBefore(asr))
        assertTrue("Expected Asr < Maghrib: $asr < $maghrib", asr.isBefore(maghrib))
        assertTrue("Expected Maghrib < Isha: $maghrib < $isha", maghrib.isBefore(isha))
    }

    @Test
    fun fridayUsesJumaahLabel() {
        val friday = LocalDate.of(2026, 12, 18)
        val saturday = LocalDate.of(2026, 12, 19)
        assertEquals("Jumaah", PrayerName.DHUHR.displayLabel(friday))
        assertEquals("Dhuhr", PrayerName.DHUHR.displayLabel(saturday))
        assertEquals("Fajr", PrayerName.FAJR.displayLabel(friday))
    }

    @Test
    fun hijriAndMoonPhaseWorkOffline() {
        val friday = LocalDate.of(2026, 12, 18)
        val hijri = MuslimWorldLeagueCalculator.hijriDateText(friday)
        assertTrue("Hijri text should start with Fri: $hijri", hijri.startsWith("Fri,"))
        assertTrue("Hijri text should contain 1448: $hijri", hijri.contains("1448"))
        assertEquals("Dec 18, 2026", MuslimWorldLeagueCalculator.gregorianDateText(friday))

        val phase = MuslimWorldLeagueCalculator.moonPhaseFraction(friday)
        assertTrue("Moon phase should be in [0, 1): $phase", phase in 0f..<1f)
    }

    @Test
    fun arabicHijriAndShortGregorianFormatCorrectly() {
        val sunday = LocalDate.of(2026, 12, 20)
        assertEquals("Dec 20", MuslimWorldLeagueCalculator.gregorianShortText(sunday))
        val arabicHijri = MuslimWorldLeagueCalculator.hijriDateArabicText(sunday)
        assertTrue("Arabic Hijri date should contain Western year 1448: $arabicHijri", arabicHijri.contains("1448"))
        assertTrue("Arabic Hijri date should not contain Arabic-Indic digits: $arabicHijri", arabicHijri.none { it in '\u0660'..'\u0669' })
        assertTrue("Arabic Hijri date should contain voweled Sunday الأَحَد: $arabicHijri", arabicHijri.contains("الأَحَد"))
        assertTrue("Arabic Hijri date should contain Arabic letters: $arabicHijri", arabicHijri.any { it in '\u0600'..'\u06FF' })
    }

    @Test
    fun dailyPrayerProgressTracksPrayersBetweenAnchors() {
        val location = PrayerLocation("Algiers", "Algeria", 36.7538, 3.0588, "Africa/Algiers")
        val date = LocalDate.of(2026, 12, 20)
        val schedule = MuslimWorldLeagueCalculator.calculate(date, location.latitude, location.longitude, location.zone())

        val atFajr = MuslimWorldLeagueCalculator.dailyPrayerProgress(schedule.zonedTimeFor(PrayerName.FAJR), schedule)
        val atAsr = MuslimWorldLeagueCalculator.dailyPrayerProgress(schedule.zonedTimeFor(PrayerName.ASR), schedule)
        val atIsha = MuslimWorldLeagueCalculator.dailyPrayerProgress(schedule.zonedTimeFor(PrayerName.ISHA), schedule)

        assertEquals(0.10f, atFajr, 0.01f)
        assertEquals(0.50f, atAsr, 0.01f)
        assertEquals(0.90f, atIsha, 0.01f)
    }

    @Test
    fun nextPrayerRollsOverToNextDayFajrAfterIsha() {
        val location = PrayerLocation("Algiers", "Algeria", 36.7538, 3.0588, "Africa/Algiers")
        val lateNight = ZonedDateTime.of(2026, 12, 18, 23, 30, 0, 0, location.zone())
        val next = MuslimWorldLeagueCalculator.nextPrayer(lateNight, location)
        assertEquals(PrayerName.FAJR, next.prayer)
        assertEquals(LocalDate.of(2026, 12, 19), next.date)
    }

    @Test
    fun prayerSettingsJsonRoundTrips() {
        val original = PrayerSettings(
            location = PrayerLocation("Paris", "France", 48.8566, 2.3522, "Europe/Paris"),
            hijriDayOffset = -1,
            dndPreviousFilter = 2,
            configs = PrayerName.entries.associateWith { prayer ->
                if (prayer == PrayerName.FAJR) {
                    PrayerConfig(
                        enabled = true,
                        soundUri = "content://media/external/audio/123",
                        preAlertEnabled = true,
                        preAlertMinutes = 15,
                        preAlertSoundUri = "content://media/external/audio/456",
                        dndEnabled = true,
                        dndDurationMinutes = 20,
                    )
                } else {
                    PrayerConfig(
                        enabled = false,
                        soundUri = SILENT,
                        preAlertEnabled = true,
                        preAlertMinutes = 5,
                        preAlertSoundUri = null,
                        dndEnabled = false,
                        dndDurationMinutes = 10,
                    )
                }
            },
        )

        val encoded = encodePrayerSettings(original)
        val decoded = parsePrayerSettings(encoded)
        assertEquals(original, decoded)
    }
}
