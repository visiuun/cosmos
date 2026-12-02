package dev.vis.cosmos.ui.format

import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A clock time split for a telemetry tile: the digits are the numeral, the day period is the unit. */
data class ClockText(val digits: String, val period: String?)

/**
 * Formats [time] as "21:47" or as "9:47" + "PM", following the device's 12/24-hour setting
 * (pass android.text.format.DateFormat.is24HourFormat(context)).
 */
fun formatClock(time: LocalTime, is24Hour: Boolean, locale: Locale = Locale.getDefault()): ClockText =
    if (is24Hour) {
        ClockText(time.format(DateTimeFormatter.ofPattern("HH:mm", locale)), null)
    } else {
        ClockText(
            digits = time.format(DateTimeFormatter.ofPattern("h:mm", locale)),
            period = time.format(DateTimeFormatter.ofPattern("a", locale)),
        )
    }
