package dev.vis.cosmos.astro

import androidx.annotation.StringRes
import dev.vis.cosmos.R
import dev.vis.cosmos.ui.format.Str
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Sun, planets, Moon and Pluto, with the physical facts the app shows about them.
 *
 * @param radiusKm equatorial radius.
 * @param rotationHours sidereal rotation period (negative = retrograde).
 * @param orbitDays sidereal orbital period (around the Sun; the Moon around Earth).
 * @param poleRa,poleDec,w0,wDot IAU rotation model (degrees, degrees/day) for orienting the globe.
 * @param color a representative colour (sRGB), used for markers and for the scheme accent.
 */
enum class Body(
    private val englishName: String,
    val radiusKm: Double,
    val massEarths: Double,
    val gravity: Double,
    val rotationHours: Double,
    val orbitDays: Double,
    val moons: Int,
    val meanTempC: Int,
    val poleRa: Double,
    val poleDec: Double,
    val w0: Double,
    val wDot: Double,
    val axialTilt: Double,
    val color: Int,
    private val englishKind: String,
    private val englishBlurb: String,
    @StringRes val nameRes: Int,
    @StringRes val kindRes: Int,
    @StringRes val blurbRes: Int,
) {
    SUN("Sun", 695_700.0, 332_946.0, 274.0, 609.12, 0.0, 0, 5505, 286.13, 63.87, 84.176, 14.1844000, 7.25, 0xFFFFC34D.toInt(),
        "Star", "A G-type main-sequence star holding 99.86% of the Solar System's mass. Its light takes 8 minutes 20 seconds to reach Earth.",
        R.string.body_sun, R.string.body_kind_star, R.string.body_blurb_sun),
    MERCURY("Mercury", 2_439.7, 0.0553, 3.7, 1407.6, 87.969, 0, 167, 281.0103, 61.4155, 329.5988, 6.1385108, 0.03, 0xFFB1A79B.toInt(),
        "Planet", "The smallest planet and the closest to the Sun. Three of its days last two of its years.",
        R.string.body_mercury, R.string.body_kind_planet, R.string.body_blurb_mercury),
    VENUS("Venus", 6_051.8, 0.815, 8.87, -5832.5, 224.701, 0, 464, 272.76, 67.16, 160.20, -1.4813688, 177.4, 0xFFE8CF9A.toInt(),
        "Planet", "The hottest planet, wrapped in sulphuric-acid clouds. It spins backwards, so the Sun rises in the west.",
        R.string.body_venus, R.string.body_kind_planet, R.string.body_blurb_venus),
    EARTH("Earth", 6_378.1, 1.0, 9.81, 23.9345, 365.256, 1, 15, 0.0, 90.0, 190.147, 360.9856235, 23.44, 0xFF3E7BD6.toInt(),
        "Planet", "Home. The only world known to have liquid water on its surface and life.",
        R.string.body_earth, R.string.body_kind_planet, R.string.body_blurb_earth),
    MOON("Moon", 1_737.4, 0.0123, 1.62, 655.72, 27.3217, 0, -20, 269.9949, 66.5392, 38.3213, 13.17635815, 6.68, 0xFFC9CCD3.toInt(),
        "Moon", "Earth's only natural satellite. It always shows us the same face and drifts 3.8 cm farther away each year.",
        R.string.body_moon, R.string.body_kind_moon, R.string.body_blurb_moon),
    MARS("Mars", 3_396.2, 0.107, 3.71, 24.6229, 686.980, 2, -65, 317.269, 54.432, 176.049, 350.891982443, 25.19, 0xFFD2693C.toInt(),
        "Planet", "The red planet, home to Olympus Mons, the tallest volcano in the Solar System at about 22 km.",
        R.string.body_mars, R.string.body_kind_planet, R.string.body_blurb_mars),
    JUPITER("Jupiter", 71_492.0, 317.8, 24.79, 9.925, 4332.59, 95, -110, 268.056595, 64.495303, 284.95, 870.536, 3.13, 0xFFD9B48A.toInt(),
        "Planet", "The largest planet. Its Great Red Spot is a storm wider than Earth that has raged for centuries.",
        R.string.body_jupiter, R.string.body_kind_planet, R.string.body_blurb_jupiter),
    SATURN("Saturn", 60_268.0, 95.16, 10.44, 10.656, 10759.22, 146, -140, 40.589, 83.537, 38.90, 810.7939024, 26.73, 0xFFE6CC8F.toInt(),
        "Planet", "Its rings are mostly water ice, hundreds of thousands of kilometres wide yet often only tens of metres thick.",
        R.string.body_saturn, R.string.body_kind_planet, R.string.body_blurb_saturn),
    URANUS("Uranus", 25_559.0, 14.54, 8.69, -17.24, 30688.5, 28, -195, 257.311, -15.175, 203.81, -501.1600928, 97.77, 0xFF9ADDE6.toInt(),
        "Planet", "An ice giant that rolls around the Sun on its side, tilted almost 98 degrees.",
        R.string.body_uranus, R.string.body_kind_planet, R.string.body_blurb_uranus),
    NEPTUNE("Neptune", 24_764.0, 17.15, 11.15, 16.11, 60182.0, 16, -200, 299.36, 43.46, 249.978, 541.1397757, 28.32, 0xFF4F6FE0.toInt(),
        "Planet", "The windiest world: storms here reach 2,000 km/h. It was found by mathematics before anyone saw it.",
        R.string.body_neptune, R.string.body_kind_planet, R.string.body_blurb_neptune),
    PLUTO("Pluto", 1_188.3, 0.0022, 0.62, -153.29, 90560.0, 5, -225, 132.993, -6.163, 302.695, 56.3625225, 122.53, 0xFFC9A98B.toInt(),
        "Dwarf planet", "A dwarf planet in the Kuiper belt with a heart-shaped nitrogen glacier, Tombaugh Regio.",
        R.string.body_pluto, R.string.body_kind_dwarf_planet, R.string.body_blurb_pluto);

    /** Localised name; English when resources are unavailable (plain JVM tests). */
    val displayName: String get() = Str.or(nameRes, englishName)
    val kind: String get() = Str.or(kindRes, englishKind)
    val blurb: String get() = Str.or(blurbRes, englishBlurb)

    val isPlanetLike: Boolean get() = this != SUN && this != MOON

    companion object {
        /** Bodies drawn in the sky, brightest first is not implied. */
        val SKY = listOf(SUN, MOON, MERCURY, VENUS, MARS, JUPITER, SATURN, URANUS, NEPTUNE, PLUTO)
        val ORBITING_SUN = listOf(MERCURY, VENUS, EARTH, MARS, JUPITER, SATURN, URANUS, NEPTUNE, PLUTO)
    }
}

/** Where a body is, seen from an observer at an instant. */
data class BodyPosition(
    val body: Body,
    /** Topocentric unit direction in the equatorial frame of date. */
    val direction: Vec3,
    val distanceAu: Double,
    val horizontal: Horizontal,
    val magnitude: Double,
    /** Illuminated fraction of the disc, 0..1. */
    val illumination: Double,
    /** Angular diameter in degrees. */
    val angularDiameter: Double,
    /** Heliocentric distance in AU (0 for the Sun). */
    val sunDistanceAu: Double,
    /** For the Moon: position in the lunar month, 0 = new, 0.5 = full. */
    val phase: Double,
    /** Altitude without refraction, degrees. */
    val trueAltitude: Double,
) {
    val ra: Double get() = direction.lon
    val dec: Double get() = direction.lat
}

/**
 * Low-precision ephemerides.
 *
 * Planets: JPL "Keplerian Elements for Approximate Positions of the Major Planets" (1800–2050), good to
 * about an arcminute for the inner planets and a few for the outer ones; one light-time iteration.
 * Moon: Schlyter's perturbation series (about 2′), with topocentric parallax.
 */
object Ephemeris {
    const val AU_KM = 149_597_870.7
    private const val EARTH_RADIUS_KM = 6378.137
    private const val LIGHT_DAYS_PER_AU = 0.0057755183

    // a, e, I, L, varpi, Omega, then their rates per Julian century.
    private val ELEMENTS: Map<Body, DoubleArray> = mapOf(
        Body.MERCURY to doubleArrayOf(0.38709927, 0.20563593, 7.00497902, 252.25032350, 77.45779628, 48.33076593,
            0.00000037, 0.00001906, -0.00594749, 149472.67411175, 0.16047689, -0.12534081),
        Body.VENUS to doubleArrayOf(0.72333566, 0.00677672, 3.39467605, 181.97909950, 131.60246718, 76.67984255,
            0.00000390, -0.00004107, -0.00078890, 58517.81538729, 0.00268329, -0.27769418),
        Body.EARTH to doubleArrayOf(1.00000261, 0.01671123, -0.00001531, 100.46457166, 102.93768193, 0.0,
            0.00000562, -0.00004392, -0.01294668, 35999.37244981, 0.32327364, 0.0),
        Body.MARS to doubleArrayOf(1.52371034, 0.09339410, 1.84969142, -4.55343205, -23.94362959, 49.55953891,
            0.00001847, 0.00007882, -0.00813131, 19140.30268499, 0.44441088, -0.29257343),
        Body.JUPITER to doubleArrayOf(5.20288700, 0.04838624, 1.30439695, 34.39644051, 14.72847983, 100.47390909,
            -0.00011607, -0.00013253, -0.00183714, 3034.74612775, 0.21252668, 0.20469106),
        Body.SATURN to doubleArrayOf(9.53667594, 0.05386179, 2.48599187, 49.95424423, 92.59887831, 113.66242448,
            -0.00125060, -0.00050991, 0.00193609, 1222.49362201, -0.41897216, -0.28867794),
        Body.URANUS to doubleArrayOf(19.18916464, 0.04725744, 0.77263783, 313.23810451, 170.95427630, 74.01692503,
            -0.00196176, -0.00004397, -0.00242939, 428.48202785, 0.40805281, 0.04240589),
        Body.NEPTUNE to doubleArrayOf(30.06992276, 0.00859048, 1.77004347, -55.12002969, 44.96476227, 131.78422574,
            0.00026291, 0.00005105, 0.00035372, 218.45945325, -0.32241464, -0.00508664),
        Body.PLUTO to doubleArrayOf(39.48211675, 0.24882730, 17.14001206, 238.92903833, 224.06891629, 110.30393684,
            -0.00031596, 0.00005170, 0.00004818, 145.20780515, -0.04062942, -0.01183482),
    )

    /** Osculating-ish elements at [t] centuries: a, e, i, Ω, ω, M (angles in radians). */
    fun elements(body: Body, t: Double): DoubleArray {
        val e = ELEMENTS.getValue(body)
        val a = e[0] + e[6] * t
        val ecc = e[1] + e[7] * t
        val inc = (e[2] + e[8] * t) * DEG
        val l = e[3] + e[9] * t
        val varpi = e[4] + e[10] * t
        val node = e[5] + e[11] * t
        return doubleArrayOf(a, ecc, inc, node * DEG, (varpi - node) * DEG, norm360(l - varpi) * DEG)
    }

    fun solveKepler(m: Double, e: Double): Double {
        var mm = m % TWO_PI
        if (mm > Math.PI) mm -= TWO_PI
        if (mm < -Math.PI) mm += TWO_PI
        var ea = if (e < 0.8) mm else Math.PI * (if (mm < 0) -1 else 1)
        repeat(30) {
            val d = (ea - e * sin(ea) - mm) / (1 - e * cos(ea))
            ea -= d
            if (abs(d) < 1e-12) return ea
        }
        return ea
    }

    /** Position on an orbit with elements [el] (from [elements]) at eccentric anomaly [ea], ecliptic J2000, AU. */
    fun orbitPoint(el: DoubleArray, ea: Double): Vec3 {
        val a = el[0]
        val e = el[1]
        val i = el[2]
        val node = el[3]
        val w = el[4]
        val xp = a * (cos(ea) - e)
        val yp = a * sqrt(1 - e * e) * sin(ea)
        val cw = cos(w)
        val sw = sin(w)
        val cn = cos(node)
        val sn = sin(node)
        val ci = cos(i)
        val si = sin(i)
        return Vec3(
            (cw * cn - sw * sn * ci) * xp + (-sw * cn - cw * sn * ci) * yp,
            (cw * sn + sw * cn * ci) * xp + (-sw * sn + cw * cn * ci) * yp,
            (sw * si) * xp + (cw * si) * yp,
        )
    }

    /** Heliocentric position, ecliptic J2000, AU. Earth means the Earth–Moon barycentre. */
    fun heliocentricEcliptic(body: Body, epochMillis: Long): Vec3 = when (body) {
        Body.SUN -> Vec3.ZERO
        Body.MOON -> {
            val t = AstroTime.centuriesTT(epochMillis)
            val geoDate = moonGeocentricEquatorialDate(epochMillis)
            val geoJ2000 = Coordinates.precession(t).transposed() * geoDate
            heliocentricEcliptic(Body.EARTH, epochMillis) + Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000.transposed() * (geoJ2000 * (1.0 / AU_KM))
        }
        else -> heliocentricAt(body, AstroTime.centuriesTT(epochMillis))
    }

    private fun heliocentricAt(body: Body, t: Double): Vec3 {
        val el = elements(body, t)
        return orbitPoint(el, solveKepler(el[5], el[1]))
    }

    /** Geocentric position in the equatorial frame of date, in AU (light-time corrected for planets). */
    fun geocentricEquatorialDate(body: Body, epochMillis: Long): Vec3 {
        val t = AstroTime.centuriesTT(epochMillis)
        if (body == Body.MOON) return moonGeocentricEquatorialDate(epochMillis) * (1.0 / AU_KM)
        val earth = heliocentricAt(Body.EARTH, t)
        if (body == Body.SUN) return Coordinates.precession(t) * (Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000 * (-earth))
        var p = heliocentricAt(body, t) - earth
        run {
            val tau = p.length * LIGHT_DAYS_PER_AU / 36525.0
            p = heliocentricAt(body, t - tau) - earth
        }
        val eqJ2000 = Coordinates.ECLIPTIC_TO_EQUATORIAL_J2000 * p
        return Coordinates.precession(t) * eqJ2000
    }

    /** Geocentric Moon in the equatorial frame of date, kilometres (Schlyter). */
    fun moonGeocentricEquatorialDate(epochMillis: Long): Vec3 {
        val d = AstroTime.julianDayTT(epochMillis) - 2451543.5
        val n = norm360(125.1228 - 0.0529538083 * d) * DEG
        val i = 5.1454 * DEG
        val w = norm360(318.0634 + 0.1643573223 * d) * DEG
        val a = 60.2666
        val e = 0.054900
        val mm = norm360(115.3654 + 13.0649929509 * d) * DEG
        val ms = norm360(356.0470 + 0.9856002585 * d) * DEG
        val ws = norm360(282.9404 + 4.70935e-5 * d) * DEG
        val ls = ms + ws
        val lm = mm + w + n
        val dd = lm - ls
        val f = lm - n

        val ea = solveKepler(mm, e)
        val xv = a * (cos(ea) - e)
        val yv = a * sqrt(1 - e * e) * sin(ea)
        val v = atan2(yv, xv)
        var r = sqrt(xv * xv + yv * yv)
        val xh = r * (cos(n) * cos(v + w) - sin(n) * sin(v + w) * cos(i))
        val yh = r * (sin(n) * cos(v + w) + cos(n) * sin(v + w) * cos(i))
        val zh = r * (sin(v + w) * sin(i))
        var lon = atan2(yh, xh) * RAD
        var lat = atan2(zh, sqrt(xh * xh + yh * yh)) * RAD

        lon += -1.274 * sin(mm - 2 * dd) + 0.658 * sin(2 * dd) - 0.186 * sin(ms) - 0.059 * sin(2 * mm - 2 * dd) -
            0.057 * sin(mm - 2 * dd + ms) + 0.053 * sin(mm + 2 * dd) + 0.046 * sin(2 * dd - ms) +
            0.041 * sin(mm - ms) - 0.035 * sin(dd) - 0.031 * sin(mm + ms) - 0.015 * sin(2 * f - 2 * dd) +
            0.011 * sin(mm - 4 * dd)
        lat += -0.173 * sin(f - 2 * dd) - 0.055 * sin(mm - f - 2 * dd) - 0.046 * sin(mm + f - 2 * dd) +
            0.033 * sin(f + 2 * dd) + 0.017 * sin(2 * mm + f)
        r += -0.58 * cos(mm - 2 * dd) - 0.46 * cos(2 * dd)

        val ecl = Vec3.fromSpherical(lon * DEG, lat * DEG) * (r * EARTH_RADIUS_KM)
        val eps = Coordinates.obliquity((AstroTime.julianDayTT(epochMillis) - AstroTime.J2000) / 36525.0)
        return Mat3.rotX(eps) * ecl
    }

    /** Full apparent position of [body] for an observer. */
    fun position(body: Body, epochMillis: Long, observer: Observer): BodyPosition {
        val t = AstroTime.centuriesTT(epochMillis)
        val lst = AstroTime.lst(epochMillis, observer.lonRad)
        val geo = geocentricEquatorialDate(body, epochMillis)
        val sunGeo = geocentricEquatorialDate(Body.SUN, epochMillis)
        // Topocentric parallax (matters for the Moon: up to a degree).
        val obsEcef = Coordinates.observerEcef(observer)
        val obsEq = Mat3.rotZ(AstroTime.gmst(epochMillis)) * obsEcef * (1.0 / AU_KM)
        val topo = geo - obsEq
        val dist = topo.length
        val dir = topo.normalized()
        val enu = Coordinates.equatorialToEnu(lst, observer.latRad) * dir
        val h = Coordinates.enuToHorizontal(enu)
        val refracted = Horizontal(h.altitude + Coordinates.refraction(h.altitude), h.azimuth)

        val helioDist: Double
        val phaseAngle: Double
        when (body) {
            Body.SUN -> {
                helioDist = 0.0
                phaseAngle = 0.0
            }
            else -> {
                val helio = geo - sunGeo
                helioDist = helio.length
                phaseAngle = angleBetween(helio, geo) // Sun–body–Earth angle
            }
        }
        val illumination = (1 + cos(phaseAngle)) / 2
        val iDeg = phaseAngle * RAD
        val mag = when (body) {
            Body.SUN -> -26.74
            Body.MOON -> -12.73 + 0.026 * iDeg + 4e-9 * iDeg * iDeg * iDeg * iDeg
            Body.MERCURY -> -0.42 + 5 * log10(helioDist * dist) + 0.0380 * iDeg - 0.000273 * iDeg * iDeg + 0.000002 * iDeg * iDeg * iDeg
            Body.VENUS -> -4.40 + 5 * log10(helioDist * dist) + 0.0009 * iDeg + 0.000239 * iDeg * iDeg - 0.00000065 * iDeg * iDeg * iDeg
            Body.MARS -> -1.52 + 5 * log10(helioDist * dist) + 0.016 * iDeg
            Body.JUPITER -> -9.40 + 5 * log10(helioDist * dist) + 0.005 * iDeg
            Body.SATURN -> -8.88 + 5 * log10(helioDist * dist) + 0.044 * iDeg
            Body.URANUS -> -7.19 + 5 * log10(helioDist * dist)
            Body.NEPTUNE -> -6.87 + 5 * log10(helioDist * dist)
            Body.PLUTO -> -1.0 + 5 * log10(helioDist * dist)
            Body.EARTH -> 0.0
        }
        val angDiam = 2 * atan(body.radiusKm / (dist * AU_KM)) * RAD
        var phase = 0.0
        if (body == Body.MOON) {
            val eclMoon = Mat3.rotX(-Coordinates.obliquity(t)) * geo
            val eclSun = Mat3.rotX(-Coordinates.obliquity(t)) * sunGeo
            phase = norm2Pi(eclMoon.lon - eclSun.lon) / TWO_PI
        }
        return BodyPosition(body, dir, dist, refracted, mag, illumination, angDiam, helioDist, phase, h.altitude)
    }

    /** Lunar phase name for a phase fraction (0 new, 0.5 full). */
    fun moonPhaseName(phase: Double): String = when {
        phase < 0.0339 || phase > 0.9661 -> Str.or(R.string.body_phase_new, "New moon")
        phase < 0.2161 -> Str.or(R.string.body_phase_waxing_crescent, "Waxing crescent")
        phase < 0.2839 -> Str.or(R.string.body_phase_first_quarter, "First quarter")
        phase < 0.4661 -> Str.or(R.string.body_phase_waxing_gibbous, "Waxing gibbous")
        phase < 0.5339 -> Str.or(R.string.body_phase_full, "Full moon")
        phase < 0.7161 -> Str.or(R.string.body_phase_waning_gibbous, "Waning gibbous")
        phase < 0.7839 -> Str.or(R.string.body_phase_last_quarter, "Last quarter")
        else -> Str.or(R.string.body_phase_waning_crescent, "Waning crescent")
    }

    /** Next instant after [fromMillis] at which the Moon reaches lunar-month position [target] (0 new, 0.25, 0.5 full, 0.75). */
    fun nextMoonPhase(fromMillis: Long, target: Double, observer: Observer = Observer(0.0, 0.0)): Long {
        fun diff(ms: Long): Double {
            var d = position(Body.MOON, ms, observer).phase - target
            if (d < -0.5) d += 1.0
            if (d > 0.5) d -= 1.0
            return d
        }
        var t = fromMillis
        val step = 6 * 3600_000L
        var prev = diff(t)
        repeat(130) {
            val next = t + step
            val d = diff(next)
            if (prev < 0 && d >= 0 && d - prev < 0.5) {
                var lo = t
                var hi = next
                repeat(30) {
                    val mid = (lo + hi) / 2
                    if (diff(mid) < 0) lo = mid else hi = mid
                }
                return hi
            }
            prev = d
            t = next
        }
        return fromMillis
    }

    /** Sun–Earth–body elongation in degrees. */
    fun elongation(body: Body, epochMillis: Long): Double {
        val b = geocentricEquatorialDate(body, epochMillis)
        val s = geocentricEquatorialDate(Body.SUN, epochMillis)
        return acos(((b.normalized()) dot (s.normalized())).coerceIn(-1.0, 1.0)) * RAD
    }
}

/** The four Galilean moons, on circular orbits in Jupiter's equatorial plane (for the 3D explorer). */
enum class GalileanMoon(private val englishName: String, val radiusKm: Double, val orbitKm: Double, val l0: Double, val rate: Double, val color: Int, @StringRes val nameRes: Int) {
    IO("Io", 1821.6, 421_700.0, 106.07719, 203.48895579, 0xFFE8D36A.toInt(), R.string.body_io),
    EUROPA("Europa", 1560.8, 671_034.0, 175.73161, 101.37472473, 0xFFD9C9B0.toInt(), R.string.body_europa),
    GANYMEDE("Ganymede", 2634.1, 1_070_412.0, 120.55883, 50.31760920, 0xFFA89C8C.toInt(), R.string.body_ganymede),
    CALLISTO("Callisto", 2410.3, 1_882_709.0, 84.44459, 21.57107117, 0xFF7D7268.toInt(), R.string.body_callisto);

    val displayName: String get() = Str.or(nameRes, englishName)

    /** Mean longitude in radians at [daysTT] since J2000. */
    fun longitude(daysTT: Double): Double = norm360(l0 + rate * daysTT) * DEG
}
