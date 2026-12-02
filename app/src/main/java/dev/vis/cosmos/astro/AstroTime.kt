package dev.vis.cosmos.astro

import kotlin.math.floor

/** Time scales and sidereal time. All instants are Unix epoch milliseconds (UTC). */
object AstroTime {
    const val J2000 = 2451545.0
    const val MILLIS_PER_DAY = 86_400_000.0

    /** TT − UTC in seconds (32.184 s + 37 leap seconds), good to a fraction of a second this decade. */
    private const val DELTA_T_SECONDS = 69.184

    fun julianDay(epochMillis: Long): Double = epochMillis / MILLIS_PER_DAY + 2440587.5

    fun epochMillis(julianDay: Double): Long = ((julianDay - 2440587.5) * MILLIS_PER_DAY).toLong()

    /** Julian day in Terrestrial Time, the time scale of the planetary theories. */
    fun julianDayTT(epochMillis: Long): Double = julianDay(epochMillis) + DELTA_T_SECONDS / 86400.0

    /** Julian centuries of TT since J2000. */
    fun centuriesTT(epochMillis: Long): Double = (julianDayTT(epochMillis) - J2000) / 36525.0

    /** Days of TT since J2000. */
    fun daysTT(epochMillis: Long): Double = julianDayTT(epochMillis) - J2000

    /** Greenwich mean sidereal time in radians (IAU 1982), with UT1 ≈ UTC. */
    fun gmst(epochMillis: Long): Double = gmstJd(julianDay(epochMillis))

    fun gmstJd(jdUt: Double): Double {
        val t = (jdUt - J2000) / 36525.0
        var sec = 67310.54841 + (876600.0 * 3600.0 + 8640184.812866) * t + 0.093104 * t * t - 6.2e-6 * t * t * t
        sec %= 86400.0
        if (sec < 0) sec += 86400.0
        return sec / 240.0 * DEG
    }

    /** Local mean sidereal time in radians for an east-positive longitude in radians. */
    fun lst(epochMillis: Long, longitude: Double): Double = norm2Pi(gmst(epochMillis) + longitude)

    /** Julian day of the preceding midnight UTC. */
    fun midnightJd(jd: Double): Double = floor(jd - 0.5) + 0.5
}
