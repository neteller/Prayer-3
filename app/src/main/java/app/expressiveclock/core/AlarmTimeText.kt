package app.expressiveclock.core

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale

internal data class AlarmTimeText(val digits: String, val meridiem: String)

internal fun alarmTimeText(time: LocalTime, use24h: Boolean, locale: Locale): AlarmTimeText {
    val digits = time.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm", locale)
        .withDecimalStyle(DecimalStyle.of(locale)))
    val meridiem = if (use24h) "" else time.format(DateTimeFormatter.ofPattern("a", locale)).uppercase(locale)
    return AlarmTimeText(digits, meridiem)
}
