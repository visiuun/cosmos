package dev.vis.cosmos.ui.format

import android.content.Context
import android.text.format.DateFormat
import dev.vis.cosmos.R
import dev.vis.cosmos.astro.Coordinates
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Locale-aware formatting for the numbers and times the app shows. */
object Fmt {
    private val int = NumberFormat.getIntegerInstance()
    private fun dec(n: Int) = NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = n
        maximumFractionDigits = n
    }

    fun integer(v: Number): String = int.format(v)
    fun decimal(v: Double, digits: Int = 1): String = dec(digits).format(v)

    /** Signed with a real minus sign, which has the same width as tabular digits. */
    fun signed(v: Double, digits: Int = 1): String = (if (v < 0) "−" else "") + decimal(abs(v), digits)

    fun degrees(v: Double): String = "${signed(v, if (abs(v) < 10) 1 else 0)}°"

    fun azimuth(az: Double): String = "${integer(az.roundToLong() % 360)}° ${Coordinates.compassPoint(az)}"

    /** "384,400 km", "1.52 AU", "4.2 light-years". */
    fun distanceKm(km: Double): String = when {
        km < 10_000 -> Str.or(R.string.fmt_km, "%s km").format(integer(km.roundToLong()))
        km < 1e7 -> Str.or(R.string.fmt_km, "%s km").format(integer((km / 100).roundToLong() * 100))
        km < 1.5e8 * 0.1 -> Str.or(R.string.fmt_million_km, "%s million km").format(decimal(km / 1e6, 1))
        else -> Str.or(R.string.fmt_au, "%s AU").format(decimal(km / 149_597_870.7, 2))
    }

    fun lightTime(km: Double): String {
        val s = km / 299_792.458
        return when {
            s < 1 -> "${decimal(s * 1000, 0)} ms"
            s < 120 -> "${decimal(s, 1)} s"
            s < 7200 -> "${decimal(s / 60, 1)} min"
            else -> "${decimal(s / 3600, 1)} h"
        }
    }

    fun clock(context: Context, epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
        return DateTimeFormatter.ofPattern(pattern, Locale.getDefault()).format(Instant.ofEpochMilli(epochMillis).atZone(zone))
    }

    fun clockParts(context: Context, epochMillis: Long): ClockText =
        formatClock(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalTime(), DateFormat.is24HourFormat(context))

    fun date(epochMillis: Long): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

    fun dayAndTime(context: Context, epochMillis: Long): String {
        val d = DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))
        return context.getString(R.string.fmt_day_time, d, clock(context, epochMillis))
    }

    fun duration(millis: Long): String {
        val m = abs(millis) / 60_000
        val h = m / 60
        val d = h / 24
        return when {
            d >= 2 -> Str.or(R.string.fmt_days, "%s days").format(integer(d))
            h >= 1 -> Str.or(R.string.fmt_hours_minutes, "%1\$sh %2\$sm").format(h, m % 60)
            else -> Str.or(R.string.fmt_minutes_short, "%sm").format(m)
        }
    }

    /** "in 2h 14m" / "3 min ago". */
    fun relative(target: Long, now: Long): String {
        val diff = target - now
        return if (diff >= 0) Str.or(R.string.fmt_in, "in %s").format(duration(diff)) else Str.or(R.string.fmt_ago, "%s ago").format(duration(-diff))
    }

    fun hours(h: Double): String = when {
        abs(h) >= 48 -> Str.or(R.string.fmt_days, "%s days").format(decimal(abs(h) / 24, 1))
        else -> Str.or(R.string.fmt_hours_short, "%s h").format(decimal(abs(h), 1))
    }

    fun rate(rate: Double): String {
        val a = abs(rate)
        val sign = if (rate < 0) "−" else ""
        return sign + when {
            a == 0.0 -> Str.or(R.string.fmt_paused, "Paused")
            a < 60 -> "${integer(a.roundToLong())}×"
            a < 3600 -> Str.or(R.string.fmt_rate_min, "%s min/s").format(integer((a / 60).roundToLong()))
            a < 86_400 -> Str.or(R.string.fmt_rate_h, "%s h/s").format(integer((a / 3600).roundToLong()))
            a < 86_400 * 30 -> Str.or(R.string.fmt_rate_d, "%s d/s").format(integer((a / 86_400).roundToLong()))
            else -> Str.or(R.string.fmt_rate_mo, "%s mo/s").format(integer((a / 86_400 / 365.25 * 12).roundToLong()))
        }
    }
}
