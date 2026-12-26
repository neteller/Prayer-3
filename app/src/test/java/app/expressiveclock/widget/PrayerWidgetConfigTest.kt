package app.expressiveclock.widget

import app.expressiveclock.data.DEFAULT_PRAYER_FONT_SCALE
import app.expressiveclock.data.DigitalTypefaceWeight
import app.expressiveclock.data.MAX_PRAYER_FONT_SCALE
import app.expressiveclock.data.MAX_PRAYER_LABEL_SCALE
import app.expressiveclock.data.MIN_PRAYER_FONT_SCALE
import app.expressiveclock.data.WidgetColorSwatch
import app.expressiveclock.data.WidgetConfig
import app.expressiveclock.data.WidgetFontFamily
import app.expressiveclock.data.clampPrayerFontScale
import app.expressiveclock.data.clampPrayerLabelScale
import app.expressiveclock.data.encodeWidgetConfig
import app.expressiveclock.data.parseWidgetConfig
import org.json.JSONObject
import org.junit.Test
import kotlin.test.assertEquals

class PrayerWidgetConfigTest {
    @Test
    fun roundTripsWhiteWidgetColorSwatch() {
        val original = WidgetConfig(swatch = WidgetColorSwatch.WHITE)
        val decoded = parseWidgetConfig(encodeWidgetConfig(original))
        assertEquals(WidgetColorSwatch.WHITE, decoded.swatch)
        assertEquals(0xFFFFFFFFL, decoded.swatch.colorArgb)
    }

    @Test
    fun roundTripsPrayerTypographySettings() {
        val original = WidgetConfig(
            prayerFont = WidgetFontFamily.SERIF,
            prayerWeight = DigitalTypefaceWeight.MEDIUM,
            prayerDateFontScale = 1.25f,
            prayerLabelFontScale = 2.00f,
            prayerTimeFontScale = 1.45f,
        )

        val decoded = parseWidgetConfig(encodeWidgetConfig(original))

        assertEquals(WidgetFontFamily.SERIF, decoded.prayerFont)
        assertEquals(DigitalTypefaceWeight.MEDIUM, decoded.prayerWeight)
        assertEquals(1.25f, decoded.prayerDateFontScale)
        assertEquals(2.00f, decoded.prayerLabelFontScale)
        assertEquals(1.45f, decoded.prayerTimeFontScale)
    }

    @Test
    fun legacyJsonFallsBackToPrayerTypographyDefaults() {
        val legacyJson = JSONObject(encodeWidgetConfig(WidgetConfig())).apply {
            remove("prayerFont")
            remove("prayerWeight")
            remove("prayerDateScale")
            remove("prayerLabelScale")
            remove("prayerTimeScale")
        }.toString()

        val decoded = parseWidgetConfig(legacyJson)

        assertEquals(WidgetFontFamily.GOOGLE_SANS_NORMAL, decoded.prayerFont)
        assertEquals(DigitalTypefaceWeight.BOLD, decoded.prayerWeight)
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, decoded.prayerDateFontScale)
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, decoded.prayerLabelFontScale)
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, decoded.prayerTimeFontScale)
    }

    @Test
    fun clampsOutOfRangeAndInvalidPrayerFontScales() {
        assertEquals(MIN_PRAYER_FONT_SCALE, clampPrayerFontScale(0.1f))
        assertEquals(MIN_PRAYER_FONT_SCALE, clampPrayerFontScale(MIN_PRAYER_FONT_SCALE))
        assertEquals(MAX_PRAYER_FONT_SCALE, clampPrayerFontScale(5.0f))
        assertEquals(MAX_PRAYER_FONT_SCALE, clampPrayerFontScale(MAX_PRAYER_FONT_SCALE))
        assertEquals(MAX_PRAYER_LABEL_SCALE, clampPrayerLabelScale(5.0f))
        assertEquals(MAX_PRAYER_LABEL_SCALE, clampPrayerLabelScale(2.0f))
        assertEquals(MIN_PRAYER_FONT_SCALE, clampPrayerLabelScale(0.1f))
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, clampPrayerLabelScale(Float.NaN))
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, clampPrayerFontScale(Float.NaN))
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, clampPrayerFontScale(Float.POSITIVE_INFINITY))
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, clampPrayerFontScale(Float.NEGATIVE_INFINITY))

        val clampedJson = JSONObject(encodeWidgetConfig(WidgetConfig())).apply {
            put("prayerFont", "UNKNOWN_FONT")
            put("prayerWeight", "UNKNOWN_WEIGHT")
            put("prayerDateScale", 0.2)
            put("prayerLabelScale", 9.9)
            put("prayerTimeScale", "invalid")
        }.toString()

        val decoded = parseWidgetConfig(clampedJson)

        assertEquals(WidgetFontFamily.GOOGLE_SANS_NORMAL, decoded.prayerFont)
        assertEquals(DigitalTypefaceWeight.BOLD, decoded.prayerWeight)
        assertEquals(MIN_PRAYER_FONT_SCALE, decoded.prayerDateFontScale)
        assertEquals(MAX_PRAYER_LABEL_SCALE, decoded.prayerLabelFontScale)
        assertEquals(DEFAULT_PRAYER_FONT_SCALE, decoded.prayerTimeFontScale)
    }
}
