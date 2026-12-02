package dev.vis.cosmos.astro

/** Rise, culmination and set of an object within a search window. Null fields did not happen in it. */
data class RiseSetTimes(
    val rise: Long?,
    val transit: Long?,
    val set: Long?,
    val transitAltitude: Double,
    /** Above the horizon for the whole window. */
    val alwaysUp: Boolean,
    /** Below the horizon for the whole window. */
    val alwaysDown: Boolean,
)

object RiseSet {
    /** Standard altitudes (degrees) of the centre at rise and set: refraction plus semi-diameter. */
    const val SUN_ALTITUDE = -0.8333
    const val MOON_ALTITUDE = 0.125
    const val STAR_ALTITUDE = -0.5667
    const val CIVIL_TWILIGHT = -6.0
    const val NAUTICAL_TWILIGHT = -12.0
    const val ASTRONOMICAL_TWILIGHT = -18.0

    /**
     * Finds crossings of [threshold] by [altitudeAt] (geometric altitude in degrees) between [start] and
     * [start] + [windowMillis], sampling every [stepMillis] and refining by bisection.
     */
    fun search(
        start: Long,
        windowMillis: Long = 24 * 3600_000L,
        stepMillis: Long = 10 * 60_000L,
        threshold: Double,
        altitudeAt: (Long) -> Double,
    ): RiseSetTimes {
        var rise: Long? = null
        var set: Long? = null
        var transit: Long? = null
        var maxAlt = -91.0
        var anyUp = false
        var anyDown = false
        var t = start
        var prev = altitudeAt(t)
        if (prev >= threshold) anyUp = true else anyDown = true
        if (prev > maxAlt) {
            maxAlt = prev
            transit = t
        }
        val end = start + windowMillis
        while (t < end) {
            val next = minOf(t + stepMillis, end)
            val alt = altitudeAt(next)
            if (alt >= threshold) anyUp = true else anyDown = true
            if (alt > maxAlt) {
                maxAlt = alt
                transit = next
            }
            if ((prev < threshold) != (alt < threshold)) {
                var lo = t
                var hi = next
                var loAlt = prev
                repeat(20) {
                    val mid = (lo + hi) / 2
                    val m = altitudeAt(mid)
                    if ((m < threshold) == (loAlt < threshold)) {
                        lo = mid
                        loAlt = m
                    } else {
                        hi = mid
                    }
                }
                if (prev < threshold) {
                    if (rise == null) rise = hi
                } else {
                    if (set == null) set = hi
                }
            }
            prev = alt
            t = next
        }
        // Refine the culmination with a golden-section search around the best sample.
        transit?.let { tc ->
            var a = tc - stepMillis
            var b = tc + stepMillis
            repeat(30) {
                val m1 = a + (b - a) / 3
                val m2 = b - (b - a) / 3
                if (altitudeAt(m1) < altitudeAt(m2)) a = m1 else b = m2
            }
            transit = (a + b) / 2
            maxAlt = altitudeAt(transit!!)
        }
        return RiseSetTimes(rise, transit, set, maxAlt, alwaysUp = anyUp && !anyDown, alwaysDown = anyDown && !anyUp)
    }

    /** Geometric altitude of a body in degrees (no refraction: thresholds include it). */
    fun bodyAltitude(body: Body, observer: Observer): (Long) -> Double = { t ->
        Ephemeris.position(body, t, observer).trueAltitude
    }

    fun forBody(body: Body, start: Long, observer: Observer, windowMillis: Long = 24 * 3600_000L): RiseSetTimes {
        val threshold = when (body) {
            Body.SUN -> SUN_ALTITUDE
            Body.MOON -> MOON_ALTITUDE
            else -> STAR_ALTITUDE
        }
        return search(start, windowMillis, threshold = threshold, altitudeAt = bodyAltitude(body, observer))
    }

    /** Altitude of a fixed J2000 direction (a star or deep-sky object) for an observer. */
    fun fixedAltitude(j2000: Vec3, observer: Observer): (Long) -> Double = { t ->
        val p = Coordinates.precession(AstroTime.centuriesTT(t))
        val enu = Coordinates.equatorialToEnu(AstroTime.lst(t, observer.lonRad), observer.latRad) * (p * j2000)
        Coordinates.enuToHorizontal(enu).altitude
    }
}
