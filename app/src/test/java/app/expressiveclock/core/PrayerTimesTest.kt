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
    fun fullDateArabicTextIncludesArabicGregorianAndWesternDigits() {
        val date = LocalDate.of(2026, 12, 27)
        val full = MuslimWorldLeagueCalculator.fullDateArabicText(date)
        assertTrue("Full Arabic date should contain 'الأحد': $full", full.contains("الأحد"))
        assertTrue("Full Arabic date should contain 'الموافق لـ': $full", full.contains("الموافق لـ"))
        assertTrue("Full Arabic date should contain '27 ديسمبر 2026': $full", full.contains("27 ديسمبر 2026"))
        assertTrue("Full Arabic date should contain Western Hijri year 1448: $full", full.contains("1448"))
        assertTrue("Full Arabic date should not contain Arabic-Indic digits: $full", full.none { it in '\u0660'..'\u0669' })

        val hijriOnly = MuslimWorldLeagueCalculator.fullDateArabicText(date, includeGregorian = false)
        assertTrue("Hijri-only Arabic date should omit 'الموافق لـ': $hijriOnly", !hijriOnly.contains("الموافق لـ"))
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
            duhaConfig = PrayerConfig(
                enabled = true,
                soundUri = "content://media/external/audio/duha",
                preAlertEnabled = false,
                dndEnabled = false,
                timeOffsetMinutes = 3,
            ),
            configs = PrayerName.entries.associateWith { prayer ->
                if (prayer == PrayerName.FAJR) {
                    PrayerConfig(
                        enabled = true,
                        soundUri = "content://media/external/audio/123",
                        preAlertEnabled = true,
                        preAlertMinutes = -15,
                        preAlertSoundUri = "content://media/external/audio/456",
                        dndEnabled = true,
                        dndStartMinutes = -5,
                        dndEndMinutes = 20,
                        timeOffsetMinutes = 5,
                    )
                } else {
                    PrayerConfig(
                        enabled = false,
                        soundUri = SILENT,
                        preAlertEnabled = true,
                        preAlertMinutes = -5,
                        preAlertSoundUri = null,
                        dndEnabled = false,
                        dndStartMinutes = 0,
                        dndEndMinutes = 10,
                    )
                }
            },
        )

        val encoded = encodePrayerSettings(original)
        val decoded = parsePrayerSettings(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun legacyPrayerSettingsMigrateToSignedOffsetsAndDndWindow() {
        val legacyJson = """
            {
              "hijriOffset": 0,
              "configs": {
                "FAJR": {
                  "enabled": true,
                  "preEnabled": true,
                  "preMin": 15,
                  "dnd": true,
                  "dndMin": 20
                }
              },
              "duha": {
                "enabled": true,
                "preEnabled": true,
                "preMin": 10
              }
            }
        """.trimIndent()
        val parsed = parsePrayerSettings(legacyJson)
        val fajr = parsed.configFor(PrayerName.FAJR)
        assertEquals(-15, fajr.preAlertMinutes)
        assertEquals(0, fajr.dndStartMinutes)
        assertEquals(20, fajr.dndEndMinutes)
        assertEquals(20, fajr.dndDurationMinutes)
        assertEquals(false, parsed.duhaConfig.preAlertEnabled)
        assertEquals(false, parsed.duhaConfig.dndEnabled)
    }

    @Test
    fun prayerOffsetSnappingAndFormattingCoverNegativeZeroAndPositive() {
        assertEquals(-30, snapPrayerOffset(-42))
        assertEquals(-15, snapPrayerOffset(-13))
        assertEquals(0, snapPrayerOffset(2))
        assertEquals(15, snapPrayerOffset(14))
        assertEquals(30, snapPrayerOffset(99))
        assertEquals(-30, snapPreAlertOffset(-45))
        assertEquals(-10, snapPreAlertOffset(-12))
        assertEquals(0, snapPreAlertOffset(15))
        assertEquals("-10 min", formatPrayerOffset(-10))
        assertEquals("0 min", formatPrayerOffset(0))
        assertEquals("+20 min", formatPrayerOffset(20))
    }

    @Test
    fun adjustedScheduleAppliesPrayerAndDuhaOffsets() {
        val date = LocalDate.of(2026, 12, 18)
        val zone = ZoneId.of("Africa/Algiers")
        val base = MuslimWorldLeagueCalculator.calculate(date, 36.7538, 3.0588, zone)
        val settings = PrayerSettings(
            duhaConfig = PrayerConfig(enabled = true, timeOffsetMinutes = 3),
            configs = PrayerName.entries.associateWith { prayer ->
                when (prayer) {
                    PrayerName.FAJR -> PrayerConfig(timeOffsetMinutes = 5)
                    PrayerName.DHUHR -> PrayerConfig(timeOffsetMinutes = -2)
                    else -> PrayerConfig()
                }
            },
        )
        val adjusted = base.withAdjustments(settings)
        assertEquals(base.timeFor(PrayerName.FAJR).plusMinutes(5), adjusted.timeFor(PrayerName.FAJR))
        assertEquals(base.duha.plusMinutes(3), adjusted.duha)
        assertEquals(base.timeFor(PrayerName.DHUHR).minusMinutes(2), adjusted.timeFor(PrayerName.DHUHR))
        assertEquals(base.timeFor(PrayerName.ASR), adjusted.timeFor(PrayerName.ASR))
    }
}
